package com.batchrenamer.app.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import com.batchrenamer.app.domain.NamingPlanner
import java.io.IOException

data class FolderEntry(
    val uri: Uri,
    val documentId: String,
    val displayName: String,
    val mimeType: String?,
    val size: Long,
    val lastModified: Long,
    val isDirectory: Boolean,
) {
    val extension: String
        get() = NamingPlanner.extensionOf(displayName)
}

data class FolderSnapshot(
    val rootUri: Uri,
    val folderName: String,
    val displayPath: String,
    val entries: List<FolderEntry>,
) {
    val files: List<FolderEntry>
        get() = entries.filterNot { it.isDirectory }

    val subfolderCount: Int
        get() = entries.count { it.isDirectory }

    val allChildNames: List<String>
        get() = entries.map { it.displayName }
}

/**
 * All interaction with Android's Storage Access Framework lives here. The app
 * never asks for broad storage permissions; it only reads and renames inside
 * the folder tree the user explicitly picked.
 */
class FolderRepository(private val context: Context) {

    private val resolver get() = context.contentResolver

    fun takePersistablePermission(uri: Uri): Boolean {
        return try {
            resolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
            )
            true
        } catch (_: SecurityException) {
            false
        }
    }

    fun loadFolder(treeUri: Uri): FolderSnapshot {
        val treeDocumentId = try {
            DocumentsContract.getTreeDocumentId(treeUri)
        } catch (error: IllegalArgumentException) {
            throw IOException("无法识别所选文件夹，请重新选择。", error)
        }

        val rootDocumentUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, treeDocumentId)
        val childrenUri =
            DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, treeDocumentId)

        val folderName = queryDisplayName(rootDocumentUri)
            ?: deriveFolderName(treeDocumentId)
        val entries = queryChildren(childrenUri)

        return FolderSnapshot(
            rootUri = treeUri,
            folderName = folderName,
            displayPath = buildDisplayPath(treeDocumentId, folderName),
            entries = entries,
        )
    }

    fun renameDocument(documentUri: Uri, targetName: String): Uri {
        val renamed = try {
            DocumentsContract.renameDocument(resolver, documentUri, targetName)
        } catch (error: Exception) {
            throw error
        }
        return renamed ?: throw IOException("文件提供方未接受新的文件名。")
    }

    fun documentIdOf(uri: Uri): String? {
        return try {
            DocumentsContract.getDocumentId(uri)
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    private fun queryChildren(childrenUri: Uri): List<FolderEntry> {
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED,
        )

        val cursor = try {
            resolver.query(childrenUri, projection, null, null, null)
        } catch (error: Exception) {
            throw IOException(
                "无法读取文件夹内容：${error.localizedMessage ?: "系统文件服务异常"}",
                error,
            )
        } ?: throw IOException("系统文件提供方没有返回文件列表。")

        return cursor.use {
            val idColumn = it.getColumnIndexOrThrow(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            )
            val nameColumn = it.getColumnIndexOrThrow(
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            )
            val mimeColumn = it.getColumnIndexOrThrow(
                DocumentsContract.Document.COLUMN_MIME_TYPE,
            )
            val sizeColumn = it.getColumnIndexOrThrow(
                DocumentsContract.Document.COLUMN_SIZE,
            )
            val modifiedColumn = it.getColumnIndexOrThrow(
                DocumentsContract.Document.COLUMN_LAST_MODIFIED,
            )

            val result = ArrayList<FolderEntry>(it.count)
            while (it.moveToNext()) {
                val documentId = it.getString(idColumn) ?: continue
                val displayName = it.getString(nameColumn) ?: continue
                val mimeType = it.getString(mimeColumn)
                val size = if (it.isNull(sizeColumn)) 0L else it.getLong(sizeColumn)
                val modified = if (it.isNull(modifiedColumn)) 0L else it.getLong(modifiedColumn)
                result += FolderEntry(
                    uri = DocumentsContract.buildDocumentUriUsingTree(childrenUri, documentId),
                    documentId = documentId,
                    displayName = displayName,
                    mimeType = mimeType,
                    size = size,
                    lastModified = modified,
                    isDirectory = mimeType == DocumentsContract.Document.MIME_TYPE_DIR,
                )
            }
            result
        }
    }

    private fun queryDisplayName(documentUri: Uri): String? {
        return try {
            resolver.query(
                documentUri,
                arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME),
                null,
                null,
                null,
            )?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun deriveFolderName(treeDocumentId: String): String {
        val relative = treeDocumentId.substringAfter(':', missingDelimiterValue = "")
            .trim('/')
        if (relative.isNotEmpty()) {
            return relative.substringAfterLast('/')
        }
        return when (treeDocumentId.substringBefore(':').lowercase()) {
            "primary" -> "内部存储"
            "home" -> "文档"
            "downloads" -> "下载"
            else -> "已选择的文件夹"
        }
    }

    private fun buildDisplayPath(treeDocumentId: String, folderName: String): String {
        val separator = treeDocumentId.indexOf(':')
        if (separator <= 0 || separator == treeDocumentId.lastIndex) {
            return folderName
        }

        val volume = treeDocumentId.substring(0, separator)
        val rootLabel = when {
            volume.equals("primary", ignoreCase = true) -> "内部存储"
            volume.equals("home", ignoreCase = true) -> "文档"
            volume.equals("downloads", ignoreCase = true) -> "下载"
            REMOVABLE_VOLUME.matches(volume) -> "存储卡"
            else -> return folderName
        }

        val parts = treeDocumentId.substring(separator + 1)
            .trim('/')
            .split('/')
            .filter { it.isNotBlank() && it != "." }
        if (parts.isEmpty()) {
            return rootLabel
        }
        return "$rootLabel / ${parts.joinToString(" / ")}"
    }

    private companion object {
        val REMOVABLE_VOLUME = Regex("^[0-9A-Fa-f]{4}-[0-9A-Fa-f]{4}$")
    }
}
