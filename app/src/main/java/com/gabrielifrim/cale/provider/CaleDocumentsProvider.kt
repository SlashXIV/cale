package com.gabrielifrim.cale.provider

import android.database.Cursor
import android.database.MatrixCursor
import android.os.CancellationSignal
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.os.StatFs
import android.provider.DocumentsContract.Document
import android.provider.DocumentsContract.Root
import android.provider.DocumentsProvider
import android.webkit.MimeTypeMap
import com.gabrielifrim.cale.R
import java.io.File
import java.io.FileNotFoundException

/**
 * DocumentsProvider sortant exposant le stockage local de Cale aux autres applications Android
 * via le sélecteur SAF système (sans permission réseau ni dépendance externe).
 */
class CaleDocumentsProvider : DocumentsProvider() {

    private val rootDir: File
        get() = Environment.getExternalStorageDirectory()

    override fun onCreate(): Boolean = true

    override fun queryRoots(projection: Array<out String>?): Cursor {
        val result = MatrixCursor(projection ?: DEFAULT_ROOT_PROJECTION)
        val root = rootDir
        val ctx = context ?: return result
        result.newRow().apply {
            add(Root.COLUMN_ROOT_ID, ROOT_ID)
            add(Root.COLUMN_DOCUMENT_ID, documentIdFor(root))
            add(Root.COLUMN_TITLE, ctx.getString(R.string.app_name))
            add(Root.COLUMN_SUMMARY, ctx.getString(R.string.provider_root_summary))
            add(Root.COLUMN_ICON, R.mipmap.ic_launcher)
            add(
                Root.COLUMN_FLAGS,
                Root.FLAG_SUPPORTS_CREATE or Root.FLAG_SUPPORTS_IS_CHILD or Root.FLAG_LOCAL_ONLY,
            )
            val stats = runCatching { StatFs(root.absolutePath) }.getOrNull()
            add(Root.COLUMN_AVAILABLE_BYTES, stats?.availableBytes ?: 0L)
            add(Root.COLUMN_CAPACITY_BYTES, stats?.totalBytes ?: 0L)
            add(Root.COLUMN_MIME_TYPES, "*/*")
        }
        return result
    }

    override fun queryDocument(documentId: String, projection: Array<out String>?): Cursor {
        val result = MatrixCursor(projection ?: DEFAULT_DOCUMENT_PROJECTION)
        includeFile(result, fileFor(documentId))
        return result
    }

    override fun queryChildDocuments(
        parentDocumentId: String,
        projection: Array<out String>?,
        sortOrder: String?,
    ): Cursor {
        val result = MatrixCursor(projection ?: DEFAULT_DOCUMENT_PROJECTION)
        val parent = fileFor(parentDocumentId)
        val children = parent.listFiles().orEmpty()
            .filterNot { it.name == ".CaleTrash" }
            .sortedWith(compareByDescending<File> { it.isDirectory }.thenBy { it.name.lowercase() })
        for (child in children) {
            includeFile(result, child)
        }
        return result
    }

    override fun openDocument(
        documentId: String,
        mode: String,
        signal: CancellationSignal?,
    ): ParcelFileDescriptor {
        val file = fileFor(documentId)
        val accessMode = ParcelFileDescriptor.parseMode(mode)
        return ParcelFileDescriptor.open(file, accessMode)
    }

    override fun createDocument(parentDocumentId: String, mimeType: String, displayName: String): String {
        val parent = fileFor(parentDocumentId)
        if (!parent.isDirectory) throw FileNotFoundException(parentDocumentId)
        val cleanName = displayName.replace('/', '_').replace('\\', '_').trim()
        val target = File(parent, cleanName)
        val created = if (mimeType == Document.MIME_TYPE_DIR) target.mkdir() else target.createNewFile()
        if (!created) throw FileNotFoundException(target.absolutePath)
        return documentIdFor(target)
    }

    override fun renameDocument(documentId: String, displayName: String): String {
        val src = fileFor(documentId)
        val parent = src.parentFile ?: throw FileNotFoundException(documentId)
        val cleanName = displayName.replace('/', '_').replace('\\', '_').trim()
        val dst = File(parent, cleanName)
        if (!src.renameTo(dst)) throw FileNotFoundException(dst.absolutePath)
        return documentIdFor(dst)
    }

    override fun deleteDocument(documentId: String) {
        val target = fileFor(documentId)
        val ok = if (target.isDirectory) target.deleteRecursively() else target.delete()
        if (!ok) throw FileNotFoundException(documentId)
    }

    override fun isChildDocument(parentDocumentId: String, documentId: String): Boolean {
        val parent = runCatching { fileFor(parentDocumentId).canonicalPath }.getOrNull() ?: return false
        val child = runCatching { fileFor(documentId).canonicalPath }.getOrNull() ?: return false
        return child == parent || child.startsWith("$parent/")
    }

    private fun includeFile(cursor: MatrixCursor, file: File) {
        var flags = 0
        if (file.canWrite()) {
            flags = if (file.isDirectory) {
                flags or Document.FLAG_DIR_SUPPORTS_CREATE or Document.FLAG_SUPPORTS_DELETE or Document.FLAG_SUPPORTS_RENAME
            } else {
                flags or Document.FLAG_SUPPORTS_WRITE or Document.FLAG_SUPPORTS_DELETE or Document.FLAG_SUPPORTS_RENAME
            }
        }
        val mime = if (file.isDirectory) {
            Document.MIME_TYPE_DIR
        } else {
            val ext = file.extension.lowercase()
            MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "application/octet-stream"
        }
        cursor.newRow().apply {
            add(Document.COLUMN_DOCUMENT_ID, documentIdFor(file))
            add(Document.COLUMN_DISPLAY_NAME, file.name)
            add(Document.COLUMN_SIZE, if (file.isDirectory) 0L else file.length())
            add(Document.COLUMN_MIME_TYPE, mime)
            add(Document.COLUMN_LAST_MODIFIED, file.lastModified())
            add(Document.COLUMN_FLAGS, flags)
        }
    }

    private fun documentIdFor(file: File): String {
        val rootPath = rootDir.canonicalPath
        val targetPath = file.canonicalPath
        val rel = if (targetPath == rootPath) "" else targetPath.removePrefix("$rootPath/")
        return "$ROOT_ID:$rel"
    }

    private fun fileFor(documentId: String): File {
        val rel = documentId.substringAfter("$ROOT_ID:", "")
        val base = rootDir.canonicalFile
        val target = if (rel.isEmpty()) base else File(base, rel).canonicalFile
        if (target.path != base.path && !target.path.startsWith("${base.path}/")) {
            throw FileNotFoundException(documentId)
        }
        if (!target.exists()) throw FileNotFoundException(documentId)
        return target
    }

    private companion object {
        const val ROOT_ID = "cale_internal"
        val DEFAULT_ROOT_PROJECTION = arrayOf(
            Root.COLUMN_ROOT_ID,
            Root.COLUMN_DOCUMENT_ID,
            Root.COLUMN_TITLE,
            Root.COLUMN_SUMMARY,
            Root.COLUMN_ICON,
            Root.COLUMN_FLAGS,
            Root.COLUMN_AVAILABLE_BYTES,
            Root.COLUMN_CAPACITY_BYTES,
            Root.COLUMN_MIME_TYPES,
        )
        val DEFAULT_DOCUMENT_PROJECTION = arrayOf(
            Document.COLUMN_DOCUMENT_ID,
            Document.COLUMN_DISPLAY_NAME,
            Document.COLUMN_MIME_TYPE,
            Document.COLUMN_FLAGS,
            Document.COLUMN_SIZE,
            Document.COLUMN_LAST_MODIFIED,
        )
    }
}
