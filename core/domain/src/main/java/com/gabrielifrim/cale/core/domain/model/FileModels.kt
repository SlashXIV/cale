package com.gabrielifrim.cale.core.domain.model

/**
 * Identifiant de chemin abstrait (stockage local en J1, extensible SAF / Shizuku / archive).
 * L'UI ne manipule jamais java.io.File directement.
 */
@JvmInline
value class FsPath(val raw: String) {
    val fileName: String
        get() = raw.trimEnd('/').substringAfterLast('/').ifEmpty { "/" }

    val parent: FsPath?
        get() {
            val trimmed = raw.trimEnd('/')
            if (trimmed.isEmpty() || trimmed == "/") return null
            val idx = trimmed.lastIndexOf('/')
            return if (idx <= 0) FsPath("/") else FsPath(trimmed.substring(0, idx))
        }

    fun resolve(child: String): FsPath {
        val base = raw.trimEnd('/')
        val cleanChild = child.trimStart('/')
        return FsPath("$base/$cleanChild")
    }
}

/** Famille fonctionnelle d'un fichier, utilisée pour les icônes et les couleurs sémantiques. */
enum class FileKind {
    FOLDER,
    IMAGE,
    VIDEO,
    AUDIO,
    ARCHIVE,
    DOCUMENT,
    APK,
    OTHER,
}

data class FileNode(
    val path: FsPath,
    val name: String,
    val kind: FileKind,
    val isDirectory: Boolean,
    val isSymlink: Boolean,
    val isHidden: Boolean,
    val sizeBytes: Long,
    val lastModifiedEpochMs: Long,
    val childCount: Int? = null,
    val extension: String = "",
    val ownerPackageName: String? = null,
) {
    val stableId: String get() = path.raw
}

enum class StorageCategory {
    MEDIA,
    ARCHIVES,
    APPS,
    DOCUMENTS,
    OTHER,
}

data class StorageCategoryUsage(
    val category: StorageCategory,
    val bytes: Long,
)

data class StorageVolumeInfo(
    val id: String,
    val label: String,
    val rootPath: FsPath,
    val isPrimary: Boolean,
    val isRemovable: Boolean,
    val totalBytes: Long,
    val freeBytes: Long,
    val breakdown: List<StorageCategoryUsage> = emptyList(),
) {
    val usedBytes: Long get() = (totalBytes - freeBytes).coerceAtLeast(0L)
    val freeRatio: Float get() = if (totalBytes > 0L) (freeBytes.toFloat() / totalBytes).coerceIn(0f, 1f) else 0f
}

enum class SortField {
    NAME,
    DATE,
    SIZE,
    TYPE,
}

enum class SortDirection {
    ASC,
    DESC,
}

data class SortSpec(
    val field: SortField = SortField.NAME,
    val direction: SortDirection = SortDirection.ASC,
    val foldersFirst: Boolean = true,
)

enum class ViewMode {
    LIST,
    GRID,
}

data class FolderDisplayPrefs(
    val sort: SortSpec = SortSpec(),
    val viewMode: ViewMode = ViewMode.LIST,
)

data class FavoriteFolder(
    val path: FsPath,
    val label: String,
    val isPinnedDefault: Boolean = false,
)

enum class ThemePreference {
    SYSTEM,
    DARK,
    LIGHT,
}

enum class MotionPreference {
    EXPRESSIVE,
    SOBRE,
}

data class AppSettings(
    val theme: ThemePreference = ThemePreference.DARK,
    val motion: MotionPreference = MotionPreference.EXPRESSIVE,
    val hapticsEnabled: Boolean = true,
    val showHiddenFiles: Boolean = false,
    val lockHiddenWithBiometrics: Boolean = false,
)

sealed interface DirectoryError {
    data object PermissionMissing : DirectoryError
    data object AccessDenied : DirectoryError
    data object NotFound : DirectoryError
    data object VolumeUnavailable : DirectoryError
    data class IoFailure(val detail: String) : DirectoryError
}

sealed interface DirectoryListingResult {
    data class Success(val path: FsPath, val nodes: List<FileNode>) : DirectoryListingResult
    data class Failure(val path: FsPath, val error: DirectoryError) : DirectoryListingResult
}
