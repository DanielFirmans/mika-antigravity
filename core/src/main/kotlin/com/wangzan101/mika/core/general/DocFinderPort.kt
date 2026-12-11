package com.wangzan101.mika.core.general

/** Host bridge for Mika's fast indexed Smart Document & File Finder. */
interface DocFinderPort {
    suspend fun search(query: DocSearchQuery): DocSearchResult
}

data class DocSearchQuery(
    val query: String = "",
    val category: String = "all",
    val limit: Int = 25,
)

data class DocSearchResult(
    val ok: Boolean,
    val items: List<DocFileItem> = emptyList(),
    val scannedCount: Int = 0,
    val reason: String? = null,
)

data class DocFileItem(
    val name: String,
    val path: String,
    val category: String,
    val extension: String,
    val sizeBytes: Long,
    val modifiedAtMs: Long,
    val folder: String,
)
