package com.gabrielifrim.cale.core.domain.logic

import com.gabrielifrim.cale.core.domain.model.FileKind
import java.util.Locale

/**
 * Classifie un fichier à partir de son nom et de son extension.
 * Enrichi au-delà de MimeTypeMap Android (RAW Leica DNG/ARW, ZST, 7z, APKS/XAPK, Markdown, TOML).
 */
object FileKindClassifier {

    private val imageExts = setOf(
        "jpg", "jpeg", "png", "webp", "gif", "bmp", "heic", "heif", "avif", "svg",
        "dng", "raw", "arw", "cr2", "cr3", "nef", "orf", "raf", "tif", "tiff",
    )
    private val videoExts = setOf(
        "mp4", "mkv", "webm", "mov", "avi", "m4v", "3gp", "ts", "mts", "flv", "wmv",
    )
    private val audioExts = setOf(
        "mp3", "flac", "wav", "ogg", "opus", "m4a", "aac", "aiff", "wma", "alac", "mid",
    )
    private val archiveExts = setOf(
        "zip", "7z", "rar", "tar", "gz", "tgz", "bz2", "xz", "zst", "lz4", "br",
        "iso", "cab", "wim", "dmg", "deb", "rpm", "jar",
    )
    private val documentExts = setOf(
        "pdf", "txt", "md", "markdown", "json", "xml", "yaml", "yml", "toml", "ini", "cfg", "conf",
        "log", "csv", "tsv", "html", "htm", "css", "js", "kt", "kts", "java", "rs", "py", "sh",
        "c", "cpp", "h", "doc", "docx", "odt", "rtf", "xls", "xlsx", "ods", "ppt", "pptx", "epub",
    )
    private val apkExts = setOf("apk", "apks", "apkm", "xapk", "aab")

    fun extractExtension(fileName: String): String {
        val clean = fileName.trimEnd('.')
        val dot = clean.lastIndexOf('.')
        if (dot <= 0 || dot == clean.lastIndex) return ""
        return clean.substring(dot + 1).lowercase(Locale.ROOT)
    }

    fun classify(fileName: String, isDirectory: Boolean): FileKind {
        if (isDirectory) return FileKind.FOLDER
        val ext = extractExtension(fileName)
        return when (ext) {
            in imageExts -> FileKind.IMAGE
            in videoExts -> FileKind.VIDEO
            in audioExts -> FileKind.AUDIO
            in archiveExts -> FileKind.ARCHIVE
            in documentExts -> FileKind.DOCUMENT
            in apkExts -> FileKind.APK
            else -> FileKind.OTHER
        }
    }
}
