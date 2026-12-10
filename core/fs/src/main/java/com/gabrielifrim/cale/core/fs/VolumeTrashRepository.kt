package com.gabrielifrim.cale.core.fs

import android.os.Environment
import com.gabrielifrim.cale.core.domain.logic.ConflictNameResolver
import com.gabrielifrim.cale.core.domain.model.FsPath
import com.gabrielifrim.cale.core.domain.model.TrashItem
import com.gabrielifrim.cale.core.domain.model.TrashSummary
import com.gabrielifrim.cale.core.domain.repository.TrashRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.StandardCopyOption
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Serializable
private data class TrashMetaDto(
    val id: String,
    val originalPath: String,
    val trashedName: String,
    val displayName: String,
    val isDirectory: Boolean,
    val sizeBytes: Long,
    val deletedAtEpochMs: Long,
)

/**
 * Corbeille réversible par volume (<volume>/.CaleTrash/) :
 * - déplacement O(1) via rename sur le même volume ;
 * - fichier .nomedia créé automatiquement pour masquer immédiatement les médias supprimés ;
 * - métadonnées JSON à côté de chaque entrée pour survivre aux redémarrages et mises à jour.
 */
@Singleton
class VolumeTrashRepository @Inject constructor(
    private val mediaNotifier: MediaStoreNotifier,
) : TrashRepository {

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val _items = MutableStateFlow<List<TrashItem>>(emptyList())
    override val items: StateFlow<List<TrashItem>> = _items.asStateFlow()

    private val _summary = MutableStateFlow(TrashSummary())
    override val summary: StateFlow<TrashSummary> = _summary.asStateFlow()

    override suspend fun refresh() = withContext(Dispatchers.IO) {
        val roots = discoverVolumeRoots()
        val found = mutableListOf<TrashItem>()
        for (root in roots) {
            val trashDir = File(root, TRASH_DIR_NAME)
            if (!trashDir.isDirectory) continue
            val metaDir = File(trashDir, META_DIR_NAME)
            val metaFiles = metaDir.listFiles { f -> f.isFile && f.name.endsWith(".json") }.orEmpty()
            for (mf in metaFiles) {
                val dto = runCatching { json.decodeFromString<TrashMetaDto>(mf.readText()) }.getOrNull() ?: continue
                val payload = File(trashDir, dto.trashedName)
                if (!payload.exists()) {
                    mf.delete()
                    continue
                }
                found += TrashItem(
                    id = dto.id,
                    originalPath = FsPath(dto.originalPath),
                    trashedPath = FsPath(payload.absolutePath),
                    displayName = dto.displayName,
                    isDirectory = dto.isDirectory,
                    sizeBytes = dto.sizeBytes,
                    deletedAtEpochMs = dto.deletedAtEpochMs,
                    volumeRoot = FsPath(root.absolutePath),
                )
            }
        }
        val sorted = found.sortedByDescending { it.deletedAtEpochMs }
        _items.value = sorted
        _summary.value = TrashSummary(
            itemCount = sorted.size,
            totalBytes = sorted.sumOf { it.sizeBytes },
        )
    }

    override suspend fun purgeExpired(maxAgeDays: Int) = withContext(Dispatchers.IO) {
        refresh()
        val cutoff = System.currentTimeMillis() - maxAgeDays * 86_400_000L
        val expired = _items.value.filter { it.deletedAtEpochMs < cutoff }
        for (item in expired) {
            deleteTrashItemInternal(item)
        }
        if (expired.isNotEmpty()) refresh()
    }

    internal fun moveToTrash(source: File): TrashItem? {
        if (!source.exists()) return null
        val volumeRoot = resolveVolumeRootFor(source)
        val trashDir = ensureTrashDir(volumeRoot) ?: return null
        val metaDir = File(trashDir, META_DIR_NAME).apply { mkdirs() }

        val id = UUID.randomUUID().toString()
        val isDir = source.isDirectory
        val size = computeSizeNoFollow(source)
        val trashedName = "${id}_${source.name}"
        val target = File(trashDir, trashedName)

        val moved = runCatching {
            Files.move(source.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE)
            true
        }.getOrElse {
            runCatching {
                Files.move(source.toPath(), target.toPath())
                true
            }.getOrDefault(false)
        }
        if (!moved) return null

        val dto = TrashMetaDto(
            id = id,
            originalPath = source.absolutePath,
            trashedName = trashedName,
            displayName = source.name,
            isDirectory = isDir,
            sizeBytes = size,
            deletedAtEpochMs = System.currentTimeMillis(),
        )
        // Sans sa fiche, l'élément serait invisible, irrestaurable et jamais purgé : on annule le déplacement.
        val metaWritten = runCatching {
            File(metaDir, "$id.json").writeText(json.encodeToString(TrashMetaDto.serializer(), dto))
        }.isSuccess
        if (!metaWritten) {
            runCatching { Files.move(target.toPath(), source.toPath()) }
            return null
        }
        mediaNotifier.notifyPaths(listOf(FsPath(source.absolutePath)))

        return TrashItem(
            id = id,
            originalPath = FsPath(dto.originalPath),
            trashedPath = FsPath(target.absolutePath),
            displayName = dto.displayName,
            isDirectory = dto.isDirectory,
            sizeBytes = dto.sizeBytes,
            deletedAtEpochMs = dto.deletedAtEpochMs,
            volumeRoot = FsPath(volumeRoot.absolutePath),
        )
    }

    internal fun restoreItem(item: TrashItem): FsPath? {
        val payload = File(item.trashedPath.raw)
        if (!payload.exists()) {
            deleteMetaFile(item)
            return null
        }
        val desired = File(item.originalPath.raw)
        val parent = desired.parentFile ?: File(item.volumeRoot.raw)
        parent.mkdirs()

        val finalName = ConflictNameResolver.resolveUniqueName(desired.name, item.isDirectory) { candidate ->
            File(parent, candidate).exists()
        }
        val dest = File(parent, finalName)

        val restored = runCatching {
            Files.move(payload.toPath(), dest.toPath(), StandardCopyOption.ATOMIC_MOVE)
            true
        }.getOrElse {
            runCatching {
                Files.move(payload.toPath(), dest.toPath())
                true
            }.getOrDefault(false)
        }
        if (!restored) return null

        deleteMetaFile(item)
        val restoredPath = FsPath(dest.absolutePath)
        mediaNotifier.notifyPaths(listOf(restoredPath))
        return restoredPath
    }

    internal fun deleteTrashItemInternal(item: TrashItem): Boolean {
        val payload = File(item.trashedPath.raw)
        val deleted = if (payload.exists()) deleteRecursivelyNoFollow(payload) else true
        deleteMetaFile(item)
        return deleted
    }

    internal fun findItemById(id: String): TrashItem? = _items.value.firstOrNull { it.id == id }

    private fun deleteMetaFile(item: TrashItem) {
        val metaFile = File(File(File(item.volumeRoot.raw, TRASH_DIR_NAME), META_DIR_NAME), "${item.id}.json")
        runCatching { metaFile.delete() }
    }

    private fun ensureTrashDir(volumeRoot: File): File? {
        val dir = File(volumeRoot, TRASH_DIR_NAME)
        if (!dir.exists() && !dir.mkdirs()) return null
        val nomedia = File(dir, ".nomedia")
        if (!nomedia.exists()) runCatching { nomedia.createNewFile() }
        return dir
    }

    private fun discoverVolumeRoots(): List<File> {
        val roots = mutableListOf<File>()
        val primary = Environment.getExternalStorageDirectory()
        if (primary.exists()) roots += primary
        val storageDir = File("/storage")
        storageDir.listFiles()?.forEach { child ->
            if (child.isDirectory && child.name != "emulated" && child.name != "self" && child.canRead()) {
                roots += child
            }
        }
        return roots.distinctBy { it.absolutePath }
    }

    private fun resolveVolumeRootFor(file: File): File {
        val path = file.absolutePath
        val primary = Environment.getExternalStorageDirectory()
        if (path.startsWith(primary.absolutePath)) return primary
        if (path.startsWith("/storage/")) {
            val parts = path.removePrefix("/storage/").split("/")
            if (parts.isNotEmpty()) {
                val vol = File("/storage/${parts[0]}")
                if (vol.isDirectory) return vol
            }
        }
        return primary
    }

    private fun computeSizeNoFollow(file: File): Long {
        val p = file.toPath()
        if (Files.isSymbolicLink(p)) return 0L
        if (!file.isDirectory) return file.length().coerceAtLeast(0L)
        var total = 0L
        val stack = ArrayDeque<File>()
        stack.add(file)
        while (stack.isNotEmpty()) {
            val cur = stack.removeLast()
            val children = cur.listFiles() ?: continue
            for (c in children) {
                if (Files.isSymbolicLink(c.toPath())) continue
                if (c.isDirectory) stack.add(c) else total += c.length().coerceAtLeast(0L)
            }
        }
        return total
    }

    private fun deleteRecursivelyNoFollow(file: File): Boolean {
        val p = file.toPath()
        if (Files.isSymbolicLink(p) || !Files.isDirectory(p, LinkOption.NOFOLLOW_LINKS)) {
            return runCatching { Files.deleteIfExists(p) }.getOrDefault(false)
        }
        val children = file.listFiles().orEmpty()
        for (c in children) {
            deleteRecursivelyNoFollow(c)
        }
        return runCatching { Files.deleteIfExists(p) }.getOrDefault(false)
    }

    companion object {
        const val TRASH_DIR_NAME = ".CaleTrash"
        private const val META_DIR_NAME = ".meta"
    }
}
