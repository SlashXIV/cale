package com.gabrielifrim.cale.core.domain.model

/** Onglet de l'explorateur persisté entre les sessions. */
data class BrowserTab(
    val id: String,
    val path: FsPath,
)

/** Racine SAF persistée (clé USB OTG, carte SD ou fournisseur document externe). */
data class SafTreeRoot(
    val treeUri: String,
    val label: String,
)

enum class BatchCaseMode {
    UNCHANGED,
    LOWER,
    UPPER,
    TITLE,
}

data class BatchRenameSpec(
    val search: String = "",
    val replace: String = "",
    val useRegex: Boolean = false,
    val prefix: String = "",
    val suffix: String = "",
    val addNumbering: Boolean = false,
    val startNumber: Int = 1,
    val numberStep: Int = 1,
    val numberPadding: Int = 2,
    val caseMode: BatchCaseMode = BatchCaseMode.UNCHANGED,
    val preserveExtension: Boolean = true,
)

data class BatchRenamePreviewItem(
    val sourcePath: FsPath,
    val originalName: String,
    val newName: String,
    val isDirectory: Boolean,
    val hasCollision: Boolean = false,
    val isInvalid: Boolean = false,
) {
    val isChanged: Boolean get() = originalName != newName
}

data class BatchRenamePlan(
    val items: List<BatchRenamePreviewItem>,
    val regexInvalid: Boolean = false,
) {
    val hasErrors: Boolean get() = regexInvalid || items.any { it.hasCollision || it.isInvalid }
    val changedCount: Int get() = items.count { it.isChanged }
}

/** Nœud d'arbre de taille disque (« Pesée de cale »). */
data class StorageTreeNode(
    val path: FsPath,
    val name: String,
    val totalBytes: Long,
    val fileCount: Int,
    val isDirectory: Boolean,
    val children: List<StorageTreeNode> = emptyList(),
)

data class DiskAnalysisProgress(
    val scannedFiles: Int = 0,
    val scannedBytes: Long = 0L,
    val currentFolder: String = "",
    val isComplete: Boolean = false,
    val root: StorageTreeNode? = null,
)

/** Empreintes cryptographiques et CRC32 d'un fichier. */
data class FileChecksums(
    val md5: String,
    val sha1: String,
    val sha256: String,
    val sha512: String,
    val crc32: String,
)

/** Métadonnées extraites d'un paquet Android (.apk) sans installation. */
data class ApkInspectInfo(
    val packageName: String,
    val appLabel: String,
    val versionName: String,
    val versionCode: Long,
    val minSdk: Int,
    val targetSdk: Int,
    val permissions: List<String>,
    val signingSha256: String?,
)

/** Contenu borné pour la visionneuse texte / code / Markdown / JSON intégrée. */
data class TextPreviewContent(
    val fileName: String,
    val text: String,
    val totalBytes: Long,
    val isTruncated: Boolean,
    val isBinary: Boolean,
    val isJson: Boolean,
    val isMarkdown: Boolean,
)
