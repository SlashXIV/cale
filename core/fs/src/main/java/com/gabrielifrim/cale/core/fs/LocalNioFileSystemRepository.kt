package com.gabrielifrim.cale.core.fs

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.os.storage.StorageManager
import android.provider.MediaStore
import androidx.core.content.ContextCompat
import com.gabrielifrim.cale.core.domain.logic.FileKindClassifier
import com.gabrielifrim.cale.core.domain.logic.FsUriScheme
import com.gabrielifrim.cale.core.domain.model.DirectoryError
import com.gabrielifrim.cale.core.domain.model.DirectoryListingResult
import com.gabrielifrim.cale.core.domain.model.FavoriteFolder
import com.gabrielifrim.cale.core.domain.model.FileKind
import com.gabrielifrim.cale.core.domain.model.FileNode
import com.gabrielifrim.cale.core.domain.model.FsPath
import com.gabrielifrim.cale.core.domain.model.ShizukuStatus
import com.gabrielifrim.cale.core.domain.model.StorageCategory
import com.gabrielifrim.cale.core.domain.model.StorageCategoryUsage
import com.gabrielifrim.cale.core.domain.model.StorageVolumeInfo
import com.gabrielifrim.cale.core.domain.repository.FileSystemRepository
import com.gabrielifrim.cale.core.domain.repository.ShizukuFileSystemGateway
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.nio.file.AccessDeniedException
import java.nio.file.DirectoryIteratorException
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.NoSuchFileException
import java.nio.file.Paths
import java.nio.file.attribute.BasicFileAttributes
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Backend stockage local basé sur Java NIO2 (Files.newDirectoryStream + NOFOLLOW_LINKS).
 * Jamais de parsing shell ls ; les liens symboliques ne sont pas suivis au parcours.
 */
@Singleton
class LocalNioFileSystemRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val archiveEngine: ArchiveEngine,
    private val safDelegate: SafFileSystemDelegate,
    private val shizukuGateway: ShizukuFileSystemGateway,
) : FileSystemRepository {

    override fun hasAllFilesAccess(): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.READ_EXTERNAL_STORAGE,
            ) == PackageManager.PERMISSION_GRANTED
        }

    override suspend fun getVolumes(): List<StorageVolumeInfo> = withContext(Dispatchers.IO) {
        val storageManager = context.getSystemService(StorageManager::class.java)
        val result = mutableListOf<StorageVolumeInfo>()
        val breakdown = if (hasAllFilesAccess()) queryPrimaryBreakdown() else emptyList()

        val volumes = storageManager?.storageVolumes.orEmpty()
        for (vol in volumes) {
            if (vol.state != Environment.MEDIA_MOUNTED) continue
            val dir = resolveVolumeDirectory(vol) ?: continue
            val stats = runCatching { StatFs(dir.absolutePath) }.getOrNull() ?: continue
            val total = stats.totalBytes
            val free = stats.availableBytes
            val isPrimary = vol.isPrimary
            val label = vol.getDescription(context)?.takeIf { it.isNotBlank() }
                ?: if (isPrimary) dir.name else vol.uuid.orEmpty()

            result += StorageVolumeInfo(
                id = vol.uuid ?: if (isPrimary) "primary" else dir.absolutePath,
                label = label,
                rootPath = FsPath(dir.absolutePath),
                isPrimary = isPrimary,
                isRemovable = vol.isRemovable,
                totalBytes = total,
                freeBytes = free,
                breakdown = if (isPrimary) breakdown else emptyList(),
            )
        }

        if (result.isEmpty()) {
            val fallback = Environment.getExternalStorageDirectory()
            val stats = runCatching { StatFs(fallback.absolutePath) }.getOrNull()
            if (stats != null) {
                result += StorageVolumeInfo(
                    id = "primary",
                    label = fallback.name,
                    rootPath = FsPath(fallback.absolutePath),
                    isPrimary = true,
                    isRemovable = false,
                    totalBytes = stats.totalBytes,
                    freeBytes = stats.availableBytes,
                    breakdown = breakdown,
                )
            }
        }
        result.sortedByDescending { it.isPrimary }
    }

    override suspend fun listDirectory(
        path: FsPath,
        includeHidden: Boolean,
    ): DirectoryListingResult = withContext(Dispatchers.IO) {
        if (FsUriScheme.isArchivePath(path)) {
            return@withContext archiveEngine.listDirectory(path, includeHidden)
        }
        if (FsUriScheme.isSafPath(path)) {
            return@withContext safDelegate.listDirectory(path, includeHidden)
        }
        if (shizukuGateway.isRestrictedAndroidPath(path)) {
            shizukuGateway.refreshStatus()
            if (shizukuGateway.status.value == ShizukuStatus.READY) {
                return@withContext shizukuGateway.listDirectory(path, includeHidden)
            }
        }
        if (!hasAllFilesAccess()) {
            return@withContext DirectoryListingResult.Failure(path, DirectoryError.PermissionMissing)
        }
        val nioPath = runCatching { Paths.get(path.raw) }.getOrElse {
            return@withContext DirectoryListingResult.Failure(path, DirectoryError.NotFound)
        }
        if (!Files.exists(nioPath, LinkOption.NOFOLLOW_LINKS)) {
            val isRemovablePath = path.raw.startsWith("/storage/") && !path.raw.startsWith("/storage/emulated/")
            return@withContext DirectoryListingResult.Failure(
                path,
                if (isRemovablePath) DirectoryError.VolumeUnavailable else DirectoryError.NotFound,
            )
        }

        try {
            val nodes = mutableListOf<FileNode>()
            Files.newDirectoryStream(nioPath).use { stream ->
                for (entry in stream) {
                    val name = entry.fileName?.toString() ?: continue
                    val isHidden = name.startsWith(".")
                    if (!includeHidden && isHidden) continue

                    val attrs = runCatching {
                        Files.readAttributes(entry, BasicFileAttributes::class.java, LinkOption.NOFOLLOW_LINKS)
                    }.getOrNull() ?: continue

                    val isSymlink = attrs.isSymbolicLink
                    val isDir = attrs.isDirectory || (isSymlink && Files.isDirectory(entry))
                    val ext = if (isDir) "" else FileKindClassifier.extractExtension(name)
                    val kind = FileKindClassifier.classify(name, isDir)
                    val normParent = path.raw.trimEnd('/')
                    val ownerPkg = if (isDir && name.contains('.') &&
                        (normParent == "/storage/emulated/0/Android/data" || normParent == "/storage/emulated/0/Android/obb")
                    ) {
                        name
                    } else {
                        null
                    }

                    nodes += FileNode(
                        path = FsPath(entry.toString()),
                        name = name,
                        kind = kind,
                        isDirectory = isDir,
                        isSymlink = isSymlink,
                        isHidden = isHidden,
                        sizeBytes = if (isDir) 0L else attrs.size(),
                        lastModifiedEpochMs = attrs.lastModifiedTime().toMillis(),
                        childCount = null,
                        extension = ext,
                        ownerPackageName = ownerPkg,
                    )
                }
            }
            DirectoryListingResult.Success(path, nodes)
        } catch (_: AccessDeniedException) {
            DirectoryListingResult.Failure(path, DirectoryError.AccessDenied)
        } catch (_: SecurityException) {
            DirectoryListingResult.Failure(path, DirectoryError.AccessDenied)
        } catch (_: NoSuchFileException) {
            DirectoryListingResult.Failure(path, DirectoryError.NotFound)
        } catch (e: Exception) {
            DirectoryListingResult.Failure(path, DirectoryError.IoFailure(e.message ?: e.javaClass.simpleName))
        }
    }

    override suspend fun getDefaultFavorites(): List<FavoriteFolder> = withContext(Dispatchers.IO) {
        val root = Environment.getExternalStorageDirectory()
        val candidates = listOf(
            File(root, Environment.DIRECTORY_DOWNLOADS) to "Download",
            File(File(root, Environment.DIRECTORY_DCIM), "Camera") to "DCIM / Camera",
            File(root, Environment.DIRECTORY_DOCUMENTS) to "Documents",
            File(root, Environment.DIRECTORY_PICTURES) to "Pictures",
        )
        candidates
            .filter { (dir, _) -> dir.exists() && dir.isDirectory }
            .map { (dir, label) ->
                FavoriteFolder(
                    path = FsPath(dir.absolutePath),
                    label = label,
                    isPinnedDefault = true,
                )
            }
    }

    override suspend fun getChildCount(path: FsPath, includeHidden: Boolean): Int? = withContext(Dispatchers.IO) {
        if (!hasAllFilesAccess()) return@withContext null
        runCatching {
            val nioPath = Paths.get(path.raw)
            var count = 0
            Files.newDirectoryStream(nioPath).use { stream ->
                for (entry in stream) {
                    val name = entry.fileName?.toString() ?: continue
                    if (!includeHidden && name.startsWith(".")) continue
                    count++
                }
            }
            count
        }.getOrNull()
    }

    override fun searchRecursive(
        root: FsPath,
        query: String,
        includeHidden: Boolean,
    ): Flow<FileNode> = flow {
        val needle = query.trim()
        if (needle.isEmpty() || !hasAllFilesAccess()) return@flow
        val rootPath = runCatching { Paths.get(root.raw) }.getOrNull() ?: return@flow
        val queue = ArrayDeque<java.nio.file.Path>()
        queue.add(rootPath)
        var emitted = 0

        while (queue.isNotEmpty() && emitted < MAX_SEARCH_RESULTS) {
            currentCoroutineContext().ensureActive()
            val dir = queue.removeFirst()
            // Seules les erreurs d'accès d'un dossier sont ignorées ; l'annulation et l'aval remontent.
            try {
                Files.newDirectoryStream(dir).use { stream ->
                    for (entry in stream) {
                        currentCoroutineContext().ensureActive()
                        val name = entry.fileName?.toString() ?: continue
                        if (name == VolumeTrashRepository.TRASH_DIR_NAME) continue
                        val isHidden = name.startsWith(".")
                        if (!includeHidden && isHidden) continue

                        val attrs = runCatching {
                            Files.readAttributes(entry, BasicFileAttributes::class.java, LinkOption.NOFOLLOW_LINKS)
                        }.getOrNull() ?: continue

                        val isSymlink = attrs.isSymbolicLink
                        val isDir = attrs.isDirectory
                        // Jamais suivre les symlinks en recherche récursive (évite toute boucle infinie).
                        if (isDir && !isSymlink) {
                            queue.add(entry)
                        }
                        if (name.contains(needle, ignoreCase = true)) {
                            val ext = if (isDir) "" else FileKindClassifier.extractExtension(name)
                            emit(
                                FileNode(
                                    path = FsPath(entry.toString()),
                                    name = name,
                                    kind = FileKindClassifier.classify(name, isDir),
                                    isDirectory = isDir,
                                    isSymlink = isSymlink,
                                    isHidden = isHidden,
                                    sizeBytes = if (isDir) 0L else attrs.size(),
                                    lastModifiedEpochMs = attrs.lastModifiedTime().toMillis(),
                                    extension = ext,
                                ),
                            )
                            emitted++
                            if (emitted >= MAX_SEARCH_RESULTS) break
                        }
                    }
                }
            } catch (_: IOException) {
            } catch (_: SecurityException) {
            } catch (_: DirectoryIteratorException) {
            }
        }
    }.flowOn(Dispatchers.IO)

    private companion object {
        const val MAX_SEARCH_RESULTS = 500
    }

    private fun resolveVolumeDirectory(volume: android.os.storage.StorageVolume): File? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            volume.directory?.let { return it }
        }
        return if (volume.isPrimary) Environment.getExternalStorageDirectory() else null
    }

    /**
     * Interroge l'index SQLite MediaStore en une seule requête rapide pour alimenter
     * la jauge segmentée de l'écran d'accueil sans parcourir tout le disque.
     */
    private fun queryPrimaryBreakdown(): List<StorageCategoryUsage> {
        val uri = MediaStore.Files.getContentUri("external")
        val projection = arrayOf(
            MediaStore.Files.FileColumns.DISPLAY_NAME,
            MediaStore.Files.FileColumns.SIZE,
        )
        var media = 0L
        var archives = 0L
        var apps = 0L
        var docs = 0L
        var other = 0L

        runCatching {
            context.contentResolver.query(uri, projection, null, null, null)?.use { cursor ->
                val nameCol = cursor.getColumnIndex(MediaStore.Files.FileColumns.DISPLAY_NAME)
                val sizeCol = cursor.getColumnIndex(MediaStore.Files.FileColumns.SIZE)
                if (nameCol < 0 || sizeCol < 0) return@use
                while (cursor.moveToNext()) {
                    val size = cursor.getLong(sizeCol)
                    if (size <= 0L) continue
                    val name = cursor.getString(nameCol) ?: ""
                    when (FileKindClassifier.classify(name, isDirectory = false)) {
                        FileKind.IMAGE, FileKind.VIDEO, FileKind.AUDIO -> media += size
                        FileKind.ARCHIVE -> archives += size
                        FileKind.APK -> apps += size
                        FileKind.DOCUMENT -> docs += size
                        else -> other += size
                    }
                }
            }
        }

        return listOf(
            StorageCategoryUsage(StorageCategory.MEDIA, media),
            StorageCategoryUsage(StorageCategory.ARCHIVES, archives),
            StorageCategoryUsage(StorageCategory.APPS, apps),
            StorageCategoryUsage(StorageCategory.DOCUMENTS, docs),
            StorageCategoryUsage(StorageCategory.OTHER, other),
        ).filter { it.bytes > 0L }
    }
}
