package com.gabrielifrim.cale.core.fs

import android.util.LruCache
import com.gabrielifrim.cale.core.domain.logic.ConflictNameResolver
import com.gabrielifrim.cale.core.domain.logic.FileKindClassifier
import com.gabrielifrim.cale.core.domain.logic.FsUriScheme
import com.gabrielifrim.cale.core.domain.logic.PathSafetyGuard
import com.gabrielifrim.cale.core.domain.model.DirectoryError
import com.gabrielifrim.cale.core.domain.model.DirectoryListingResult
import com.gabrielifrim.cale.core.domain.model.FileKind
import com.gabrielifrim.cale.core.domain.model.FileNode
import com.gabrielifrim.cale.core.domain.model.FsPath
import com.gabrielifrim.cale.core.domain.model.OperationError
import com.github.junrar.Archive
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.apache.commons.compress.archivers.ArchiveEntry
import org.apache.commons.compress.archivers.ArchiveInputStream
import org.apache.commons.compress.archivers.sevenz.SevenZFile
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.archivers.zip.ZipArchiveInputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream
import org.apache.commons.compress.compressors.gzip.GzipCompressorInputStream
import org.apache.commons.compress.compressors.xz.XZCompressorInputStream
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Moteur d'archives pur JVM FOSS (ZIP/JAR/CBZ/APK, TAR, TAR.GZ, TAR.BZ2, TAR.XZ, 7Z, RAR4) :
 * - navigation virtuelle en lecture comme des dossiers (`archive:///chemin!sous/dossier`) ;
 * - index mis en cache en mémoire pour un parcours instantané ;
 * - extraction intelligente avec garde anti-Zip Slip et contrôle d'espace disque.
 */
@Singleton
class ArchiveEngine @Inject constructor() {

    data class IndexedEntry(
        val path: String,
        val isDirectory: Boolean,
        val sizeBytes: Long,
        val lastModifiedMs: Long,
    )

    private val indexCache = LruCache<String, List<IndexedEntry>>(8)

    suspend fun listDirectory(
        archiveFsPath: FsPath,
        includeHidden: Boolean,
    ): DirectoryListingResult = withContext(Dispatchers.IO) {
        val loc = FsUriScheme.parseArchivePath(archiveFsPath)
            ?: return@withContext DirectoryListingResult.Failure(archiveFsPath, DirectoryError.NotFound)
        val archiveFile = File(loc.archiveLocalPath)
        if (!archiveFile.isFile) {
            return@withContext DirectoryListingResult.Failure(archiveFsPath, DirectoryError.NotFound)
        }

        val entries = runCatching { loadIndex(archiveFile) }.getOrElse { err ->
            return@withContext DirectoryListingResult.Failure(
                archiveFsPath,
                DirectoryError.IoFailure(err.message ?: err.javaClass.simpleName),
            )
        }

        val prefix = if (loc.internalPath.isEmpty()) "" else "${loc.internalPath}/"
        val directDirs = linkedMapOf<String, Long>()
        val directFiles = mutableListOf<IndexedEntry>()

        for (entry in entries) {
            val clean = entry.path.replace('\\', '/').trimStart('/').trimEnd('/')
            if (clean.isEmpty()) continue
            if (prefix.isNotEmpty() && !clean.startsWith(prefix)) continue
            val rest = clean.removePrefix(prefix)
            if (rest.isEmpty()) continue
            val slash = rest.indexOf('/')
            if (slash >= 0) {
                val dirName = rest.substring(0, slash)
                val prev = directDirs[dirName]
                if (prev == null || entry.lastModifiedMs > prev) {
                    directDirs[dirName] = entry.lastModifiedMs
                }
            } else if (entry.isDirectory) {
                directDirs.putIfAbsent(rest, entry.lastModifiedMs)
            } else {
                directFiles += entry.copy(path = rest)
            }
        }

        val nodes = mutableListOf<FileNode>()
        for ((dirName, mtime) in directDirs) {
            if (!includeHidden && dirName.startsWith(".")) continue
            val childInternal = if (loc.internalPath.isEmpty()) dirName else "${loc.internalPath}/$dirName"
            nodes += FileNode(
                path = FsUriScheme.buildArchivePath(loc.archiveLocalPath, childInternal),
                name = dirName,
                kind = FileKind.FOLDER,
                isDirectory = true,
                isSymlink = false,
                isHidden = dirName.startsWith("."),
                sizeBytes = 0L,
                lastModifiedEpochMs = mtime,
            )
        }
        for (file in directFiles) {
            val fileName = file.path
            if (!includeHidden && fileName.startsWith(".")) continue
            val childInternal = if (loc.internalPath.isEmpty()) fileName else "${loc.internalPath}/$fileName"
            val ext = fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)
            nodes += FileNode(
                path = FsUriScheme.buildArchivePath(loc.archiveLocalPath, childInternal),
                name = fileName,
                kind = FileKindClassifier.classify(fileName, isDirectory = false),
                isDirectory = false,
                isSymlink = false,
                isHidden = fileName.startsWith("."),
                sizeBytes = file.sizeBytes.coerceAtLeast(0L),
                lastModifiedEpochMs = file.lastModifiedMs,
                extension = ext,
            )
        }

        DirectoryListingResult.Success(archiveFsPath, nodes)
    }

    suspend fun extractArchive(
        archiveFile: File,
        destinationDir: File,
        entryPrefixes: List<String>?,
        availableBytes: () -> Long,
        /** Décide du sort d'un fichier qui existe déjà : cible finale, ou null pour l'ignorer. */
        resolveConflict: suspend (desired: File, sizeBytes: Long, mtimeMs: Long) -> File?,
        onProgress: (fileName: String, writtenDelta: Long, filesDone: Int, totalFiles: Int) -> Unit,
    ): List<FsPath> = withContext(Dispatchers.IO) {
        if (!archiveFile.isFile) throw ArchiveOpException(OperationError.ARCHIVE_MISSING, archiveFile.name)
        if (!destinationDir.isDirectory) throw ArchiveOpException(OperationError.TARGET_MISSING, destinationDir.name)

        val indexed = runCatching { loadIndex(archiveFile) }.getOrElse {
            throw ArchiveOpException(OperationError.UNSUPPORTED_ARCHIVE, archiveFile.name)
        }

        val normalizedPrefixes = entryPrefixes
            ?.map { it.replace('\\', '/').trim('/') }
            ?.filter { it.isNotEmpty() }
            ?.takeIf { it.isNotEmpty() }

        val selectedEntries = if (normalizedPrefixes == null) {
            indexed
        } else {
            indexed.filter { entry ->
                val clean = entry.path.replace('\\', '/').trim('/')
                normalizedPrefixes.any { p -> clean == p || clean.startsWith("$p/") }
            }
        }

        val declaredBytes = selectedEntries.sumOf { it.sizeBytes.coerceAtLeast(0L) }
        if (declaredBytes > availableBytes()) {
            throw ArchiveOpException(OperationError.NOT_ENOUGH_SPACE)
        }

        val wrapInSubfolder = normalizedPrefixes == null &&
            PathSafetyGuard.shouldWrapExtractionInSubfolder(selectedEntries.map { it.path })
        val baseDir = if (wrapInSubfolder) {
            val folderName = stripArchiveExtension(archiveFile.name).ifEmpty { "archive" }
            val uniqueName = ConflictNameResolver.resolveUniqueName(folderName, isDirectory = true) {
                File(destinationDir, it).exists()
            }
            File(destinationDir, uniqueName).apply { mkdirs() }
        } else {
            destinationDir
        }
        val baseCanonical = baseDir.canonicalPath
        val totalFiles = selectedEntries.count { !it.isDirectory }.coerceAtLeast(1)
        val touched = mutableListOf<FsPath>()
        val buf = ByteArray(256 * 1024)
        var doneFiles = 0

        val kind = detectKind(archiveFile.name)
        when (kind) {
            ArchiveKind.SEVEN_Z -> {
                SevenZFile.Builder().setFile(archiveFile).get().use { sevenZ ->
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val entry = sevenZ.nextEntry ?: break
                        val cleanName = entry.name.replace('\\', '/').trimStart('/')
                        if (!matchesPrefix(cleanName, normalizedPrefixes)) continue
                        val target = resolveSafeTarget(baseDir, baseCanonical, cleanName)
                        if (entry.isDirectory) {
                            target.mkdirs()
                        } else {
                            val mtime = if (entry.hasLastModifiedDate) entry.lastModifiedDate.time else 0L
                            val final = resolveConflict(target, entry.size, mtime)
                            if (final != null) {
                                copyStreamCheckingSpace(
                                    input = object : InputStream() {
                                        override fun read(): Int = sevenZ.read()
                                        override fun read(b: ByteArray, off: Int, len: Int): Int = sevenZ.read(b, off, len)
                                    },
                                    target = final,
                                    buf = buf,
                                    mtime = mtime,
                                    availableBytes = availableBytes,
                                ) { delta ->
                                    onProgress(final.name, delta, doneFiles, totalFiles)
                                }
                                touched += FsPath(final.absolutePath)
                            }
                            doneFiles++
                            onProgress(target.name, 0L, doneFiles, totalFiles)
                        }
                    }
                }
            }
            ArchiveKind.RAR -> {
                Archive(archiveFile).use { rar ->
                    var header = rar.nextFileHeader()
                    while (header != null) {
                        currentCoroutineContext().ensureActive()
                        val cleanName = header.fileName.replace('\\', '/').trimStart('/')
                        if (matchesPrefix(cleanName, normalizedPrefixes)) {
                            val target = resolveSafeTarget(baseDir, baseCanonical, cleanName)
                            if (header.isDirectory) {
                                target.mkdirs()
                            } else {
                                if (header.fullUnpackSize > availableBytes()) {
                                    throw ArchiveOpException(OperationError.NOT_ENOUGH_SPACE)
                                }
                                val mtime = header.mTime?.time ?: 0L
                                val final = resolveConflict(target, header.fullUnpackSize, mtime)
                                if (final != null) {
                                    writeViaTemp(final, mtime) { out -> rar.extractFile(header, out) }
                                    touched += FsPath(final.absolutePath)
                                }
                                doneFiles++
                                onProgress(target.name, header.fullUnpackSize.coerceAtLeast(0L), doneFiles, totalFiles)
                            }
                        }
                        header = rar.nextFileHeader()
                    }
                }
            }
            ArchiveKind.SINGLE_GZ, ArchiveKind.SINGLE_BZ2, ArchiveKind.SINGLE_XZ -> {
                val outName = stripArchiveExtension(archiveFile.name).ifEmpty { "${archiveFile.name}.out" }
                val target = resolveSafeTarget(baseDir, baseCanonical, outName)
                val final = resolveConflict(target, -1L, archiveFile.lastModified())
                if (final != null) {
                    openSingleCompressor(archiveFile, kind).use { input ->
                        copyStreamCheckingSpace(
                            input = input,
                            target = final,
                            buf = buf,
                            mtime = archiveFile.lastModified(),
                            availableBytes = availableBytes,
                        ) { delta ->
                            onProgress(final.name, delta, 0, 1)
                        }
                    }
                    touched += FsPath(final.absolutePath)
                }
                onProgress(target.name, 0L, 1, 1)
            }
            else -> {
                openStreamArchive(archiveFile, kind).use { stream ->
                    var entry: ArchiveEntry? = stream.nextEntry
                    while (entry != null) {
                        currentCoroutineContext().ensureActive()
                        val cleanName = entry.name.replace('\\', '/').trimStart('/')
                        if (matchesPrefix(cleanName, normalizedPrefixes)) {
                            val target = resolveSafeTarget(baseDir, baseCanonical, cleanName)
                            if (entry.isDirectory) {
                                target.mkdirs()
                            } else {
                                val mtime = entry.lastModifiedDate?.time ?: 0L
                                val final = resolveConflict(target, entry.size, mtime)
                                if (final != null) {
                                    copyStreamCheckingSpace(
                                        input = stream,
                                        target = final,
                                        buf = buf,
                                        mtime = mtime,
                                        availableBytes = availableBytes,
                                    ) { delta ->
                                        onProgress(final.name, delta, doneFiles, totalFiles)
                                    }
                                    touched += FsPath(final.absolutePath)
                                }
                                doneFiles++
                                onProgress(target.name, 0L, doneFiles, totalFiles)
                            }
                        }
                        entry = stream.nextEntry
                    }
                }
            }
        }
        touched
    }

    private fun loadIndex(archiveFile: File): List<IndexedEntry> {
        val key = "${archiveFile.absolutePath}|${archiveFile.lastModified()}|${archiveFile.length()}"
        indexCache.get(key)?.let { return it }

        val kind = detectKind(archiveFile.name)
        val entries = mutableListOf<IndexedEntry>()

        when (kind) {
            ArchiveKind.SEVEN_Z -> {
                SevenZFile.Builder().setFile(archiveFile).get().use { sevenZ ->
                    for (entry in sevenZ.entries) {
                        entries += IndexedEntry(
                            path = entry.name,
                            isDirectory = entry.isDirectory,
                            sizeBytes = entry.size.coerceAtLeast(0L),
                            lastModifiedMs = if (entry.hasLastModifiedDate) entry.lastModifiedDate.time else 0L,
                        )
                    }
                }
            }
            ArchiveKind.RAR -> {
                Archive(archiveFile).use { rar ->
                    for (header in rar.fileHeaders) {
                        entries += IndexedEntry(
                            path = header.fileName.replace('\\', '/'),
                            isDirectory = header.isDirectory,
                            sizeBytes = header.fullUnpackSize.coerceAtLeast(0L),
                            lastModifiedMs = header.mTime?.time ?: 0L,
                        )
                    }
                }
            }
            ArchiveKind.SINGLE_GZ, ArchiveKind.SINGLE_BZ2, ArchiveKind.SINGLE_XZ -> {
                val innerName = stripArchiveExtension(archiveFile.name).ifEmpty { "contenu" }
                entries += IndexedEntry(
                    path = innerName,
                    isDirectory = false,
                    sizeBytes = archiveFile.length(),
                    lastModifiedMs = archiveFile.lastModified(),
                )
            }
            else -> {
                openStreamArchive(archiveFile, kind).use { stream ->
                    var entry = stream.nextEntry
                    while (entry != null) {
                        entries += IndexedEntry(
                            path = entry.name,
                            isDirectory = entry.isDirectory,
                            sizeBytes = entry.size.coerceAtLeast(0L),
                            lastModifiedMs = entry.lastModifiedDate?.time ?: 0L,
                        )
                        entry = stream.nextEntry
                    }
                }
            }
        }

        indexCache.put(key, entries)
        return entries
    }

    private fun openStreamArchive(file: File, kind: ArchiveKind): ArchiveInputStream<out ArchiveEntry> {
        val raw = BufferedInputStream(FileInputStream(file))
        return when (kind) {
            ArchiveKind.ZIP -> ZipArchiveInputStream(raw)
            ArchiveKind.TAR -> TarArchiveInputStream(raw)
            ArchiveKind.TAR_GZ -> TarArchiveInputStream(GzipCompressorInputStream(raw))
            ArchiveKind.TAR_BZ2 -> TarArchiveInputStream(BZip2CompressorInputStream(raw))
            ArchiveKind.TAR_XZ -> TarArchiveInputStream(XZCompressorInputStream(raw))
            else -> {
                raw.close()
                throw ArchiveOpException(OperationError.UNSUPPORTED_ARCHIVE, file.name)
            }
        }
    }

    private fun openSingleCompressor(file: File, kind: ArchiveKind): InputStream {
        val raw = BufferedInputStream(FileInputStream(file))
        return when (kind) {
            ArchiveKind.SINGLE_GZ -> GzipCompressorInputStream(raw)
            ArchiveKind.SINGLE_BZ2 -> BZip2CompressorInputStream(raw)
            ArchiveKind.SINGLE_XZ -> XZCompressorInputStream(raw)
            else -> {
                raw.close()
                throw ArchiveOpException(OperationError.UNSUPPORTED_ARCHIVE, file.name)
            }
        }
    }

    private suspend fun copyStreamCheckingSpace(
        input: InputStream,
        target: File,
        buf: ByteArray,
        mtime: Long,
        availableBytes: () -> Long,
        onChunk: (Long) -> Unit,
    ) {
        var bytesSinceSpaceCheck = 0L
        val tmp = tempFor(target)
        try {
            BufferedOutputStream(FileOutputStream(tmp), buf.size).use { out ->
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val read = input.read(buf)
                    if (read <= 0) break
                    bytesSinceSpaceCheck += read
                    if (bytesSinceSpaceCheck >= 8L * 1024 * 1024) {
                        bytesSinceSpaceCheck = 0L
                        if (availableBytes() < 4L * 1024 * 1024) {
                            throw ArchiveOpException(OperationError.NOT_ENOUGH_SPACE)
                        }
                    }
                    out.write(buf, 0, read)
                    onChunk(read.toLong())
                }
            }
            Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
        } catch (t: Throwable) {
            runCatching { tmp.delete() }
            throw t
        }
        if (mtime > 0L) target.setLastModified(mtime)
    }

    /** Le fichier final n'apparaît (ou n'est remplacé) qu'une fois entièrement écrit. */
    private fun writeViaTemp(target: File, mtime: Long, write: (java.io.OutputStream) -> Unit) {
        val tmp = tempFor(target)
        try {
            BufferedOutputStream(FileOutputStream(tmp)).use(write)
            Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
        } catch (t: Throwable) {
            runCatching { tmp.delete() }
            throw t
        }
        if (mtime > 0L) target.setLastModified(mtime)
    }

    private fun tempFor(target: File): File {
        target.parentFile?.mkdirs()
        return File(target.parentFile, ".${target.name}.cale_part")
    }

    private fun resolveSafeTarget(baseDir: File, baseCanonical: String, entryName: String): File {
        val target = File(baseDir, entryName)
        if (!PathSafetyGuard.isSafeExtractedPath(baseCanonical, target.canonicalPath)) {
            throw ArchiveOpException(OperationError.UNSAFE_ARCHIVE_ENTRY, entryName)
        }
        return target
    }

    private fun matchesPrefix(cleanEntry: String, prefixes: List<String>?): Boolean {
        if (prefixes == null) return true
        val norm = cleanEntry.trim('/')
        return prefixes.any { p -> norm == p || norm.startsWith("$p/") }
    }

    private fun detectKind(name: String): ArchiveKind {
        val lower = name.lowercase(Locale.ROOT)
        return when {
            lower.endsWith(".tar.gz") || lower.endsWith(".tgz") -> ArchiveKind.TAR_GZ
            lower.endsWith(".tar.bz2") || lower.endsWith(".tbz2") -> ArchiveKind.TAR_BZ2
            lower.endsWith(".tar.xz") || lower.endsWith(".txz") -> ArchiveKind.TAR_XZ
            lower.endsWith(".tar") -> ArchiveKind.TAR
            lower.endsWith(".7z") -> ArchiveKind.SEVEN_Z
            lower.endsWith(".rar") -> ArchiveKind.RAR
            lower.endsWith(".gz") -> ArchiveKind.SINGLE_GZ
            lower.endsWith(".bz2") -> ArchiveKind.SINGLE_BZ2
            lower.endsWith(".xz") -> ArchiveKind.SINGLE_XZ
            lower.endsWith(".zip") || lower.endsWith(".cbz") || lower.endsWith(".jar") || lower.endsWith(".apk") -> ArchiveKind.ZIP
            else -> throw ArchiveOpException(OperationError.UNSUPPORTED_ARCHIVE, name)
        }
    }

    private fun stripArchiveExtension(name: String): String {
        val lower = name.lowercase(Locale.ROOT)
        val compounds = listOf(".tar.gz", ".tar.bz2", ".tar.xz")
        for (ext in compounds) {
            if (lower.endsWith(ext)) return name.dropLast(ext.length)
        }
        return name.substringBeforeLast('.', name)
    }

    private enum class ArchiveKind {
        ZIP, TAR, TAR_GZ, TAR_BZ2, TAR_XZ, SEVEN_Z, RAR, SINGLE_GZ, SINGLE_BZ2, SINGLE_XZ
    }
}

class ArchiveOpException(
    val error: OperationError,
    val subject: String? = null,
) : RuntimeException(subject ?: error.name)
