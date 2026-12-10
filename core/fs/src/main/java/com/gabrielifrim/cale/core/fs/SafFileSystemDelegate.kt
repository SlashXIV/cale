package com.gabrielifrim.cale.core.fs

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import androidx.core.net.toUri
import com.gabrielifrim.cale.core.domain.logic.FileKindClassifier
import com.gabrielifrim.cale.core.domain.logic.FsUriScheme
import com.gabrielifrim.cale.core.domain.model.DirectoryError
import com.gabrielifrim.cale.core.domain.model.DirectoryListingResult
import com.gabrielifrim.cale.core.domain.model.FileNode
import com.gabrielifrim.cale.core.domain.model.FsPath
import com.gabrielifrim.cale.core.domain.model.QuickOpError
import com.gabrielifrim.cale.core.domain.model.QuickOpResult
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.InputStream
import java.io.OutputStream
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Backend direct Storage Access Framework (USB OTG, carte SD, fournisseurs tiers)
 * via [DocumentsContract] sans passer par DocumentFile (plus rapide et sans requêtes redondantes).
 */
@Singleton
class SafFileSystemDelegate @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val projection = arrayOf(
        DocumentsContract.Document.COLUMN_DOCUMENT_ID,
        DocumentsContract.Document.COLUMN_DISPLAY_NAME,
        DocumentsContract.Document.COLUMN_MIME_TYPE,
        DocumentsContract.Document.COLUMN_SIZE,
        DocumentsContract.Document.COLUMN_LAST_MODIFIED,
    )

    fun persistTreePermission(treeUri: Uri): String {
        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        runCatching { context.contentResolver.takePersistableUriPermission(treeUri, flags) }
        val rootDocId = DocumentsContract.getTreeDocumentId(treeUri)
        val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, rootDocId)
        val displayName = querySingleDisplayName(docUri)
            ?: rootDocId.substringAfterLast(':').substringAfterLast('/').ifBlank { treeUri.lastPathSegment.orEmpty() }
        return displayName
    }

    fun releaseTreePermission(treeUriString: String) {
        val uri = treeUriString.toUri()
        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        runCatching { context.contentResolver.releasePersistableUriPermission(uri, flags) }
    }

    suspend fun listDirectory(
        safPath: FsPath,
        includeHidden: Boolean,
    ): DirectoryListingResult = withContext(Dispatchers.IO) {
        val loc = FsUriScheme.parseSafPath(safPath)
            ?: return@withContext DirectoryListingResult.Failure(safPath, DirectoryError.NotFound)
        val treeUri = loc.treeUri.toUri()
        val docId = loc.documentId.ifEmpty {
            runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrElse {
                return@withContext DirectoryListingResult.Failure(safPath, DirectoryError.VolumeUnavailable)
            }
        }
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, docId)
        val nodes = mutableListOf<FileNode>()

        try {
            context.contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                val idIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                val nameIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                val mimeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
                val sizeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
                val modIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)

                while (cursor.moveToNext()) {
                    val childId = if (idIdx >= 0) cursor.getString(idIdx) ?: continue else continue
                    val name = if (nameIdx >= 0) cursor.getString(nameIdx) ?: childId else childId
                    val isHidden = name.startsWith(".")
                    if (!includeHidden && isHidden) continue
                    val mime = if (mimeIdx >= 0) cursor.getString(mimeIdx) else null
                    val isDir = mime == DocumentsContract.Document.MIME_TYPE_DIR
                    val size = if (!isDir && sizeIdx >= 0 && !cursor.isNull(sizeIdx)) cursor.getLong(sizeIdx) else 0L
                    val mtime = if (modIdx >= 0 && !cursor.isNull(modIdx)) cursor.getLong(modIdx) else 0L
                    val ext = if (!isDir) name.substringAfterLast('.', "").lowercase(Locale.ROOT) else ""

                    nodes += FileNode(
                        path = FsUriScheme.buildSafPath(loc.treeUri, childId),
                        name = name,
                        kind = FileKindClassifier.classify(name, isDir),
                        isDirectory = isDir,
                        isSymlink = false,
                        isHidden = isHidden,
                        sizeBytes = size.coerceAtLeast(0L),
                        lastModifiedEpochMs = mtime,
                        extension = ext,
                    )
                }
            } ?: return@withContext DirectoryListingResult.Failure(safPath, DirectoryError.VolumeUnavailable)
            DirectoryListingResult.Success(safPath, nodes)
        } catch (_: SecurityException) {
            DirectoryListingResult.Failure(safPath, DirectoryError.AccessDenied)
        } catch (e: Exception) {
            DirectoryListingResult.Failure(safPath, DirectoryError.IoFailure(e.message ?: e.javaClass.simpleName))
        }
    }

    suspend fun createFolder(parentSafPath: FsPath, name: String): QuickOpResult = withContext(Dispatchers.IO) {
        val loc = FsUriScheme.parseSafPath(parentSafPath) ?: return@withContext QuickOpResult.Failure(QuickOpError.NOT_FOUND)
        val treeUri = loc.treeUri.toUri()
        val parentDocId = loc.documentId.ifEmpty { DocumentsContract.getTreeDocumentId(treeUri) }
        val parentUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, parentDocId)
        val created = runCatching {
            DocumentsContract.createDocument(
                context.contentResolver,
                parentUri,
                DocumentsContract.Document.MIME_TYPE_DIR,
                name,
            )
        }.getOrNull()
        if (created != null) QuickOpResult.Success else QuickOpResult.Failure(QuickOpError.ACCESS_DENIED)
    }

    suspend fun rename(safPath: FsPath, newName: String): QuickOpResult = withContext(Dispatchers.IO) {
        val docUri = toDocumentUri(safPath) ?: return@withContext QuickOpResult.Failure(QuickOpError.NOT_FOUND)
        val renamed = runCatching {
            DocumentsContract.renameDocument(context.contentResolver, docUri, newName)
        }.getOrNull()
        if (renamed != null) QuickOpResult.Success else QuickOpResult.Failure(QuickOpError.IO_ERROR)
    }

    suspend fun createFolderAndReturnPath(parentSafPath: FsPath, name: String): FsPath? = withContext(Dispatchers.IO) {
        val loc = FsUriScheme.parseSafPath(parentSafPath) ?: return@withContext null
        val treeUri = loc.treeUri.toUri()
        val parentDocId = loc.documentId.ifEmpty { DocumentsContract.getTreeDocumentId(treeUri) }
        val parentUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, parentDocId)
        val created = runCatching {
            DocumentsContract.createDocument(
                context.contentResolver,
                parentUri,
                DocumentsContract.Document.MIME_TYPE_DIR,
                name,
            )
        }.getOrNull() ?: return@withContext null
        val childDocId = runCatching { DocumentsContract.getDocumentId(created) }.getOrNull() ?: return@withContext null
        FsUriScheme.buildSafPath(loc.treeUri, childDocId)
    }

    suspend fun delete(safPath: FsPath): Boolean = withContext(Dispatchers.IO) {
        val docUri = toDocumentUri(safPath) ?: return@withContext false
        runCatching { DocumentsContract.deleteDocument(context.contentResolver, docUri) }.getOrDefault(false)
    }

    fun deleteUri(uri: Uri): Boolean =
        runCatching { DocumentsContract.deleteDocument(context.contentResolver, uri) }.getOrDefault(false)

    fun isDirectory(safPath: FsPath): Boolean {
        val uri = toDocumentUri(safPath) ?: return false
        return runCatching {
            context.contentResolver.query(
                uri,
                arrayOf(DocumentsContract.Document.COLUMN_MIME_TYPE),
                null,
                null,
                null,
            )?.use { c ->
                c.moveToFirst() && c.getString(0) == DocumentsContract.Document.MIME_TYPE_DIR
            } ?: false
        }.getOrDefault(false)
    }

    fun toDocumentUri(safPath: FsPath): Uri? {
        val loc = FsUriScheme.parseSafPath(safPath) ?: return null
        val treeUri = loc.treeUri.toUri()
        val docId = loc.documentId.ifEmpty {
            runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull() ?: return null
        }
        return DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
    }

    fun openInputStream(safPath: FsPath): InputStream? {
        val uri = toDocumentUri(safPath) ?: return null
        return runCatching { context.contentResolver.openInputStream(uri) }.getOrNull()
    }

    fun createDocumentAndOpenOutput(
        parentSafPath: FsPath,
        fileName: String,
        mimeType: String = "application/octet-stream",
    ): Pair<Uri, OutputStream>? {
        val loc = FsUriScheme.parseSafPath(parentSafPath) ?: return null
        val treeUri = loc.treeUri.toUri()
        val parentDocId = loc.documentId.ifEmpty { DocumentsContract.getTreeDocumentId(treeUri) }
        val parentUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, parentDocId)
        val createdUri = runCatching {
            DocumentsContract.createDocument(context.contentResolver, parentUri, mimeType, fileName)
        }.getOrNull() ?: return null
        val out = runCatching { context.contentResolver.openOutputStream(createdUri) }.getOrNull()
        if (out == null) {
            deleteUri(createdUri)
            return null
        }
        return createdUri to out
    }

    fun queryDisplayName(safPath: FsPath): String? {
        val uri = toDocumentUri(safPath) ?: return null
        return querySingleDisplayName(uri)
    }

    private fun querySingleDisplayName(docUri: Uri): String? {
        return runCatching {
            context.contentResolver.query(
                docUri,
                arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME),
                null,
                null,
                null,
            )?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
        }.getOrNull()
    }
}
