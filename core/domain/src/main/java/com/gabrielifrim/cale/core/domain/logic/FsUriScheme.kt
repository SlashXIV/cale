package com.gabrielifrim.cale.core.domain.logic

import com.gabrielifrim.cale.core.domain.model.FsPath
import java.util.Locale

/**
 * Schémas d'URI unifiés portés par [FsPath] :
 * - stockage local POSIX : `/storage/emulated/0/...`
 * - archive virtuelle : `archive:///chemin/pack.7z!sous/dossier`
 * - racine / document SAF : `saf://<treeUri>|<docId>`
 */
object FsUriScheme {
    const val ARCHIVE_PREFIX = "archive://"
    const val SAF_PREFIX = "saf://"

    private val BROWSABLE_ARCHIVE_EXTENSIONS = setOf(
        // Pas d'APK : un toucher doit proposer l'installation (l'inspecteur couvre son contenu).
        "zip", "cbz", "jar",
        "tar", "tgz", "tbz2", "txz",
        "gz", "bz2", "xz",
        "7z", "rar",
    )

    private val TEXT_PREVIEW_EXTENSIONS = setOf(
        "txt", "md", "markdown", "json", "xml", "yml", "yaml", "toml",
        "ini", "cfg", "conf", "properties", "log", "csv", "tsv",
        "kt", "kts", "java", "rs", "py", "js", "ts", "tsx", "jsx",
        "c", "h", "cpp", "hpp", "cs", "go", "sh", "bash", "zsh", "ps1",
        "html", "htm", "css", "scss", "sql", "gradle", "gitignore",
    )

    data class ArchiveLocation(
        val archiveLocalPath: String,
        val internalPath: String,
    )

    data class SafLocation(
        val treeUri: String,
        val documentId: String,
    )

    fun isArchivePath(path: FsPath): Boolean = path.raw.startsWith(ARCHIVE_PREFIX)
    fun isSafPath(path: FsPath): Boolean = path.raw.startsWith(SAF_PREFIX)
    fun isLocalPath(path: FsPath): Boolean = !isArchivePath(path) && !isSafPath(path)

    /**
     * Chemins que la corbeille ne peut pas recevoir (support SAF/USB, `Android/data` et `obb`
     * via Shizuku) : « Mettre en corbeille » y supprime définitivement, donc on confirme d'abord.
     */
    fun isTrashBypassPath(path: FsPath): Boolean {
        if (isSafPath(path)) return true
        val norm = path.raw.trimEnd('/')
        return listOf("/storage/emulated/0/Android/data", "/storage/emulated/0/Android/obb")
            .any { norm == it || norm.startsWith("$it/") }
    }

    fun isBrowsableArchiveName(fileName: String): Boolean {
        val lower = fileName.lowercase(Locale.ROOT)
        if (lower.endsWith(".tar.gz") || lower.endsWith(".tar.bz2") || lower.endsWith(".tar.xz")) return true
        val ext = lower.substringAfterLast('.', "")
        return ext in BROWSABLE_ARCHIVE_EXTENSIONS
    }

    fun isTextPreviewableName(fileName: String): Boolean {
        val lower = fileName.lowercase(Locale.ROOT)
        if (lower == "readme" || lower == "license" || lower == "makefile" || lower == "dockerfile") return true
        val ext = lower.substringAfterLast('.', "")
        return ext in TEXT_PREVIEW_EXTENSIONS
    }

    fun buildArchivePath(archiveLocalPath: String, internalPath: String = ""): FsPath {
        val cleanInternal = internalPath.replace('\\', '/').trim('/')
        return FsPath("$ARCHIVE_PREFIX$archiveLocalPath!$cleanInternal")
    }

    fun parseArchivePath(path: FsPath): ArchiveLocation? {
        if (!isArchivePath(path)) return null
        val rest = path.raw.removePrefix(ARCHIVE_PREFIX)
        // Le séparateur est le premier « ! » qui suit un nom d'archive : un dossier « Wow! » reste intact.
        var bang = rest.indexOf('!')
        while (bang > 0 && !isBrowsableArchiveName(rest.substring(0, bang))) {
            bang = rest.indexOf('!', bang + 1)
        }
        if (bang <= 0) return ArchiveLocation(rest.removeSuffix("!"), "")
        val local = rest.substring(0, bang)
        val internal = rest.substring(bang + 1).replace('\\', '/').trim('/')
        return ArchiveLocation(local, internal)
    }

    fun archiveParent(path: FsPath): FsPath? {
        val loc = parseArchivePath(path) ?: return null
        if (loc.internalPath.isEmpty()) {
            return FsPath(loc.archiveLocalPath).parent
        }
        val parentInternal = loc.internalPath.substringBeforeLast('/', "")
        return buildArchivePath(loc.archiveLocalPath, parentInternal)
    }

    fun buildSafPath(treeUri: String, documentId: String = ""): FsPath =
        FsPath("$SAF_PREFIX$treeUri|$documentId")

    fun parseSafPath(path: FsPath): SafLocation? {
        if (!isSafPath(path)) return null
        val rest = path.raw.removePrefix(SAF_PREFIX)
        val sep = rest.indexOf('|')
        if (sep < 0) return SafLocation(rest, "")
        return SafLocation(rest.substring(0, sep), rest.substring(sep + 1))
    }

    /** Formate un chemin pour affichage lisible dans les propriétés (sans préfixe technique brut). */
    fun displayPath(path: FsPath): String {
        parseArchivePath(path)?.let { loc ->
            return if (loc.internalPath.isEmpty()) loc.archiveLocalPath else "${loc.archiveLocalPath} › ${loc.internalPath}"
        }
        parseSafPath(path)?.let { loc ->
            return loc.documentId.substringAfter(':', loc.documentId).ifBlank { loc.treeUri }
        }
        return path.raw
    }

    /**
     * Vérifie si un chemin local est une racine de volume montée qu'on ne doit pas remonter
     * vers `/storage` ou `/storage/emulated` (évite l'erreur « accès refusé » sur carte SD/USB).
     */
    fun isStorageVolumeRoot(path: FsPath): Boolean {
        val normalized = path.raw.trimEnd('/')
        if (normalized == "/storage/emulated/0" || normalized == "/storage/emulated" || normalized == "/storage" || normalized == "/") {
            return true
        }
        // /storage/XXXX-XXXX (carte SD ou clé USB)
        if (normalized.startsWith("/storage/")) {
            val tail = normalized.removePrefix("/storage/")
            if (!tail.contains('/') && tail != "emulated") return true
        }
        return false
    }
}
