package com.gabrielifrim.cale.core.fs

import android.os.StatFs
import com.gabrielifrim.cale.core.domain.logic.ConflictNameResolver
import com.gabrielifrim.cale.core.domain.logic.PathSafetyGuard
import com.gabrielifrim.cale.core.domain.model.ClipboardMode
import com.gabrielifrim.cale.core.domain.model.ClipboardState
import com.gabrielifrim.cale.core.domain.model.ConflictAction
import com.gabrielifrim.cale.core.domain.model.ConflictDecision
import com.gabrielifrim.cale.core.domain.model.ConflictPrompt
import com.gabrielifrim.cale.core.domain.model.FileOpType
import com.gabrielifrim.cale.core.domain.model.FsPath
import com.gabrielifrim.cale.core.domain.model.OperationError
import com.gabrielifrim.cale.core.domain.model.OperationProgress
import com.gabrielifrim.cale.core.domain.model.OperationStatus
import com.gabrielifrim.cale.core.domain.model.QuickOpError
import com.gabrielifrim.cale.core.domain.model.QuickOpResult
import com.gabrielifrim.cale.core.domain.repository.FileOperationsRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.StandardCopyOption
import java.nio.file.attribute.FileTime
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Moteur centralisé d'opérations fichiers locales :
 * - déplacement O(1) via ATOMIC_MOVE sur le même volume ;
 * - copie tamponnée (256 Ko) via fichier temporaire nettoyé en cas d'annulation ;
 * - préservation de lastModified, vérification d'espace disque, protection boucle symlink ;
 * - conflits interactifs (Remplacer / Renommer / Ignorer / Fusionner + Appliquer à tous) ;
 * - ZIP et extraction intelligente avec garde anti-Zip Slip ;
 * - réindexation MediaStore après chaque lot.
 */
@Singleton
class LocalFileOperationsRepository @Inject constructor(
    private val trashRepository: VolumeTrashRepository,
    private val mediaNotifier: MediaStoreNotifier,
    private val serviceController: OperationServiceController,
) : FileOperationsRepository {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _activeOperation = MutableStateFlow<OperationProgress?>(null)
    override val activeOperation: StateFlow<OperationProgress?> = _activeOperation.asStateFlow()

    private val _clipboard = MutableStateFlow<ClipboardState?>(null)
    override val clipboard: StateFlow<ClipboardState?> = _clipboard.asStateFlow()

    private val _operationCompletedTick = MutableStateFlow(0L)
    override val operationCompletedTick: StateFlow<Long> = _operationCompletedTick.asStateFlow()

    private var currentJob: Job? = null
    @Volatile
    private var pendingConflict: CompletableDeferred<ConflictDecision>? = null

    override fun setClipboard(mode: ClipboardMode, items: List<FsPath>) {
        _clipboard.value = if (items.isEmpty()) null else ClipboardState(mode, items.distinct())
    }

    override fun clearClipboard() {
        _clipboard.value = null
    }

    override suspend fun createFolder(parent: FsPath, name: String): QuickOpResult = withContext(Dispatchers.IO) {
        val clean = name.trim()
        if (!PathSafetyGuard.isValidEntryName(clean)) return@withContext QuickOpResult.Failure(QuickOpError.INVALID_NAME)
        val parentDir = File(parent.raw)
        if (!parentDir.isDirectory) return@withContext QuickOpResult.Failure(QuickOpError.NOT_FOUND)
        val target = File(parentDir, clean)
        if (target.exists()) return@withContext QuickOpResult.Failure(QuickOpError.ALREADY_EXISTS)
        val ok = runCatching { Files.createDirectory(target.toPath()); true }.getOrDefault(false)
        if (!ok) return@withContext QuickOpResult.Failure(QuickOpError.ACCESS_DENIED)
        mediaNotifier.notifyPaths(listOf(FsPath(target.absolutePath)))
        bumpCompletedTick()
        QuickOpResult.Success
    }

    override suspend fun rename(path: FsPath, newName: String): QuickOpResult = withContext(Dispatchers.IO) {
        val clean = newName.trim()
        if (!PathSafetyGuard.isValidEntryName(clean)) return@withContext QuickOpResult.Failure(QuickOpError.INVALID_NAME)
        val src = File(path.raw)
        if (!src.exists()) return@withContext QuickOpResult.Failure(QuickOpError.NOT_FOUND)
        val parent = src.parentFile ?: return@withContext QuickOpResult.Failure(QuickOpError.ACCESS_DENIED)
        val dst = File(parent, clean)
        if (dst.absolutePath == src.absolutePath) return@withContext QuickOpResult.Success
        if (dst.exists()) return@withContext QuickOpResult.Failure(QuickOpError.ALREADY_EXISTS)
        val ok = runCatching {
            Files.move(src.toPath(), dst.toPath(), StandardCopyOption.ATOMIC_MOVE)
            true
        }.getOrElse {
            runCatching { Files.move(src.toPath(), dst.toPath()); true }.getOrDefault(false)
        }
        if (!ok) return@withContext QuickOpResult.Failure(QuickOpError.IO_ERROR)
        mediaNotifier.notifyPaths(listOf(path, FsPath(dst.absolutePath)))
        bumpCompletedTick()
        QuickOpResult.Success
    }

    override fun startCopy(sources: List<FsPath>, destinationDir: FsPath) {
        launchOperation(FileOpType.COPY) { ctx ->
            executeCopyOrMove(sources, destinationDir, isMove = false, ctx = ctx)
        }
    }

    override fun startMove(sources: List<FsPath>, destinationDir: FsPath) {
        launchOperation(FileOpType.MOVE) { ctx ->
            executeCopyOrMove(sources, destinationDir, isMove = true, ctx = ctx)
            clearClipboard()
        }
    }

    override fun startTrash(sources: List<FsPath>) {
        launchOperation(FileOpType.TRASH) { ctx ->
            val createdIds = mutableListOf<String>()
            ctx.updateTotal(sources.size, 0L)
            for ((index, srcPath) in sources.withIndex()) {
                currentCoroutineContext().ensureActive()
                val file = File(srcPath.raw)
                ctx.report(currentFileName = file.name, processedFiles = index)
                val trashed = trashRepository.moveToTrash(file)
                if (trashed != null) {
                    createdIds += trashed.id
                }
            }
            trashRepository.refresh()
            ctx.setTrashIds(createdIds)
            ctx.report(processedFiles = sources.size)
            val failed = sources.size - createdIds.size
            if (failed > 0) throw OperationFailure(OperationError.TRASH_FAILED, failed.toString())
        }
    }

    override fun startRestore(trashIds: List<String>) {
        launchOperation(FileOpType.RESTORE) { ctx ->
            trashRepository.refresh()
            ctx.updateTotal(trashIds.size, 0L)
            for ((index, id) in trashIds.withIndex()) {
                currentCoroutineContext().ensureActive()
                val item = trashRepository.findItemById(id) ?: continue
                ctx.report(currentFileName = item.displayName, processedFiles = index)
                trashRepository.restoreItem(item)
            }
            trashRepository.refresh()
            ctx.report(processedFiles = trashIds.size)
        }
    }

    override fun startDeletePermanent(trashIds: List<String>) {
        launchOperation(FileOpType.DELETE_PERMANENT) { ctx ->
            trashRepository.refresh()
            ctx.updateTotal(trashIds.size, 0L)
            for ((index, id) in trashIds.withIndex()) {
                currentCoroutineContext().ensureActive()
                val item = trashRepository.findItemById(id) ?: continue
                ctx.report(currentFileName = item.displayName, processedFiles = index)
                trashRepository.deleteTrashItemInternal(item)
            }
            trashRepository.refresh()
            ctx.report(processedFiles = trashIds.size)
        }
    }

    override fun startZip(sources: List<FsPath>, destinationDir: FsPath, archiveName: String) {
        launchOperation(FileOpType.ZIP) { ctx ->
            val rawName = archiveName.trim().ifEmpty { "archive.zip" }
            val withExt = if (rawName.lowercase().endsWith(".zip")) rawName else "$rawName.zip"
            if (!PathSafetyGuard.isValidEntryName(withExt)) throw OperationFailure(OperationError.INVALID_NAME, rawName)
            val destFolder = File(destinationDir.raw)
            val finalName = ConflictNameResolver.resolveUniqueName(withExt, isDirectory = false) {
                File(destFolder, it).exists()
            }
            val destZip = File(destFolder, finalName)
            val tmpZip = File(destFolder, ".${finalName}.cale_part")

            val srcFiles = sources.map { File(it.raw) }.filter { it.exists() }
            val stats = scanStats(srcFiles)
            ctx.updateTotal(stats.fileCount.coerceAtLeast(1), stats.totalBytes)

            val buf = ByteArray(BUFFER_SIZE)
            try {
                ZipOutputStream(BufferedOutputStream(FileOutputStream(tmpZip))).use { zos ->
                    for (src in srcFiles) {
                        addFileToZip(zos, src, src.name, buf, ctx)
                    }
                }
                Files.move(tmpZip.toPath(), destZip.toPath(), StandardCopyOption.REPLACE_EXISTING)
                mediaNotifier.notifyPaths(listOf(FsPath(destZip.absolutePath)))
            } catch (t: Throwable) {
                runCatching { tmpZip.delete() }
                throw t
            }
        }
    }

    override fun startUnzip(archivePath: FsPath, destinationDir: FsPath) {
        launchOperation(FileOpType.UNZIP) { ctx ->
            val archiveFile = File(archivePath.raw)
            if (!archiveFile.isFile) throw OperationFailure(OperationError.ARCHIVE_MISSING, archiveFile.name)

            // Passe 1 : lister les entrées pour décider l'extraction intelligente (smart extract).
            val entryNames = mutableListOf<String>()
            var estimatedTotalBytes = 0L
            ZipInputStream(BufferedInputStream(FileInputStream(archiveFile))).use { zis ->
                while (true) {
                    val entry = zis.nextEntry ?: break
                    entryNames += entry.name
                    if (entry.size > 0L) estimatedTotalBytes += entry.size
                    zis.closeEntry()
                }
            }

            val baseDest = File(destinationDir.raw)
            val wrap = PathSafetyGuard.shouldWrapExtractionInSubfolder(entryNames)
            val targetRoot = if (wrap) {
                val baseName = archiveFile.nameWithoutExtension.ifBlank { "archive" }
                val uniqueDir = ConflictNameResolver.resolveUniqueName(baseName, isDirectory = true) {
                    File(baseDest, it).exists()
                }
                File(baseDest, uniqueDir).apply { mkdirs() }
            } else {
                baseDest
            }

            val rootCanonical = targetRoot.canonicalPath
            val availBytes = availableBytes(baseDest)
            if (estimatedTotalBytes > 0L && estimatedTotalBytes > availBytes) {
                throw OperationFailure(OperationError.NOT_ENOUGH_SPACE)
            }

            ctx.updateTotal(entryNames.size.coerceAtLeast(1), estimatedTotalBytes)
            val touched = mutableListOf<FsPath>()
            val buf = ByteArray(BUFFER_SIZE)
            var extractedTotal = 0L
            var idx = 0

            ZipInputStream(BufferedInputStream(FileInputStream(archiveFile))).use { zis ->
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val entry = zis.nextEntry ?: break
                    idx++
                    val outFile = File(targetRoot, entry.name)
                    val outCanonical = outFile.canonicalPath
                    if (!PathSafetyGuard.isSafeExtractedPath(rootCanonical, outCanonical)) {
                        throw OperationFailure(OperationError.UNSAFE_ARCHIVE_ENTRY, entry.name)
                    }
                    ctx.report(currentFileName = outFile.name, processedFiles = idx)

                    if (entry.isDirectory) {
                        outFile.mkdirs()
                    } else {
                        outFile.parentFile?.mkdirs()
                        val tmp = File(outFile.parentFile, ".${outFile.name}.cale_part")
                        try {
                            BufferedOutputStream(FileOutputStream(tmp)).use { bos ->
                                while (true) {
                                    currentCoroutineContext().ensureActive()
                                    val read = zis.read(buf)
                                    if (read <= 0) break
                                    extractedTotal += read
                                    if (extractedTotal > availBytes) {
                                        throw OperationFailure(OperationError.NOT_ENOUGH_SPACE)
                                    }
                                    bos.write(buf, 0, read)
                                    ctx.addBytes(read.toLong())
                                }
                            }
                            val finalOut = resolveTargetForConflict(
                                desired = outFile,
                                sourceSize = tmp.length(),
                                sourceMtime = entry.time.takeIf { it > 0L } ?: System.currentTimeMillis(),
                                isDirectory = false,
                                ctx = ctx,
                            )
                            if (finalOut != null) {
                                Files.move(tmp.toPath(), finalOut.toPath(), StandardCopyOption.REPLACE_EXISTING)
                                if (entry.time > 0L) {
                                    runCatching { Files.setLastModifiedTime(finalOut.toPath(), FileTime.fromMillis(entry.time)) }
                                }
                                touched += FsPath(finalOut.absolutePath)
                            } else {
                                runCatching { tmp.delete() }
                            }
                        } catch (t: Throwable) {
                            runCatching { tmp.delete() }
                            throw t
                        }
                    }
                    zis.closeEntry()
                }
            }
            mediaNotifier.notifyPaths(touched)
        }
    }

    override fun resolveConflict(decision: ConflictDecision) {
        pendingConflict?.complete(decision)
    }

    override fun cancelActiveOperation() {
        pendingConflict?.cancel()
        currentJob?.cancel()
    }

    override fun dismissFinishedOperation() {
        val cur = _activeOperation.value ?: return
        if (cur.status != OperationStatus.RUNNING && cur.status != OperationStatus.WAITING_CONFLICT) {
            _activeOperation.value = null
        }
    }

    private fun launchOperation(
        type: FileOpType,
        block: suspend (OpContext) -> Unit,
    ) {
        // Une seule opération à la fois : en lancer une autre annulait la première en silence,
        // et son annulation marquait la nouvelle « annulée » (bandeau Annuler perdu).
        // shortcut: la demande est ignorée tant que le bandeau montre l'opération en cours ; file d'attente si besoin.
        val running = _activeOperation.value?.status
        if (running == OperationStatus.RUNNING || running == OperationStatus.WAITING_CONFLICT) return
        val id = UUID.randomUUID().toString()
        val ctx = OpContext(id, type)
        _activeOperation.value = OperationProgress(id = id, type = type, status = OperationStatus.RUNNING)
        serviceController.ensureStarted()

        currentJob = scope.launch {
            try {
                block(ctx)
                _activeOperation.update { cur ->
                    cur?.copy(
                        status = OperationStatus.COMPLETED,
                        conflict = null,
                        affectedTrashIds = ctx.trashIds,
                    )
                }
                bumpCompletedTick()
            } catch (_: CancellationException) {
                _activeOperation.update { cur ->
                    cur?.copy(status = OperationStatus.CANCELLED, conflict = null)
                }
            } catch (e: Exception) {
                val failure = e as? OperationFailure
                _activeOperation.update { cur ->
                    cur?.copy(
                        status = OperationStatus.FAILED,
                        conflict = null,
                        error = failure?.error ?: OperationError.IO,
                        errorDetail = failure?.subject ?: e.message ?: e.javaClass.simpleName,
                    )
                }
            } finally {
                pendingConflict = null
                serviceController.stopIfIdle()
            }
        }
    }

    private suspend fun executeCopyOrMove(
        sources: List<FsPath>,
        destinationDir: FsPath,
        isMove: Boolean,
        ctx: OpContext,
    ) {
        val destFolder = File(destinationDir.raw)
        if (!destFolder.isDirectory) throw OperationFailure(OperationError.TARGET_MISSING, destFolder.name)
        val destCanonical = destFolder.canonicalPath
        val srcFiles = sources.map { File(it.raw) }.filter { it.exists() }

        for (src in srcFiles) {
            if (src.isDirectory && PathSafetyGuard.isSelfOrDescendant(src.canonicalPath, destCanonical)) {
                throw OperationFailure(OperationError.INTO_ITSELF, src.name)
            }
        }

        val stats = scanStats(srcFiles)
        if (!isMove) {
            val avail = availableBytes(destFolder)
            if (stats.totalBytes > avail) {
                throw OperationFailure(OperationError.NOT_ENOUGH_SPACE)
            }
        }
        ctx.updateTotal(stats.fileCount.coerceAtLeast(srcFiles.size), stats.totalBytes)

        val touched = mutableListOf<FsPath>()
        val buf = ByteArray(BUFFER_SIZE)

        for (src in srcFiles) {
            currentCoroutineContext().ensureActive()
            val desired = File(destFolder, src.name)
            if (src.canonicalPath == desired.canonicalPath) {
                if (isMove) continue
                val autoName = ConflictNameResolver.resolveUniqueName(src.name, src.isDirectory) {
                    File(destFolder, it).exists()
                }
                copyRecursively(src, File(destFolder, autoName), isMove = false, buf = buf, ctx = ctx, touched = touched)
                continue
            }

            if (isMove && !desired.exists()) {
                val movedAtomic = runCatching {
                    Files.move(src.toPath(), desired.toPath(), StandardCopyOption.ATOMIC_MOVE)
                    true
                }.getOrDefault(false)
                if (movedAtomic) {
                    touched += FsPath(src.absolutePath)
                    touched += FsPath(desired.absolutePath)
                    ctx.incFiles(1)
                    continue
                }
            }

            copyRecursively(src, desired, isMove = isMove, buf = buf, ctx = ctx, touched = touched)
        }
        mediaNotifier.notifyPaths(touched)
    }

    private suspend fun copyRecursively(
        src: File,
        desiredDest: File,
        isMove: Boolean,
        buf: ByteArray,
        ctx: OpContext,
        touched: MutableList<FsPath>,
    ) {
        currentCoroutineContext().ensureActive()
        val srcPath = src.toPath()
        if (Files.isSymbolicLink(srcPath)) return

        if (src.isDirectory) {
            val targetDir = if (desiredDest.exists()) {
                val decision = askOrReuseConflict(
                    ConflictPrompt(
                        fileName = src.name,
                        sourceSizeBytes = 0L,
                        sourceModifiedMs = src.lastModified(),
                        destSizeBytes = 0L,
                        destModifiedMs = desiredDest.lastModified(),
                        isDirectoryConflict = true,
                    ),
                    ctx,
                )
                when (decision.action) {
                    ConflictAction.SKIP -> return
                    ConflictAction.MERGE, ConflictAction.REPLACE -> desiredDest
                    ConflictAction.RENAME_AUTO -> {
                        val parent = desiredDest.parentFile ?: return
                        val unique = ConflictNameResolver.resolveUniqueName(desiredDest.name, isDirectory = true) {
                            File(parent, it).exists()
                        }
                        File(parent, unique).apply { mkdirs() }
                    }
                }
            } else {
                desiredDest.apply { mkdirs() }
            }

            val children = src.listFiles().orEmpty()
            for (child in children) {
                copyRecursively(child, File(targetDir, child.name), isMove, buf, ctx, touched)
            }
            runCatching { Files.setLastModifiedTime(targetDir.toPath(), FileTime.fromMillis(src.lastModified())) }
            if (isMove) {
                runCatching { Files.deleteIfExists(srcPath) }
                touched += FsPath(src.absolutePath)
            }
            touched += FsPath(targetDir.absolutePath)
        } else {
            ctx.report(currentFileName = src.name)
            val finalDest = resolveTargetForConflict(
                desired = desiredDest,
                sourceSize = src.length(),
                sourceMtime = src.lastModified(),
                isDirectory = false,
                ctx = ctx,
            ) ?: return

            if (isMove) {
                val fastMoved = runCatching {
                    Files.move(srcPath, finalDest.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
                    true
                }.getOrDefault(false)
                if (fastMoved) {
                    ctx.incFiles(1)
                    ctx.addBytes(finalDest.length())
                    touched += FsPath(src.absolutePath)
                    touched += FsPath(finalDest.absolutePath)
                    return
                }
            }

            finalDest.parentFile?.mkdirs()
            val tmp = File(finalDest.parentFile, ".${finalDest.name}.cale_part")
            try {
                BufferedInputStream(FileInputStream(src)).use { input ->
                    BufferedOutputStream(FileOutputStream(tmp)).use { output ->
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val n = input.read(buf)
                            if (n <= 0) break
                            output.write(buf, 0, n)
                            ctx.addBytes(n.toLong())
                        }
                        output.flush()
                    }
                }
                Files.move(tmp.toPath(), finalDest.toPath(), StandardCopyOption.REPLACE_EXISTING)
                runCatching { Files.setLastModifiedTime(finalDest.toPath(), FileTime.fromMillis(src.lastModified())) }
                if (isMove) {
                    Files.deleteIfExists(srcPath)
                    touched += FsPath(src.absolutePath)
                }
                touched += FsPath(finalDest.absolutePath)
                ctx.incFiles(1)
            } catch (t: Throwable) {
                runCatching { tmp.delete() }
                throw t
            }
        }
    }

    private suspend fun addFileToZip(
        zos: ZipOutputStream,
        file: File,
        entryName: String,
        buf: ByteArray,
        ctx: OpContext,
    ) {
        currentCoroutineContext().ensureActive()
        if (Files.isSymbolicLink(file.toPath())) return
        if (file.isDirectory) {
            val dirEntry = if (entryName.endsWith("/")) entryName else "$entryName/"
            zos.putNextEntry(ZipEntry(dirEntry).apply { time = file.lastModified() })
            zos.closeEntry()
            for (child in file.listFiles().orEmpty()) {
                addFileToZip(zos, child, "$dirEntry${child.name}", buf, ctx)
            }
        } else {
            ctx.report(currentFileName = file.name)
            zos.putNextEntry(ZipEntry(entryName).apply { time = file.lastModified() })
            BufferedInputStream(FileInputStream(file)).use { input ->
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val n = input.read(buf)
                    if (n <= 0) break
                    zos.write(buf, 0, n)
                    ctx.addBytes(n.toLong())
                }
            }
            zos.closeEntry()
            ctx.incFiles(1)
        }
    }

    private suspend fun resolveTargetForConflict(
        desired: File,
        sourceSize: Long,
        sourceMtime: Long,
        isDirectory: Boolean,
        ctx: OpContext,
    ): File? {
        if (!desired.exists()) return desired
        val decision = askOrReuseConflict(
            ConflictPrompt(
                fileName = desired.name,
                sourceSizeBytes = sourceSize,
                sourceModifiedMs = sourceMtime,
                destSizeBytes = desired.length(),
                destModifiedMs = desired.lastModified(),
                isDirectoryConflict = isDirectory,
            ),
            ctx,
        )
        return when (decision.action) {
            ConflictAction.SKIP -> null
            ConflictAction.REPLACE, ConflictAction.MERGE -> desired
            ConflictAction.RENAME_AUTO -> {
                val parent = desired.parentFile ?: return desired
                val unique = ConflictNameResolver.resolveUniqueName(desired.name, isDirectory) {
                    File(parent, it).exists()
                }
                File(parent, unique)
            }
        }
    }

    private suspend fun askOrReuseConflict(prompt: ConflictPrompt, ctx: OpContext): ConflictDecision {
        // « Fusionner pour tous » sur un dossier ne doit jamais devenir « Remplacer » pour les fichiers.
        val sticky = if (prompt.isDirectoryConflict) ctx.stickyDirAction else ctx.stickyFileAction
        sticky?.let { return ConflictDecision(it, applyToAll = true) }
        val deferred = CompletableDeferred<ConflictDecision>()
        pendingConflict = deferred
        _activeOperation.update { cur ->
            cur?.copy(status = OperationStatus.WAITING_CONFLICT, conflict = prompt)
        }
        val decision = deferred.await()
        pendingConflict = null
        if (decision.applyToAll) {
            if (prompt.isDirectoryConflict) ctx.stickyDirAction = decision.action else ctx.stickyFileAction = decision.action
        }
        _activeOperation.update { cur ->
            cur?.copy(status = OperationStatus.RUNNING, conflict = null)
        }
        return decision
    }

    private fun scanStats(files: List<File>): ScanStats {
        var count = 0
        var bytes = 0L
        val stack = ArrayDeque(files)
        while (stack.isNotEmpty()) {
            val cur = stack.removeLast()
            val p = cur.toPath()
            if (Files.isSymbolicLink(p)) continue
            if (Files.isDirectory(p, LinkOption.NOFOLLOW_LINKS)) {
                cur.listFiles()?.forEach { stack.add(it) }
            } else {
                count++
                bytes += cur.length().coerceAtLeast(0L)
            }
        }
        return ScanStats(count, bytes)
    }

    private fun availableBytes(dir: File): Long =
        runCatching { StatFs(dir.absolutePath).availableBytes }.getOrDefault(Long.MAX_VALUE)

    private fun bumpCompletedTick() {
        _operationCompletedTick.update { it + 1L }
    }

    private data class ScanStats(val fileCount: Int, val totalBytes: Long)

    private class OperationFailure(val error: OperationError, val subject: String? = null) : Exception(error.name)

    private inner class OpContext(
        val id: String,
        val type: FileOpType,
    ) {
        private val startedAtMs = System.currentTimeMillis()
        private var lastEmitMs = 0L
        private var processedFiles = 0
        private var totalFiles = 0
        private var processedBytes = 0L
        private var totalBytes = 0L
        private var currentFileName = ""
        var stickyDirAction: ConflictAction? = null
        var stickyFileAction: ConflictAction? = null
        var trashIds: List<String> = emptyList()
            private set

        fun setTrashIds(ids: List<String>) {
            trashIds = ids
        }

        fun updateTotal(files: Int, bytes: Long) {
            totalFiles = files
            totalBytes = bytes
            emit(force = true)
        }

        fun incFiles(delta: Int) {
            processedFiles += delta
            emit(force = false)
        }

        fun addBytes(delta: Long) {
            processedBytes += delta
            emit(force = false)
        }

        fun report(currentFileName: String = this.currentFileName, processedFiles: Int = this.processedFiles) {
            this.currentFileName = currentFileName
            this.processedFiles = processedFiles
            emit(force = true)
        }

        private fun emit(force: Boolean) {
            val now = System.currentTimeMillis()
            if (!force && now - lastEmitMs < 120L) return
            lastEmitMs = now
            val elapsedSec = ((now - startedAtMs).coerceAtLeast(100L)) / 1000.0
            val speed = (processedBytes / elapsedSec).toLong().coerceAtLeast(0L)
            _activeOperation.update { cur ->
                cur?.copy(
                    currentFileName = currentFileName,
                    processedFiles = processedFiles,
                    totalFiles = totalFiles,
                    processedBytes = processedBytes,
                    totalBytes = totalBytes,
                    speedBytesPerSec = speed,
                )
            }
        }
    }

    private companion object {
        const val BUFFER_SIZE = 256 * 1024
    }
}
