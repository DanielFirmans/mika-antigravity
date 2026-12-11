package com.wangzan101.mika.docfinder

import kotlinx.serialization.Serializable

@Serializable
enum class DocCategory {
    All,
    Document,
    Apk,
    Archive,
    Video,
    Audio,
    Image,
}

@Serializable
data class IndexedDocument(
    val id: String,
    val name: String,
    val path: String,
    val contentUri: String? = null,
    val mimeType: String = "application/octet-stream",
    val extension: String = "",
    val category: DocCategory = DocCategory.Document,
    val sizeBytes: Long = 0L,
    val modifiedAtMs: Long = 0L,
    val folderLabel: String = "",
)

data class DocFinderUiState(
    val scanning: Boolean = false,
    val lastIndexedAtMs: Long = 0L,
    val totalIndexed: Int = 0,
    val items: List<IndexedDocument> = emptyList(),
)
