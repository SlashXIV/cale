package com.gabrielifrim.cale.core.domain.model

/** État de la passerelle Shizuku (Android/data & Android/obb sans root). */
enum class ShizukuStatus {
    NOT_INSTALLED,
    NOT_RUNNING,
    PERMISSION_DENIED,
    READY,
}

enum class FolderDiffStatus {
    ONLY_LEFT,
    ONLY_RIGHT,
    DIFFERENT,
    IDENTICAL,
}

data class FolderDiffEntry(
    val name: String,
    val isDirectory: Boolean,
    val leftNode: FileNode?,
    val rightNode: FileNode?,
    val status: FolderDiffStatus,
)

data class FolderDiffSummary(
    val entries: List<FolderDiffEntry>,
    val onlyLeftCount: Int,
    val onlyRightCount: Int,
    val differentCount: Int,
    val identicalCount: Int,
)

/** Groupe de fichiers rigoureusement identiques (même taille + même empreinte SHA-256). */
data class DuplicateGroup(
    val sha256: String,
    val sizeBytes: Long,
    val files: List<FileNode>,
) {
    val reclaimableBytes: Long get() = sizeBytes * (files.size - 1).coerceAtLeast(0)
}

enum class DuplicateScanPhase {
    SCANNING_SIZES,
    HASHING_CANDIDATES,
    COMPLETE,
}

data class DuplicateScanProgress(
    val phase: DuplicateScanPhase = DuplicateScanPhase.SCANNING_SIZES,
    val scannedFiles: Int = 0,
    val candidateFiles: Int = 0,
    val verifiedFiles: Int = 0,
    val groups: List<DuplicateGroup> = emptyList(),
) {
    val isComplete: Boolean get() = phase == DuplicateScanPhase.COMPLETE
    val totalReclaimableBytes: Long get() = groups.sumOf { it.reclaimableBytes }
}
