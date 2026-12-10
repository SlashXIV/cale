package com.gabrielifrim.cale.core.fs

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.net.toUri
import android.os.Build
import android.provider.Settings
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import com.gabrielifrim.cale.core.domain.logic.FileKindClassifier
import com.gabrielifrim.cale.core.domain.logic.FsUriScheme
import com.gabrielifrim.cale.core.domain.model.FsPath
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Résout un type MIME fiable et lance les Intents système (Ouvrir, Ouvrir avec, Partager)
 * exclusivement via FileProvider (jamais d'URI file://).
 */
@Singleton
class AndroidFileLauncher @Inject constructor(
    @ApplicationContext private val context: Context,
    private val safDelegate: SafFileSystemDelegate,
) {

    private val extraMimeTypes = mapOf(
        "dng" to "image/x-adobe-dng",
        "arw" to "image/x-sony-arw",
        "avif" to "image/avif",
        "heic" to "image/heic",
        "webp" to "image/webp",
        "mkv" to "video/x-matroska",
        "flac" to "audio/flac",
        "opus" to "audio/opus",
        "7z" to "application/x-7z-compressed",
        "zst" to "application/zstd",
        "rar" to "application/vnd.rar",
        "tar" to "application/x-tar",
        "apk" to "application/vnd.android.package-archive",
        "md" to "text/markdown",
        "markdown" to "text/markdown",
        "json" to "application/json",
        "toml" to "text/plain",
        "yaml" to "text/plain",
        "yml" to "text/plain",
        "log" to "text/plain",
    )

    fun resolveMimeType(fileName: String): String {
        val ext = FileKindClassifier.extractExtension(fileName).lowercase(Locale.ROOT)
        if (ext.isEmpty()) return "*/*"
        return extraMimeTypes[ext]
            ?: MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)
            ?: "*/*"
    }

    fun openFile(path: FsPath, forceChooser: Boolean, chooserTitle: String): Boolean {
        val uri = toContentUri(path) ?: return false
        val name = if (FsUriScheme.isSafPath(path)) safDelegate.queryDisplayName(path) ?: path.fileName else path.fileName
        val mime = resolveMimeType(name)
        val viewIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mime)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val target = if (forceChooser) {
            Intent.createChooser(viewIntent, chooserTitle).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        } else {
            viewIntent
        }
        return runCatching {
            context.startActivity(target)
            true
        }.getOrDefault(false)
    }

    fun shareFile(path: FsPath, chooserTitle: String): Boolean {
        val uri = toContentUri(path) ?: return false
        val name = if (FsUriScheme.isSafPath(path)) safDelegate.queryDisplayName(path) ?: path.fileName else path.fileName
        val mime = resolveMimeType(name)
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = mime
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(sendIntent, chooserTitle).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            context.startActivity(chooser)
            true
        }.getOrDefault(false)
    }

    fun buildAllFilesAccessIntent(): Intent =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Intent(
                Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                "package:${context.packageName}".toUri(),
            )
        } else {
            Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                "package:${context.packageName}".toUri(),
            )
        }

    private fun toContentUri(path: FsPath): Uri? {
        if (FsUriScheme.isSafPath(path)) {
            return safDelegate.toDocumentUri(path)
        }
        return runCatching {
            val authority = "${context.packageName}.fileprovider"
            FileProvider.getUriForFile(context, authority, File(path.raw))
        }.getOrNull()
    }
}
