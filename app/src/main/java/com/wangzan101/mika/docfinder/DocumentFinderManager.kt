package com.wangzan101.mika.docfinder

import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import com.wangzan101.mika.MikaApp
import com.wangzan101.mika.core.workspace.AtomicFiles
import com.wangzan101.mika.downloads.DownloadStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.File
import java.util.Locale

/**
 * Fast zero-quota local Smart Document & File Finder indexing MediaStore files, completed Mika
 * downloads, and readable user document directories without blocking shell calls.
 */
class DocumentFinderManager(private val app: MikaApp) {
    private val cacheFile = File(File(app.filesDir, "settings"), CACHE_FILE_NAME)
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val scanMutex = Mutex()
    private val _state = MutableStateFlow(loadCache())
    val state: StateFlow<DocFinderUiState> = _state.asStateFlow()

    private fun loadCache(): DocFinderUiState {
        if (!cacheFile.isFile) return DocFinderUiState()
        val list = runCatching {
            json.decodeFromString(ListSerializer(IndexedDocument.serializer()), cacheFile.readText())
        }.getOrDefault(emptyList())
        return DocFinderUiState(
            scanning = false,
            lastIndexedAtMs = cacheFile.lastModified(),
            totalIndexed = list.size,
            items = list,
        )
    }

    suspend fun refreshIndex(force: Boolean = true): List<IndexedDocument> = scanMutex.withLock {
        val current = _state.value
        val now = System.currentTimeMillis()
        if (!force && current.items.isNotEmpty() && now - current.lastIndexedAtMs < CACHE_TTL_MS) {
            return@withLock current.items
        }
        _state.update { it.copy(scanning = true) }
        val indexed = withContext(Dispatchers.IO) {
            val map = LinkedHashMap<String, IndexedDocument>()

            // 1. Completed items from Mika's Universal Download Manager
            app.downloads.state.value.items
                .filter { it.status == DownloadStatus.Completed }
                .forEach { dl ->
                    val path = dl.savedPath ?: dl.folderLabel
                    val ext = dl.fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)
                    map[path.lowercase(Locale.ROOT)] = IndexedDocument(
                        id = dl.id,
                        name = dl.fileName,
                        path = path,
                        contentUri = dl.contentUri,
                        mimeType = dl.mimeType,
                        extension = ext,
                        category = categoryForExtension(ext, dl.mimeType),
                        sizeBytes = dl.totalBytes.coerceAtLeast(dl.downloadedBytes),
                        modifiedAtMs = dl.updatedAtMs,
                        folderLabel = dl.folderLabel,
                    )
                }

            // 2. Android MediaStore.Files fast indexed query
            queryMediaStore(map)

            // 3. Direct readable external directories (when storage permission / MANAGE_EXTERNAL_STORAGE allows)
            scanCommonUserFolders(map)

            map.values.sortedByDescending { it.modifiedAtMs }.take(MAX_INDEXED_ITEMS)
        }

        runCatching {
            cacheFile.parentFile?.mkdirs()
            AtomicFiles.write(
                cacheFile,
                json.encodeToString(ListSerializer(IndexedDocument.serializer()), indexed),
                durable = false,
            )
            Unit
        }
        _state.update {
            DocFinderUiState(
                scanning = false,
                lastIndexedAtMs = System.currentTimeMillis(),
                totalIndexed = indexed.size,
                items = indexed,
            )
        }
        indexed
    }

    suspend fun search(
        query: String,
        category: DocCategory = DocCategory.All,
        limit: Int = 60,
    ): List<IndexedDocument> {
        val all = if (_state.value.items.isEmpty()) refreshIndex(force = true) else _state.value.items
        val q = query.trim().lowercase(Locale.ROOT)
        return all.asSequence()
            .filter { category == DocCategory.All || it.category == category }
            .filter { doc ->
                q.isEmpty() ||
                    doc.name.lowercase(Locale.ROOT).contains(q) ||
                    doc.extension == q ||
                    doc.folderLabel.lowercase(Locale.ROOT).contains(q)
            }
            .take(limit)
            .toList()
    }

    private fun queryMediaStore(out: LinkedHashMap<String, IndexedDocument>) {
        val uri = MediaStore.Files.getContentUri("external")
        val projection = arrayOf(
            MediaStore.Files.FileColumns._ID,
            MediaStore.Files.FileColumns.DISPLAY_NAME,
            MediaStore.Files.FileColumns.DATA,
            MediaStore.Files.FileColumns.MIME_TYPE,
            MediaStore.Files.FileColumns.SIZE,
            MediaStore.Files.FileColumns.DATE_MODIFIED,
        )
        runCatching {
            app.contentResolver.query(
                uri,
                projection,
                "${MediaStore.Files.FileColumns.SIZE} > 0",
                null,
                "${MediaStore.Files.FileColumns.DATE_MODIFIED} DESC",
            )?.use { cursor ->
                val idCol = cursor.getColumnIndex(MediaStore.Files.FileColumns._ID)
                val nameCol = cursor.getColumnIndex(MediaStore.Files.FileColumns.DISPLAY_NAME)
                val dataCol = cursor.getColumnIndex(MediaStore.Files.FileColumns.DATA)
                val mimeCol = cursor.getColumnIndex(MediaStore.Files.FileColumns.MIME_TYPE)
                val sizeCol = cursor.getColumnIndex(MediaStore.Files.FileColumns.SIZE)
                val modCol = cursor.getColumnIndex(MediaStore.Files.FileColumns.DATE_MODIFIED)

                var count = 0
                while (cursor.moveToNext() && count < 1800) {
                    val path = if (dataCol >= 0) cursor.getString(dataCol) else null
                    val name = (if (nameCol >= 0) cursor.getString(nameCol) else null)
                        ?: path?.let { File(it).name }
                        ?: continue
                    if (name.startsWith(".")) continue
                    val ext = name.substringAfterLast('.', "").lowercase(Locale.ROOT)
                    if (ext !in INTERESTING_EXTENSIONS) continue
                    val id = if (idCol >= 0) cursor.getLong(idCol) else -1L
                    val mime = (if (mimeCol >= 0) cursor.getString(mimeCol) else null)
                        ?: MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)
                        ?: "application/octet-stream"
                    val size = if (sizeCol >= 0) cursor.getLong(sizeCol) else 0L
                    val modSec = if (modCol >= 0) cursor.getLong(modCol) else 0L
                    val key = (path ?: name).lowercase(Locale.ROOT)
                    if (key !in out) {
                        val contentUri = if (id >= 0L) ContentUris.withAppendedId(uri, id).toString() else null
                        out[key] = IndexedDocument(
                            id = "ms_$id",
                            name = name,
                            path = path ?: name,
                            contentUri = contentUri,
                            mimeType = mime,
                            extension = ext,
                            category = categoryForExtension(ext, mime),
                            sizeBytes = size,
                            modifiedAtMs = modSec * 1000L,
                            folderLabel = path?.let { compactFolder(it) } ?: "MediaStore",
                        )
                        count++
                    }
                }
            }
        }
    }

    private fun scanCommonUserFolders(out: LinkedHashMap<String, IndexedDocument>) {
        val root = Environment.getExternalStorageDirectory() ?: return
        if (!root.canRead()) return
        val candidates = listOf(
            File(root, "Download"),
            File(root, "Documents"),
            File(root, "Geminizzo"),
            File(root, "Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Documents"),
            File(root, "Telegram/Telegram Documents"),
        )
        for (dir in candidates) {
            if (!dir.isDirectory || !dir.canRead()) continue
            walkLimited(dir, depth = 0, maxDepth = 4, out = out)
        }
    }

    private fun walkLimited(
        dir: File,
        depth: Int,
        maxDepth: Int,
        out: LinkedHashMap<String, IndexedDocument>,
    ) {
        if (depth > maxDepth || out.size >= MAX_INDEXED_ITEMS) return
        val children = dir.listFiles() ?: return
        for (child in children) {
            if (out.size >= MAX_INDEXED_ITEMS) break
            if (child.name.startsWith(".")) continue
            if (child.isDirectory) {
                if (child.name !in SKIP_DIRS) {
                    walkLimited(child, depth + 1, maxDepth, out)
                }
            } else if (child.isFile) {
                val ext = child.extension.lowercase(Locale.ROOT)
                if (ext !in INTERESTING_EXTENSIONS) continue
                val key = child.absolutePath.lowercase(Locale.ROOT)
                if (key !in out) {
                    val mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "application/octet-stream"
                    out[key] = IndexedDocument(
                        id = "fs_${key.hashCode()}",
                        name = child.name,
                        path = child.absolutePath,
                        contentUri = resolveMediaStoreUriForPath(child.absolutePath),
                        mimeType = mime,
                        extension = ext,
                        category = categoryForExtension(ext, mime),
                        sizeBytes = child.length(),
                        modifiedAtMs = child.lastModified(),
                        folderLabel = compactFolder(child.absolutePath),
                    )
                }
            }
        }
    }

    private fun resolveMediaStoreUriForPath(path: String): String? = runCatching {
        val uri = MediaStore.Files.getContentUri("external")
        app.contentResolver.query(
            uri,
            arrayOf(MediaStore.Files.FileColumns._ID),
            "${MediaStore.Files.FileColumns.DATA} = ?",
            arrayOf(path),
            null,
        )?.use { c ->
            if (c.moveToFirst()) {
                val id = c.getLong(0)
                ContentUris.withAppendedId(uri, id).toString()
            } else null
        }
    }.getOrNull()

    fun openFile(context: Context, doc: IndexedDocument): Boolean {
        val uri = doc.contentUri?.let(Uri::parse) ?: resolveMediaStoreUriForPath(doc.path)?.let(Uri::parse) ?: return false
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, doc.mimeType.ifBlank { "*/*" })
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return runCatching { context.startActivity(intent); true }.getOrDefault(false)
    }

    fun shareFile(context: Context, doc: IndexedDocument): Boolean {
        val uri = doc.contentUri?.let(Uri::parse) ?: resolveMediaStoreUriForPath(doc.path)?.let(Uri::parse) ?: return false
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = doc.mimeType.ifBlank { "*/*" }
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return runCatching {
            context.startActivity(Intent.createChooser(intent, doc.name).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            true
        }.getOrDefault(false)
    }

    private fun compactFolder(path: String): String {
        val parent = File(path).parentFile?.absolutePath ?: ""
        return parent.removePrefix("/storage/emulated/0/").ifEmpty { "/" }
    }

    companion object {
        private const val CACHE_FILE_NAME = "doc-index-cache.json"
        private const val CACHE_TTL_MS = 60_000L
        private const val MAX_INDEXED_ITEMS = 2500
        private val SKIP_DIRS = setOf("node_modules", ".git", "build", ".gradle", "cache")
        private val INTERESTING_EXTENSIONS = setOf(
            "pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "txt", "md", "csv", "epub", "json", "rtf",
            "apk",
            "zip", "rar", "7z", "tar", "gz", "xz",
            "mp4", "mkv", "webm", "mov",
            "mp3", "m4a", "wav", "flac", "ogg",
            "jpg", "jpeg", "png", "webp",
        )

        fun categoryForExtension(ext: String, mime: String): DocCategory {
            val e = ext.lowercase(Locale.ROOT)
            val m = mime.lowercase(Locale.ROOT)
            return when {
                e == "apk" || m.contains("android.package-archive") -> DocCategory.Apk
                e in setOf("zip", "rar", "7z", "tar", "gz", "xz") -> DocCategory.Archive
                e in setOf("mp4", "mkv", "webm", "mov") || m.startsWith("video/") -> DocCategory.Video
                e in setOf("mp3", "m4a", "wav", "flac", "ogg") || m.startsWith("audio/") -> DocCategory.Audio
                e in setOf("jpg", "jpeg", "png", "webp") || m.startsWith("image/") -> DocCategory.Image
                else -> DocCategory.Document
            }
        }
    }
}
