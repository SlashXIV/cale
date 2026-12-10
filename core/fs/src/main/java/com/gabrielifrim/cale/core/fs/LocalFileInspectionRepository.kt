package com.gabrielifrim.cale.core.fs

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import com.gabrielifrim.cale.core.domain.logic.FileKindClassifier
import com.gabrielifrim.cale.core.domain.logic.FsUriScheme
import com.gabrielifrim.cale.core.domain.model.ApkInspectInfo
import com.gabrielifrim.cale.core.domain.model.DiskAnalysisProgress
import com.gabrielifrim.cale.core.domain.model.DuplicateGroup
import com.gabrielifrim.cale.core.domain.model.DuplicateScanPhase
import com.gabrielifrim.cale.core.domain.model.DuplicateScanProgress
import com.gabrielifrim.cale.core.domain.model.FileChecksums
import com.gabrielifrim.cale.core.domain.model.FileNode
import com.gabrielifrim.cale.core.domain.model.FsPath
import com.gabrielifrim.cale.core.domain.model.StorageTreeNode
import com.gabrielifrim.cale.core.domain.model.TextPreviewContent
import com.gabrielifrim.cale.core.domain.repository.FileInspectionRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.RandomAccessFile
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Paths
import java.nio.file.attribute.BasicFileAttributes
import java.security.MessageDigest
import java.util.ArrayDeque
import java.util.Locale
import java.util.zip.CRC32
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Inspection locale de fichiers (zéro dépendance externe) :
 * - empreintes MD5 / SHA-1 / SHA-256 / SHA-512 / CRC32 en une seule passe tamponnée ;
 * - inspecteur APK natif PackageManager (version, SDK, permissions, signature SHA-256) ;
 * - lecture texte/code/JSON/Markdown bornée ;
 * - analyseur d'espace disque « Pesée de cale » (parcours NIO2 NOFOLLOW_LINKS).
 */
@Singleton
class LocalFileInspectionRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val safDelegate: SafFileSystemDelegate,
) : FileInspectionRepository {

    override suspend fun computeChecksums(path: FsPath): FileChecksums? = withContext(Dispatchers.IO) {
        val stream = when {
            FsUriScheme.isLocalPath(path) -> {
                val file = File(path.raw)
                if (!file.isFile) return@withContext null
                BufferedInputStream(FileInputStream(file), 256 * 1024)
            }
            FsUriScheme.isSafPath(path) -> safDelegate.openInputStream(path)?.buffered(256 * 1024)
            else -> null
        } ?: return@withContext null

        val md5 = MessageDigest.getInstance("MD5")
        val sha1 = MessageDigest.getInstance("SHA-1")
        val sha256 = MessageDigest.getInstance("SHA-256")
        val sha512 = MessageDigest.getInstance("SHA-512")
        val crc32 = CRC32()
        val buf = ByteArray(256 * 1024)

        stream.use { input ->
            while (true) {
                currentCoroutineContext().ensureActive()
                val read = input.read(buf)
                if (read <= 0) break
                md5.update(buf, 0, read)
                sha1.update(buf, 0, read)
                sha256.update(buf, 0, read)
                sha512.update(buf, 0, read)
                crc32.update(buf, 0, read)
            }
        }

        FileChecksums(
            md5 = md5.digest().toHex(),
            sha1 = sha1.digest().toHex(),
            sha256 = sha256.digest().toHex(),
            sha512 = sha512.digest().toHex(),
            crc32 = "%08x".format(Locale.ROOT, crc32.value),
        )
    }

    @Suppress("DEPRECATION")
    override suspend fun inspectApk(path: FsPath): ApkInspectInfo? = withContext(Dispatchers.IO) {
        if (!FsUriScheme.isLocalPath(path)) return@withContext null
        val file = File(path.raw)
        if (!file.isFile) return@withContext null

        val pm = context.packageManager
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            PackageManager.GET_PERMISSIONS or PackageManager.GET_SIGNING_CERTIFICATES
        } else {
            PackageManager.GET_PERMISSIONS or PackageManager.GET_SIGNATURES
        }

        val info = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageArchiveInfo(file.absolutePath, PackageManager.PackageInfoFlags.of(flags.toLong()))
            } else {
                pm.getPackageArchiveInfo(file.absolutePath, flags)
            }
        }.getOrNull() ?: return@withContext null

        val appInfo = info.applicationInfo
        appInfo?.sourceDir = file.absolutePath
        appInfo?.publicSourceDir = file.absolutePath

        val appLabel = appInfo?.loadLabel(pm)?.toString()?.takeIf { it.isNotBlank() } ?: info.packageName
        val versionCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) info.longVersionCode else info.versionCode.toLong()
        val sigBytes = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            info.signingInfo?.apkContentsSigners?.firstOrNull()?.toByteArray()
                ?: info.signingInfo?.signingCertificateHistory?.firstOrNull()?.toByteArray()
        } else {
            info.signatures?.firstOrNull()?.toByteArray()
        }
        val signingSha256 = sigBytes?.let { bytes ->
            MessageDigest.getInstance("SHA-256").digest(bytes)
                .joinToString(":") { "%02X".format(Locale.ROOT, it) }
        }

        ApkInspectInfo(
            packageName = info.packageName,
            appLabel = appLabel,
            versionName = info.versionName ?: "—",
            versionCode = versionCode,
            minSdk = appInfo?.minSdkVersion ?: 0,
            targetSdk = appInfo?.targetSdkVersion ?: 0,
            permissions = info.requestedPermissions?.sorted().orEmpty(),
            signingSha256 = signingSha256,
        )
    }

    override suspend fun readTextPreview(path: FsPath, maxBytes: Int): TextPreviewContent? = withContext(Dispatchers.IO) {
        val (fileName, totalBytes, rawBytes) = when {
            FsUriScheme.isLocalPath(path) -> {
                val file = File(path.raw)
                if (!file.isFile) return@withContext null
                val total = file.length()
                val toRead = total.coerceAtMost(maxBytes.toLong()).toInt()
                val data = ByteArray(toRead)
                FileInputStream(file).use { input ->
                    var offset = 0
                    while (offset < toRead) {
                        val n = input.read(data, offset, toRead - offset)
                        if (n <= 0) break
                        offset += n
                    }
                    Triple(file.name, total, if (offset == toRead) data else data.copyOf(offset))
                }
            }
            FsUriScheme.isSafPath(path) -> {
                val name = safDelegate.queryDisplayName(path) ?: path.fileName
                val input = safDelegate.openInputStream(path) ?: return@withContext null
                val data = input.use { it.readNBytesCompat(maxBytes + 1) }
                val truncated = data.size > maxBytes
                val slice = if (truncated) data.copyOf(maxBytes) else data
                Triple(name, if (truncated) maxBytes.toLong() + 1L else slice.size.toLong(), slice)
            }
            else -> return@withContext null
        }

        val probeLen = rawBytes.size.coerceAtMost(4096)
        var isBinary = false
        for (i in 0 until probeLen) {
            if (rawBytes[i] == 0.toByte()) {
                isBinary = true
                break
            }
        }
        val ext = fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)
        TextPreviewContent(
            fileName = fileName,
            text = if (isBinary) "" else String(rawBytes, StandardCharsets.UTF_8),
            totalBytes = totalBytes,
            isTruncated = totalBytes > maxBytes.toLong(),
            isBinary = isBinary,
            isJson = ext == "json",
            isMarkdown = ext == "md" || ext == "markdown",
        )
    }

    override fun analyzeDirectory(root: FsPath): Flow<DiskAnalysisProgress> = flow {
        val rootPath = Paths.get(root.raw)
        if (!Files.isDirectory(rootPath, LinkOption.NOFOLLOW_LINKS)) {
            emit(DiskAnalysisProgress(isComplete = true, root = null))
            return@flow
        }

        // Agrégation à la volée dans un arbre de dossiers léger (zéro liste plate en mémoire,
        // seuls les dossiers + les 24 plus gros fichiers directs par dossier sont conservés).
        class DirAcc(
            val path: FsPath,
            val name: String,
            var directFilesBytes: Long = 0L,
            var directFileCount: Int = 0,
            val subDirs: MutableList<DirAcc> = mutableListOf(),
            val topFiles: MutableList<StorageTreeNode> = mutableListOf(),
        )

        val rootAcc = DirAcc(root, root.fileName)
        val queue = ArrayDeque<Pair<java.nio.file.Path, DirAcc>>()
        queue.add(rootPath to rootAcc)
        var scannedFiles = 0
        var scannedBytes = 0L
        var lastEmit = 0L

        while (queue.isNotEmpty()) {
            currentCoroutineContext().ensureActive()
            val (dir, acc) = queue.removeFirst()
            val now = System.currentTimeMillis()
            if (now - lastEmit >= 150L) {
                lastEmit = now
                emit(
                    DiskAnalysisProgress(
                        scannedFiles = scannedFiles,
                        scannedBytes = scannedBytes,
                        currentFolder = dir.fileName?.toString() ?: dir.toString(),
                        isComplete = false,
                    ),
                )
            }

            try {
                Files.newDirectoryStream(dir).use { stream ->
                    for (entry in stream) {
                        currentCoroutineContext().ensureActive()
                        val name = entry.fileName?.toString() ?: continue
                        if (name == ".CaleTrash") continue
                        val attrs = runCatching {
                            Files.readAttributes(entry, BasicFileAttributes::class.java, LinkOption.NOFOLLOW_LINKS)
                        }.getOrNull() ?: continue
                        if (attrs.isSymbolicLink) continue
                        val entryFs = FsPath(entry.toAbsolutePath().toString())
                        if (attrs.isDirectory) {
                            val childAcc = DirAcc(entryFs, name)
                            acc.subDirs += childAcc
                            queue.addLast(entry to childAcc)
                        } else {
                            val size = attrs.size().coerceAtLeast(0L)
                            scannedFiles++
                            scannedBytes += size
                            acc.directFilesBytes += size
                            acc.directFileCount++
                            if (acc.topFiles.size < MAX_FILES_PER_DIR_NODE) {
                                acc.topFiles += StorageTreeNode(entryFs, name, size, 1, isDirectory = false)
                            } else {
                                val minIdx = acc.topFiles.indices.minByOrNull { acc.topFiles[it].totalBytes } ?: -1
                                if (minIdx >= 0 && size > acc.topFiles[minIdx].totalBytes) {
                                    acc.topFiles[minIdx] = StorageTreeNode(entryFs, name, size, 1, isDirectory = false)
                                }
                            }
                        }
                    }
                }
            } catch (e: Exception) {
                // Dossiers protégés (ex. Android/data sans Shizuku) ignorés proprement ; l'annulation remonte.
                if (e is kotlinx.coroutines.CancellationException) throw e
            }
        }

        fun freeze(acc: DirAcc): StorageTreeNode {
            val childDirs = acc.subDirs.map { freeze(it) }
            val allChildren = (childDirs + acc.topFiles)
                .sortedWith(compareByDescending<StorageTreeNode> { it.totalBytes }.thenBy { it.name })
            val total = acc.directFilesBytes + childDirs.sumOf { it.totalBytes }
            val count = acc.directFileCount + childDirs.sumOf { it.fileCount }
            return StorageTreeNode(
                path = acc.path,
                name = acc.name,
                totalBytes = total,
                fileCount = count,
                isDirectory = true,
                children = allChildren,
            )
        }

        val tree = freeze(rootAcc)
        emit(
            DiskAnalysisProgress(
                scannedFiles = scannedFiles,
                scannedBytes = scannedBytes,
                currentFolder = root.fileName,
                isComplete = true,
                root = tree,
            ),
        )
    }.flowOn(Dispatchers.IO)

    override fun findDuplicates(root: FsPath): Flow<DuplicateScanProgress> = flow {
        val rootPath = Paths.get(root.raw)
        if (!Files.isDirectory(rootPath, LinkOption.NOFOLLOW_LINKS)) {
            emit(DuplicateScanProgress(phase = DuplicateScanPhase.COMPLETE))
            return@flow
        }

        val bySize = HashMap<Long, MutableList<FileNode>>()
        val queue = ArrayDeque<java.nio.file.Path>()
        queue.add(rootPath)
        var scannedFiles = 0
        var lastEmit = 0L

        while (queue.isNotEmpty()) {
            currentCoroutineContext().ensureActive()
            val dir = queue.removeFirst()
            val now = System.currentTimeMillis()
            if (now - lastEmit >= 150L) {
                lastEmit = now
                emit(DuplicateScanProgress(phase = DuplicateScanPhase.SCANNING_SIZES, scannedFiles = scannedFiles))
            }
            try {
                Files.newDirectoryStream(dir).use { stream ->
                    for (entry in stream) {
                        currentCoroutineContext().ensureActive()
                        val name = entry.fileName?.toString() ?: continue
                        if (name == ".CaleTrash") continue
                        val attrs = runCatching {
                            Files.readAttributes(entry, BasicFileAttributes::class.java, LinkOption.NOFOLLOW_LINKS)
                        }.getOrNull() ?: continue
                        if (attrs.isSymbolicLink) continue
                        if (attrs.isDirectory) {
                            queue.addLast(entry)
                        } else {
                            val size = attrs.size()
                            scannedFiles++
                            if (size <= 0L) continue
                            val ext = FileKindClassifier.extractExtension(name)
                            val node = FileNode(
                                path = FsPath(entry.toAbsolutePath().toString()),
                                name = name,
                                kind = FileKindClassifier.classify(name, isDirectory = false),
                                isDirectory = false,
                                isSymlink = false,
                                isHidden = name.startsWith("."),
                                sizeBytes = size,
                                lastModifiedEpochMs = attrs.lastModifiedTime().toMillis(),
                                extension = ext,
                            )
                            bySize.getOrPut(size) { mutableListOf() }.add(node)
                        }
                    }
                }
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
            }
        }

        val sizeCandidates = bySize.values.filter { it.size >= 2 }
        val totalCandidates = sizeCandidates.sumOf { it.size }
        var verified = 0

        val quickGroups = HashMap<String, MutableList<FileNode>>()
        for (bucket in sizeCandidates) {
            for (node in bucket) {
                currentCoroutineContext().ensureActive()
                val quick = runCatching { computeQuickHash(File(node.path.raw), node.sizeBytes) }.getOrNull() ?: continue
                quickGroups.getOrPut("${node.sizeBytes}:$quick") { mutableListOf() }.add(node)
            }
        }

        val exactGroups = HashMap<String, MutableList<FileNode>>()
        val toConfirm = quickGroups.values.filter { it.size >= 2 }
        val confirmTotal = toConfirm.sumOf { it.size }.coerceAtLeast(1)
        for (bucket in toConfirm) {
            for (node in bucket) {
                currentCoroutineContext().ensureActive()
                val sha = runCatching { computeSha256(File(node.path.raw)) }.getOrNull() ?: continue
                exactGroups.getOrPut(sha) { mutableListOf() }.add(node)
                verified++
                val now = System.currentTimeMillis()
                if (now - lastEmit >= 150L) {
                    lastEmit = now
                    emit(
                        DuplicateScanProgress(
                            phase = DuplicateScanPhase.HASHING_CANDIDATES,
                            scannedFiles = scannedFiles,
                            candidateFiles = confirmTotal,
                            verifiedFiles = verified,
                        ),
                    )
                }
            }
        }

        val finalGroups = exactGroups.entries
            .filter { it.value.size >= 2 }
            .map { (sha, files) ->
                DuplicateGroup(
                    sha256 = sha,
                    sizeBytes = files.first().sizeBytes,
                    files = files.sortedByDescending { it.lastModifiedEpochMs },
                )
            }
            .sortedByDescending { it.reclaimableBytes }

        emit(
            DuplicateScanProgress(
                phase = DuplicateScanPhase.COMPLETE,
                scannedFiles = scannedFiles,
                candidateFiles = totalCandidates,
                verifiedFiles = verified,
                groups = finalGroups,
            ),
        )
    }.flowOn(Dispatchers.IO)

    private fun computeQuickHash(file: File, size: Long): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val chunk = ByteArray(64 * 1024)
        RandomAccessFile(file, "r").use { raf ->
            val firstRead = raf.read(chunk)
            if (firstRead > 0) digest.update(chunk, 0, firstRead)
            if (size > chunk.size) {
                raf.seek((size - chunk.size).coerceAtLeast(0L))
                val tailRead = raf.read(chunk)
                if (tailRead > 0) digest.update(chunk, 0, tailRead)
            }
        }
        return digest.digest().toHex()
    }

    private suspend fun computeSha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val buf = ByteArray(256 * 1024)
        BufferedInputStream(FileInputStream(file), buf.size).use { input ->
            while (true) {
                currentCoroutineContext().ensureActive()
                val n = input.read(buf)
                if (n <= 0) break
                digest.update(buf, 0, n)
            }
        }
        return digest.digest().toHex()
    }

    private companion object {
        const val MAX_FILES_PER_DIR_NODE = 24
    }

    private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(Locale.ROOT, it) }

    private fun java.io.InputStream.readNBytesCompat(limit: Int): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(16 * 1024)
        var remaining = limit
        while (remaining > 0) {
            val n = read(buf, 0, minOf(buf.size, remaining))
            if (n <= 0) break
            out.write(buf, 0, n)
            remaining -= n
        }
        return out.toByteArray()
    }
}
