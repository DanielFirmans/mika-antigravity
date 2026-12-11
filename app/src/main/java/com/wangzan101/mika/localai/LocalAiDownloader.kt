package com.wangzan101.mika.localai

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import com.wangzan101.mika.cap.sandbox.SandboxDirs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

data class LocalDownloadProgress(
    val modelId: String,
    val bytesRead: Long,
    val totalBytes: Long,
    val error: String? = null,
) {
    val fraction: Float get() = if (totalBytes > 0L) (bytesRead.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
}

/**
 * Handles streaming `.gguf` catalog downloads, SAF custom folder storage + active staging,
 * and local `.gguf` document imports with header verification.
 */
class LocalAiDownloader(
    private val context: Context,
    private val store: LocalAiStore,
    private val scope: CoroutineScope,
    private val onChanged: () -> Unit,
) {
    private val dirs by lazy { SandboxDirs(context) }
    private val http by lazy {
        OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(120, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }
    private val jobs = ConcurrentHashMap<String, Job>()

    private val _progress = MutableStateFlow<Map<String, LocalDownloadProgress>>(emptyMap())
    val progress: StateFlow<Map<String, LocalDownloadProgress>> = _progress.asStateFlow()

    fun defaultModelsDir(): File = File(dirs.home, ".local-ai-models").apply { mkdirs() }

    fun sandboxModelHostFile(model: LocalInstalledModel): File = File(defaultModelsDir(), model.sandboxFileName)

    fun sandboxModelCliPath(model: LocalInstalledModel): String =
        "/root/.local-ai-models/${model.sandboxFileName}"

    fun startDownload(spec: LocalModelSpec) {
        if (jobs[spec.id]?.isActive == true) return
        val job = scope.launch(Dispatchers.IO) {
            val modelsDir = defaultModelsDir()
            val partFile = File(modelsDir, "${spec.fileName}.part")
            val finalFile = File(modelsDir, spec.fileName)
            try {
                _progress.update { it + (spec.id to LocalDownloadProgress(spec.id, 0L, spec.sizeBytes)) }
                val req = Request.Builder().url(spec.url).build()
                http.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        throw IOException("HTTP ${resp.code}")
                    }
                    val body = resp.body ?: throw IOException("Empty response body")
                    val total = body.contentLength().takeIf { it > 0L } ?: spec.sizeBytes
                    body.byteStream().use { ins ->
                        FileOutputStream(partFile).use { out ->
                            val buf = ByteArray(64 * 1024)
                            var readTotal = 0L
                            var lastEmit = 0L
                            while (isActive) {
                                val n = ins.read(buf)
                                if (n <= 0) break
                                if (readTotal == 0L && n >= 4) {
                                    if (!LocalAiCatalog.isValidGgufHeader(buf)) {
                                        throw IOException("Downloaded file is not a valid GGUF binary")
                                    }
                                }
                                out.write(buf, 0, n)
                                readTotal += n
                                val now = System.currentTimeMillis()
                                if (now - lastEmit > 250L) {
                                    lastEmit = now
                                    _progress.update { it + (spec.id to LocalDownloadProgress(spec.id, readTotal, total)) }
                                }
                            }
                            if (!isActive) throw CancellationException("Download cancelled")
                        }
                    }
                }
                if (!verifyGgufFile(partFile)) {
                    throw IOException("Invalid GGUF file header")
                }
                if (finalFile.exists()) finalFile.delete()
                if (!partFile.renameTo(finalFile)) {
                    partFile.copyTo(finalFile, overwrite = true)
                    partFile.delete()
                }
                val size = finalFile.length()
                val customUri = store.current().customFolderUri?.let { tree ->
                    runCatching { copyFileToSafTree(Uri.parse(tree), spec.fileName, finalFile) }.getOrNull()
                }
                val installed = LocalInstalledModel(
                    id = spec.id,
                    name = spec.name,
                    fileName = spec.fileName,
                    sizeBytes = size,
                    customUri = customUri,
                    sandboxFileName = spec.fileName,
                )
                store.upsertModel(installed)
                store.setActiveModel(installed.id)
                pruneStagedCopiesIfCustomFolder()
                _progress.update { it - spec.id }
                onChanged()
            } catch (e: CancellationException) {
                partFile.delete()
                _progress.update { it - spec.id }
                throw e
            } catch (e: Exception) {
                partFile.delete()
                _progress.update { it + (spec.id to LocalDownloadProgress(spec.id, 0L, spec.sizeBytes, e.message ?: "Download failed")) }
            } finally {
                jobs.remove(spec.id)
            }
        }
        jobs[spec.id] = job
    }

    fun cancelDownload(id: String) {
        jobs.remove(id)?.cancel()
        _progress.update { it - id }
    }

    suspend fun importGgufUri(uri: Uri): Result<LocalInstalledModel> = withContext(Dispatchers.IO) {
        runCatching {
            val cr = context.contentResolver
            val displayName = queryDisplayName(uri)
                ?.takeIf { it.isNotBlank() }
                ?.let { if (it.endsWith(".gguf", ignoreCase = true)) it else "$it.gguf" }
                ?: "local-${UUID.randomUUID().toString().take(8)}.gguf"
            val safeFileName = displayName.replace(Regex("[^A-Za-z0-9._-]"), "_")
            val destFile = File(defaultModelsDir(), safeFileName)
            val partFile = File(defaultModelsDir(), "$safeFileName.import")
            try {
                val ins = cr.openInputStream(uri) ?: throw IOException("Cannot open selected file")
                ins.use { input ->
                    val header = ByteArray(4)
                    val firstRead = input.read(header)
                    if (firstRead < 4 || !LocalAiCatalog.isValidGgufHeader(header)) {
                        throw IOException("Selected file is not a valid GGUF model")
                    }
                    FileOutputStream(partFile).use { out ->
                        out.write(header, 0, firstRead)
                        input.copyTo(out, 64 * 1024)
                    }
                }
                if (destFile.exists()) destFile.delete()
                if (!partFile.renameTo(destFile)) {
                    partFile.copyTo(destFile, overwrite = true)
                    partFile.delete()
                }
            } catch (e: Exception) {
                partFile.delete()
                throw e
            }

            val customUri = store.current().customFolderUri?.let { tree ->
                runCatching { copyFileToSafTree(Uri.parse(tree), safeFileName, destFile) }.getOrNull()
            }
            val modelId = "custom-" + safeFileName.removeSuffix(".gguf").lowercase().replace(Regex("[^a-z0-9-]+"), "-").trim('-')
            val record = LocalInstalledModel(
                id = modelId.ifBlank { "custom-model" },
                name = displayName.removeSuffix(".gguf"),
                fileName = safeFileName,
                sizeBytes = destFile.length(),
                customUri = customUri ?: uri.toString(),
                sandboxFileName = safeFileName,
            )
            store.upsertModel(record)
            store.setActiveModel(record.id)
            pruneStagedCopiesIfCustomFolder()
            onChanged()
            record
        }
    }

    suspend fun ensureActiveModelStaged(model: LocalInstalledModel): File = withContext(Dispatchers.IO) {
        val staged = sandboxModelHostFile(model)
        if (staged.isFile && staged.length() > 1024L && verifyGgufFile(staged)) {
            pruneStagedCopiesIfCustomFolder(keepFileName = model.sandboxFileName)
            return@withContext staged
        }
        val uriStr = model.customUri ?: throw IOException("Model file missing: ${model.fileName}")
        val uri = Uri.parse(uriStr)
        val part = File(defaultModelsDir(), "${model.sandboxFileName}.stage")
        context.contentResolver.openInputStream(uri)?.use { ins ->
            FileOutputStream(part).use { out -> ins.copyTo(out, 64 * 1024) }
        } ?: throw IOException("Cannot read model from custom folder")
        if (!verifyGgufFile(part)) {
            part.delete()
            throw IOException("Corrupt GGUF file")
        }
        if (staged.exists()) staged.delete()
        part.renameTo(staged)
        pruneStagedCopiesIfCustomFolder(keepFileName = model.sandboxFileName)
        staged
    }

    fun deleteModelFiles(model: LocalInstalledModel) {
        runCatching { sandboxModelHostFile(model).delete() }
        model.customUri?.let { u ->
            runCatching {
                val uri = Uri.parse(u)
                if (DocumentsContract.isDocumentUri(context, uri)) {
                    DocumentsContract.deleteDocument(context.contentResolver, uri)
                }
            }
        }
        store.removeModel(model.id)
        onChanged()
    }

    private fun pruneStagedCopiesIfCustomFolder(keepFileName: String? = store.activeModel()?.sandboxFileName) {
        if (store.current().customFolderUri == null) return
        val activeName = keepFileName ?: return
        defaultModelsDir().listFiles()?.forEach { f ->
            if (f.isFile && f.name != activeName && f.name.endsWith(".gguf")) {
                val matched = store.current().models.firstOrNull { it.sandboxFileName == f.name }
                if (matched?.customUri != null) {
                    runCatching { f.delete() }
                }
            }
        }
    }

    private fun verifyGgufFile(file: File): Boolean {
        if (!file.isFile || file.length() < 4L) return false
        return runCatching {
            FileInputStream(file).use { ins ->
                val hdr = ByteArray(4)
                ins.read(hdr) == 4 && LocalAiCatalog.isValidGgufHeader(hdr)
            }
        }.getOrDefault(false)
    }

    private fun copyFileToSafTree(treeUri: Uri, fileName: String, source: File): String? {
        val cr = context.contentResolver
        val treeId = DocumentsContract.getTreeDocumentId(treeUri)
        val parentDoc = DocumentsContract.buildDocumentUriUsingTree(treeUri, treeId)
        val docUri = DocumentsContract.createDocument(cr, parentDoc, "application/octet-stream", fileName) ?: return null
        cr.openOutputStream(docUri, "wt")?.use { out ->
            FileInputStream(source).use { ins -> ins.copyTo(out, 64 * 1024) }
        } ?: return null
        return docUri.toString()
    }

    private fun queryDisplayName(uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull()
}
