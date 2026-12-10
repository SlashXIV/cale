package com.gabrielifrim.cale.core.domain.model

enum class FileOpType {
    COPY,
    MOVE,
    TRASH,
    RESTORE,
    DELETE_PERMANENT,
    ZIP,
    UNZIP,
}

enum class ConflictAction {
    REPLACE,
    RENAME_AUTO,
    SKIP,
    MERGE,
}

data class ConflictDecision(
    val action: ConflictAction,
    val applyToAll: Boolean = false,
)

data class ConflictPrompt(
    val fileName: String,
    val sourceSizeBytes: Long,
    val sourceModifiedMs: Long,
    val destSizeBytes: Long,
    val destModifiedMs: Long,
    val isDirectoryConflict: Boolean,
)

/** Cause d'un échec, traduite par l'interface (aucun texte affiché ne naît dans :core:fs). */
enum class OperationError {
    TARGET_MISSING,
    INTO_ITSELF,
    NOT_ENOUGH_SPACE,
    ARCHIVE_MISSING,
    UNSAFE_ARCHIVE_ENTRY,
    UNSUPPORTED_ARCHIVE,
    INVALID_NAME,
    TRASH_FAILED,
    FOLDER_TRANSFER_UNSUPPORTED,
    IO,
}

enum class OperationStatus {
    RUNNING,
    WAITING_CONFLICT,
    COMPLETED,
    CANCELLED,
    FAILED,
}

data class OperationProgress(
    val id: String,
    val type: FileOpType,
    val status: OperationStatus,
    val currentFileName: String = "",
    val processedFiles: Int = 0,
    val totalFiles: Int = 0,
    val processedBytes: Long = 0L,
    val totalBytes: Long = 0L,
    val speedBytesPerSec: Long = 0L,
    val conflict: ConflictPrompt? = null,
    val error: OperationError? = null,
    /** Sujet de l'erreur (nom de fichier, entrée d'archive) ou message brut pour [OperationError.IO]. */
    val errorDetail: String? = null,
    val affectedTrashIds: List<String> = emptyList(),
) {
    val fraction: Float
        get() = when {
            totalBytes > 0L -> (processedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
            totalFiles > 0 -> (processedFiles.toFloat() / totalFiles.toFloat()).coerceIn(0f, 1f)
            status == OperationStatus.COMPLETED -> 1f
            else -> 0f
        }
}

enum class ClipboardMode {
    COPY,
    MOVE,
}

data class ClipboardState(
    val mode: ClipboardMode,
    val items: List<FsPath>,
) {
    val isEmpty: Boolean get() = items.isEmpty()
}

data class TrashItem(
    val id: String,
    val originalPath: FsPath,
    val trashedPath: FsPath,
    val displayName: String,
    val isDirectory: Boolean,
    val sizeBytes: Long,
    val deletedAtEpochMs: Long,
    val volumeRoot: FsPath,
)

data class TrashSummary(
    val itemCount: Int = 0,
    val totalBytes: Long = 0L,
)

sealed interface QuickOpResult {
    data object Success : QuickOpResult
    data class Failure(val reason: QuickOpError) : QuickOpResult
}

enum class QuickOpError {
    INVALID_NAME,
    ALREADY_EXISTS,
    ACCESS_DENIED,
    NOT_FOUND,
    IO_ERROR,
}
