package com.wangzan101.mika.downloads

import android.content.ContentResolver
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.MediaStore
import java.io.File

data class CommittedDownloadFile(
    val contentUri: String?,
    val savedPath: String,
    val folderLabel: String,
)

/**
 * Commits finished `.part` downloads into either the user's chosen Storage Access Framework custom folder
 * (`customFolderUri` via pure `DocumentsContract`), or MediaStore `Downloads/MikaDownloads/`
 * (visible directly in the device file manager without extra permissions).
 */
internal object DownloadDestination {
    fun commitFile(
        context: Context,
        partFile: File,
        desiredName: String,
        mimeType: String,
        customFolderUri: String?,
        customFolderLabel: String?,
        subfolder: String? = null,
    ): CommittedDownloadFile {
        val safeName = UniversalMediaExtractor.sanitizeFileName(desiredName)
        if (!customFolderUri.isNullOrBlank()) {
            commitToSafFolder(context, partFile, safeName, mimeType, Uri.parse(customFolderUri), customFolderLabel, subfolder)
                ?.let { return it }
        }
        return commitToMediaStoreDownloads(context, partFile, safeName, mimeType, subfolder)
    }

    private fun commitToSafFolder(
        context: Context,
        partFile: File,
        desiredName: String,
        mimeType: String,
        treeUri: Uri,
        label: String?,
        subfolder: String?,
    ): CommittedDownloadFile? = runCatching {
        val cr = context.contentResolver
        var dirDocId = DocumentsContract.getTreeDocumentId(treeUri)
        var dirUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, dirDocId)
        val cleanSub = subfolder?.trim()?.trim('/', '\\')?.takeIf { it.isNotEmpty() }
        if (cleanSub != null) {
            val existingSub = findChildByName(cr, treeUri, dirDocId, cleanSub, wantDir = true)
            val createdSub = existingSub ?: DocumentsContract.createDocument(
                cr,
                dirUri,
                DocumentsContract.Document.MIME_TYPE_DIR,
                cleanSub,
            )
            if (createdSub != null) {
                dirUri = createdSub
                dirDocId = DocumentsContract.getDocumentId(createdSub)
            }
        }

        val existingNames = listChildNames(cr, treeUri, dirDocId)
        val finalName = uniqueName(existingNames, desiredName)
        val docUri = DocumentsContract.createDocument(cr, dirUri, mimeType, finalName) ?: return@runCatching null
        val out = cr.openOutputStream(docUri) ?: run {
            runCatching { DocumentsContract.deleteDocument(cr, docUri) }
            return@runCatching null
        }
        out.use { dst -> partFile.inputStream().use { src -> src.copyTo(dst, bufferSize = 64 * 1024) } }
        val baseLabel = label?.takeIf { it.isNotBlank() }
            ?: DocumentsContract.getTreeDocumentId(treeUri).substringAfter(':').ifBlank { "Custom Folder" }
        val folderDisplay = if (cleanSub != null) "$baseLabel/$cleanSub" else baseLabel
        CommittedDownloadFile(
            contentUri = docUri.toString(),
            savedPath = "$folderDisplay/$finalName",
            folderLabel = folderDisplay,
        )
    }.getOrNull()

    private fun findChildByName(
        cr: ContentResolver,
        treeUri: Uri,
        parentDocId: String,
        name: String,
        wantDir: Boolean,
    ): Uri? {
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
        return runCatching {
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
            )?.use { c ->
                while (c.moveToNext()) {
                    val docName = c.getString(1) ?: continue
                    val mime = c.getString(2)
                    val isDir = mime == DocumentsContract.Document.MIME_TYPE_DIR
                    if (docName == name && (!wantDir || isDir)) {
                        return@use DocumentsContract.buildDocumentUriUsingTree(treeUri, c.getString(0))
                    }
                }
                null
            }
        }.getOrNull()
    }

    private fun listChildNames(
        cr: ContentResolver,
        treeUri: Uri,
        parentDocId: String,
    ): Set<String> {
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
        val names = HashSet<String>()
        runCatching {
            cr.query(
                childrenUri,
                arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME),
                null,
                null,
                null,
            )?.use { c ->
                while (c.moveToNext()) {
                    c.getString(0)?.let(names::add)
                }
            }
        }
        return names
    }

    private fun commitToMediaStoreDownloads(
        context: Context,
        partFile: File,
        desiredName: String,
        mimeType: String,
        subfolder: String?,
    ): CommittedDownloadFile {
        val cleanSub = subfolder?.trim()?.trim('/', '\\')?.takeIf { it.isNotEmpty() }
        val relativeDir = buildString {
            append(Environment.DIRECTORY_DOWNLOADS).append("/MikaDownloads")
            if (cleanSub != null) append("/").append(cleanSub)
        }
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, desiredName)
            put(MediaStore.Downloads.MIME_TYPE, mimeType)
            put(MediaStore.Downloads.RELATIVE_PATH, relativeDir)
            put(MediaStore.Downloads.IS_PENDING, 1)
        }
        val resolver = context.contentResolver
        val insertedUri = runCatching {
            resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
        }.getOrNull()

        if (insertedUri != null) {
            val copied = runCatching {
                resolver.openOutputStream(insertedUri)?.use { dst ->
                    partFile.inputStream().use { src -> src.copyTo(dst, bufferSize = 64 * 1024) }
                }
                val doneValues = ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }
                resolver.update(insertedUri, doneValues, null, null)
            }.isSuccess
            if (copied) {
                val diskPath = "/storage/emulated/0/$relativeDir/$desiredName"
                return CommittedDownloadFile(
                    contentUri = insertedUri.toString(),
                    savedPath = diskPath,
                    folderLabel = relativeDir,
                )
            }
            runCatching { resolver.delete(insertedUri, null, null) }
        }

        val appDir = File(context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.filesDir, cleanSub ?: "")
        appDir.mkdirs()
        val destFile = uniqueLocalFile(appDir, desiredName)
        partFile.inputStream().use { src -> destFile.outputStream().use { dst -> src.copyTo(dst, 64 * 1024) } }
        return CommittedDownloadFile(
            contentUri = null,
            savedPath = destFile.absolutePath,
            folderLabel = appDir.absolutePath,
        )
    }

    private fun uniqueName(existing: Set<String>, name: String): String {
        if (name !in existing) return name
        val dot = name.lastIndexOf('.')
        val stem = if (dot > 0) name.substring(0, dot) else name
        val ext = if (dot > 0) name.substring(dot) else ""
        var i = 1
        while (true) {
            val candidate = "${stem}_$i$ext"
            if (candidate !in existing) return candidate
            i++
        }
    }

    private fun uniqueLocalFile(dir: File, name: String): File {
        var candidate = File(dir, name)
        if (!candidate.exists()) return candidate
        val dot = name.lastIndexOf('.')
        val stem = if (dot > 0) name.substring(0, dot) else name
        val ext = if (dot > 0) name.substring(dot) else ""
        var i = 1
        while (candidate.exists()) {
            candidate = File(dir, "${stem}_$i$ext")
            i++
        }
        return candidate
    }

    fun openFile(context: Context, item: DownloadItem): Boolean {
        val uri = item.contentUri?.let(Uri::parse) ?: return false
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, item.mimeType.ifBlank { "*/*" })
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return runCatching { context.startActivity(intent); true }.getOrDefault(false)
    }

    fun shareFile(context: Context, item: DownloadItem): Boolean {
        val uri = item.contentUri?.let(Uri::parse) ?: return false
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = item.mimeType.ifBlank { "*/*" }
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(intent, item.fileName).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching { context.startActivity(chooser); true }.getOrDefault(false)
    }
}
