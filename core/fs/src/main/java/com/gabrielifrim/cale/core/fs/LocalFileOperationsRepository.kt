package com.gabrielifrim.cale.core.fs

import android.os.StatFs
import com.gabrielifrim.cale.core.domain.logic.ConflictNameResolver
import com.gabrielifrim.cale.core.domain.logic.FsUriScheme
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
import com.gabrielifrim.cale.core.domain.model.ShizukuStatus
import com.gabrielifrim.cale.core.domain.repository.FileOperationsRepository
import com.gabrielifrim.cale.core.domain.repository.ShizukuFileSystemGateway
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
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
    private val archiveEngine: ArchiveEngine,
    private val safDelegate: SafFileSystemDelegate,
    private val shizukuGateway: ShizukuFileSystemGateway,
) : FileOperationsRepository {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _activeOperation = MutableStateFlow<OperationProgress?>(null)
    override val activeOperation: StateFlow<OperationProgress?> = _activeOperation.asStateFlow()

    private val _clipboard = MutableStateFlow<ClipboardState?>(null)
    override val clipboard: StateFlow<ClipboardState?> = _clipboard.asStateFlow()

    private val _operationCompletedTick = MutableStateFlow(0L)
    override val operationCompletedTick: StateFlow<Long> = _operationCompletedTick.asStateFlow()

    private val _busyEvents = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    override val busyEvents: SharedFlow<Unit> = _busyEvents.asSharedFlow()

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
        if (FsUriScheme.isSafPath(parent)) {
            val res = safDelegate.createFolder(parent, clean)
            if (res == QuickOpResult.Success) bumpCompletedTick()
            return@withContext res
        }
        if (shizukuGateway.isRestrictedAndroidPath(parent) && shizukuGateway.status.value == ShizukuStatus.READY) {
            val res = shizukuGateway.createFolder(parent, clean)
            if (res == QuickOpResult.Success) bumpCompletedTick()
            return@withContext res
        }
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
        if (FsUriScheme.isSafPath(path)) {
            val res = safDelegate.rename(path, clean)
            if (res == QuickOpResult.Success) bumpCompletedTick()
            return@withContext res
        }
        if (shizukuGateway.isRestrictedAndroidPath(path) && shizukuGateway.status.value == ShizukuStatus.READY) {
            val res = shizukuGateway.rename(path, clean)
            if (res == QuickOpResult.Success) bumpCompletedTick()
            return@withContext res
        }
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

    override suspend fun batchRename(renames: List<Pair<FsPath, String>>): QuickOpResult = withContext(Dispatchers.IO) {
        val effective = renames.filter { (src, newName) -> src.fileName != newName.trim() }
        if (effective.isEmpty()) return@withContext QuickOpResult.Success
        for ((src, newName) in effective) {
            if (!PathSafetyGuard.isValidEntryName(newName.trim())) {
                return@withContext QuickOpResult.Failure(QuickOpError.INVALID_NAME)
            }
            if (!FsUriScheme.isLocalPath(src)) {
                return@withContext QuickOpResult.Failure(QuickOpError.ACCESS_DENIED)
            }
        }

        // Deux passes via noms temporaires uniques : permet les permutations croisées (A↔B) sans collision.
        val token = UUID.randomUUID().toString().take(8)
        val staged = mutableListOf<Triple<File, File, File>>()
        val renamed = mutableSetOf<File>()
        try {
            for ((idx, pair) in effective.withIndex()) {
                val src = File(pair.first.raw)
                val parent = src.parentFile ?: return@withContext QuickOpResult.Failure(QuickOpError.NOT_FOUND)
                val finalDst = File(parent, pair.second.trim())
                val tmp = File(parent, ".cale_rn_${token}_$idx")
                Files.move(src.toPath(), tmp.toPath())
                staged += Triple(src, tmp, finalDst)
            }
            val touched = mutableListOf<FsPath>()
            for ((src, tmp, finalDst) in staged) {
                Files.move(tmp.toPath(), finalDst.toPath())
                renamed += finalDst
                touched += FsPath(src.absolutePath)
                touched += FsPath(finalDst.absolutePath)
            }
            mediaNotifier.notifyPaths(touched)
            bumpCompletedTick()
            QuickOpResult.Success
        } catch (_: Exception) {
            // Rollback complet : les éléments déjà renommés en 2e passe reprennent aussi leur nom d'origine.
            for ((src, tmp, finalDst) in staged.asReversed()) {
                val current = if (finalDst in renamed) finalDst else tmp
                if (current.exists() && !src.exists()) {
                    runCatching { Files.move(current.toPath(), src.toPath()) }
                }
            }
            QuickOpResult.Failure(QuickOpError.IO_ERROR)
        }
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
            var safDeleted = 0
            ctx.updateTotal(sources.size, 0L)
            for ((index, srcPath) in sources.withIndex()) {
                currentCoroutineContext().ensureActive()
                if (FsUriScheme.isSafPath(srcPath)) {
                    val name = safDelegate.queryDisplayName(srcPath) ?: srcPath.fileName
                    ctx.report(currentFileName = name, processedFiles = index)
                    if (safDelegate.delete(srcPath)) safDeleted++
                    continue
                }
                if (shizukuGateway.isRestrictedAndroidPath(srcPath) && shizukuGateway.status.value == ShizukuStatus.READY) {
                    ctx.report(currentFileName = srcPath.fileName, processedFiles = index)
                    if (shizukuGateway.delete(srcPath)) safDeleted++
                    continue
                }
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
            val failed = sources.size - (createdIds.size + safDeleted)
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

    override fun startUnzip(archivePath: FsPath, destinationDir: FsPath, entryPrefixes: List<String>?) {
        launchOperation(FileOpType.UNZIP) { ctx ->
            val archiveFile = File(archivePath.raw)
            if (!archiveFile.isFile) throw OperationFailure(OperationError.ARCHIVE_MISSING, archiveFile.name)
            val baseDest = File(destinationDir.raw)
            if (!baseDest.isDirectory) throw OperationFailure(OperationError.TARGET_MISSING, baseDest.name)

            try {
                val touched = archiveEngine.extractArchive(
                    archiveFile = archiveFile,
                    destinationDir = baseDest,
                    entryPrefixes = entryPrefixes,
                    availableBytes = { availableBytes(baseDest) },
                    resolveConflict = { desired, size, mtime ->
                        resolveTargetForConflict(desired, size, mtime, isDirectory = false, ctx = ctx)
                    },
                ) { fileName, delta, filesDone, totalFiles ->
                    if (totalFiles > 0) ctx.updateTotal(totalFiles, 0L)
                    if (delta > 0L) ctx.addBytes(delta)
                    ctx.report(currentFileName = fileName, processedFiles = filesDone)
                }
                mediaNotifier.notifyPaths(touched)
            } catch (e: ArchiveOpException) {
                throw OperationFailure(e.error, e.subject)
            }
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
        if (running == OperationStatus.RUNNING || running == OperationStatus.WAITING_CONFLICT) {
            _busyEvents.tryEmit(Unit)
            return
        }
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
        if (FsUriScheme.isSafPath(destinationDir) || sources.any { FsUriScheme.isSafPath(it) }) {
            executeSafTransfer(sources, destinationDir, isMove, ctx)
            return
        }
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
        val needsSpaceCheck = !isMove || srcFiles.any { !isSameFileStore(it, destFolder) }
        if (needsSpaceCheck) {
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

    private fun isSameFileStore(src: File, destDir: File): Boolean = runCatching {
        Files.getFileStore(src.toPath()) == Files.getFileStore(destDir.toPath())
    }.getOrDefault(false)

    private suspend fun executeSafTransfer(
        sources: List<FsPath>,
        destinationDir: FsPath,
        isMove: Boolean,
        ctx: OpContext,
    ) {
        val buf = ByteArray(BUFFER_SIZE)
        ctx.updateTotal(sources.size, 0L)
        val touched = mutableListOf<FsPath>()
        for ((index, src) in sources.withIndex()) {
            currentCoroutineContext().ensureActive()
            transferSafEntry(src, destinationDir, isMove, buf, ctx, touched)
            ctx.report(processedFiles = index + 1)
        }
        if (touched.isNotEmpty()) mediaNotifier.notifyPaths(touched)
    }

    private suspend fun transferSafEntry(
        src: FsPath,
        destinationDir: FsPath,
        isMove: Boolean,
        buf: ByteArray,
        ctx: OpContext,
        touched: MutableList<FsPath>,
    ) {
        currentCoroutineContext().ensureActive()
        val srcIsSaf = FsUriScheme.isSafPath(src)
        val dstIsSaf = FsUriScheme.isSafPath(destinationDir)
        val name = if (srcIsSaf) safDelegate.queryDisplayName(src) ?: src.fileName else File(src.raw).name
        ctx.report(currentFileName = name)

        val isDir = if (srcIsSaf) {
            safDelegate.isDirectory(src)
        } else {
            val f = File(src.raw)
            if (Files.isSymbolicLink(f.toPath())) return
            f.isDirectory
        }

        if (isDir) {
            val childDestDir = if (dstIsSaf) {
                safDelegate.createFolderAndReturnPath(destinationDir, name)
                    ?: throw OperationFailure(OperationError.IO, name)
            } else {
                val base = File(destinationDir.raw)
                if (!base.isDirectory) throw OperationFailure(OperationError.TARGET_MISSING, base.name)
                val unique = ConflictNameResolver.resolveUniqueName(name, isDirectory = true) {
                    File(base, it).exists()
                }
                val created = File(base, unique).apply { mkdirs() }
                FsPath(created.absolutePath)
            }
            val children: List<FsPath> = if (srcIsSaf) {
                // Contenu illisible : on échoue. Une liste vide ferait supprimer (déplacement) un dossier jamais copié.
                when (val listing = safDelegate.listDirectory(src, includeHidden = true)) {
                    is com.gabrielifrim.cale.core.domain.model.DirectoryListingResult.Success -> listing.nodes.map { it.path }
                    else -> throw OperationFailure(OperationError.IO, name)
                }
            } else {
                File(src.raw).listFiles().orEmpty()
                    .filterNot { Files.isSymbolicLink(it.toPath()) }
                    .map { FsPath(it.absolutePath) }
            }
            for (child in children) {
                transferSafEntry(child, childDestDir, isMove, buf, ctx, touched)
            }
            if (isMove) {
                // deleteDocument est récursif : on ne supprime le dossier SAF que s'il est bien vidé.
                if (srcIsSaf) {
                    val left = safDelegate.listDirectory(src, includeHidden = true)
                    if (left is com.gabrielifrim.cale.core.domain.model.DirectoryListingResult.Success && left.nodes.isEmpty()) {
                        safDelegate.delete(src)
                    }
                } else {
                    File(src.raw).delete()
                }
            }
            return
        }

        val input = if (srcIsSaf) {
            safDelegate.openInputStream(src)
        } else {
            val f = File(src.raw)
            if (f.isFile) FileInputStream(f) else null
        } ?: throw OperationFailure(OperationError.IO, name)

        var partialLocal: File? = null
        var partialSafUri: android.net.Uri? = null
        val output = if (dstIsSaf) {
            val pair = safDelegate.createDocumentAndOpenOutput(destinationDir, name)
            partialSafUri = pair?.first
            pair?.second
        } else {
            val dstDir = File(destinationDir.raw)
            if (!dstDir.isDirectory) {
                input.close()
                throw OperationFailure(OperationError.TARGET_MISSING, dstDir.name)
            }
            val outName = ConflictNameResolver.resolveUniqueName(name, isDirectory = false) {
                File(dstDir, it).exists()
            }
            val outFile = File(dstDir, outName)
            partialLocal = outFile
            FileOutputStream(outFile)
        } ?: run {
            input.close()
            throw OperationFailure(OperationError.IO, name)
        }

        try {
            input.use { ins ->
                output.use { outs ->
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val n = ins.read(buf)
                        if (n <= 0) break
                        outs.write(buf, 0, n)
                        ctx.addBytes(n.toLong())
                    }
                }
            }
        } catch (t: Throwable) {
            // Aucun fichier tronqué ne reste ni en local ni côté support USB/SAF.
            partialLocal?.delete()
            partialSafUri?.let { safDelegate.deleteUri(it) }
            throw t
        }
        partialLocal?.let { touched += FsPath(it.absolutePath) }
        if (isMove) {
            if (srcIsSaf) safDelegate.delete(src) else File(src.raw).delete()
        }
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
