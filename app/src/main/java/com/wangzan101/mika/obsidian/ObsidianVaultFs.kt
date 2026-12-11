package com.wangzan101.mika.obsidian

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import java.io.InputStreamReader
import java.io.OutputStreamWriter

/**
 * Pure Android `DocumentsContract` filesystem layer for reading and writing Markdown files inside
 * a user-chosen SAF Obsidian vault folder (`Mika/` root subdirectory).
 */
class ObsidianVaultFs(private val context: Context) {
    private val cr get() = context.contentResolver

    fun writeMarkdown(treeUri: Uri, subdirParts: List<String>, fileName: String, content: String): Boolean = runCatching {
        val folderUri = ensureFolderPath(treeUri, subdirParts) ?: return false
        val existingDoc = findChild(treeUri, folderUri, fileName)?.first
        val targetUri = existingDoc ?: DocumentsContract.createDocument(cr, folderUri, "text/markdown", fileName) ?: return false
        cr.openOutputStream(targetUri, "wt")?.use { out ->
            OutputStreamWriter(out, Charsets.UTF_8).use { w -> w.write(content) }
        } ?: return false
        true
    }.getOrDefault(false)

    fun readMarkdown(treeUri: Uri, subdirParts: List<String>, fileName: String): String? = runCatching {
        val folderUri = findFolderPath(treeUri, subdirParts) ?: return null
        val docUri = findChild(treeUri, folderUri, fileName)?.first ?: return null
        readText(docUri)
    }.getOrNull()

    fun listMarkdownFiles(treeUri: Uri, subdirParts: List<String>): List<Pair<String, Uri>> = runCatching {
        val folderUri = findFolderPath(treeUri, subdirParts) ?: return emptyList()
        listChildren(treeUri, folderUri)
            .filter { !it.isDir && it.name.endsWith(".md", ignoreCase = true) }
            .map { it.name to it.uri }
    }.getOrDefault(emptyList())

    fun readText(docUri: Uri): String? = runCatching {
        cr.openInputStream(docUri)?.use { ins ->
            InputStreamReader(ins, Charsets.UTF_8).readText()
        }
    }.getOrNull()

    private fun ensureFolderPath(treeUri: Uri, parts: List<String>): Uri? {
        var curDocId = DocumentsContract.getTreeDocumentId(treeUri)
        var curUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, curDocId)
        for (part in parts) {
            val existing = findChild(treeUri, curUri, part)
            curUri = if (existing != null && existing.second) {
                existing.first
            } else {
                DocumentsContract.createDocument(cr, curUri, DocumentsContract.Document.MIME_TYPE_DIR, part)
                    ?: return null
            }
        }
        return curUri
    }

    private fun findFolderPath(treeUri: Uri, parts: List<String>): Uri? {
        var curUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, DocumentsContract.getTreeDocumentId(treeUri))
        for (part in parts) {
            val child = findChild(treeUri, curUri, part) ?: return null
            if (!child.second) return null
            curUri = child.first
        }
        return curUri
    }

    private fun findChild(treeUri: Uri, parentDocUri: Uri, name: String): Pair<Uri, Boolean>? =
        listChildren(treeUri, parentDocUri).firstOrNull { it.name == name }?.let { it.uri to it.isDir }

    private data class ChildEntry(val name: String, val uri: Uri, val isDir: Boolean)

    private fun listChildren(treeUri: Uri, parentDocUri: Uri): List<ChildEntry> {
        val parentDocId = DocumentsContract.getDocumentId(parentDocUri)
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
        val out = ArrayList<ChildEntry>()
        cr.query(
            childrenUri,
            arrayOf(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE,
            ),
            null,
            null,
            null,
        )?.use { cursor ->
            while (cursor.moveToNext()) {
                val id = cursor.getString(0) ?: continue
                val name = cursor.getString(1) ?: continue
                val mime = cursor.getString(2).orEmpty()
                val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, id)
                out += ChildEntry(name, docUri, mime == DocumentsContract.Document.MIME_TYPE_DIR)
            }
        }
        return out
    }
}
