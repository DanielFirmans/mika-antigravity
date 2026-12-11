package com.wangzan101.mika.docfinder

import com.wangzan101.mika.core.general.DocFileItem
import com.wangzan101.mika.core.general.DocFinderPort
import com.wangzan101.mika.core.general.DocSearchQuery
import com.wangzan101.mika.core.general.DocSearchResult

/** Bridges `:core` [FindDocuments] tool calls into [DocumentFinderManager]. */
class AppDocFinderPort(private val manager: DocumentFinderManager) : DocFinderPort {
    override suspend fun search(query: DocSearchQuery): DocSearchResult {
        val cat = when (query.category.lowercase()) {
            "document", "doc", "docs" -> DocCategory.Document
            "apk", "app" -> DocCategory.Apk
            "archive", "zip" -> DocCategory.Archive
            "video" -> DocCategory.Video
            "audio", "music" -> DocCategory.Audio
            "image", "photo" -> DocCategory.Image
            else -> DocCategory.All
        }
        val hits = manager.search(query.query, cat, query.limit)
        return DocSearchResult(
            ok = true,
            items = hits.map { doc ->
                DocFileItem(
                    name = doc.name,
                    path = doc.path,
                    category = doc.category.name.lowercase(),
                    extension = doc.extension,
                    sizeBytes = doc.sizeBytes,
                    modifiedAtMs = doc.modifiedAtMs,
                    folder = doc.folderLabel,
                )
            },
            scannedCount = manager.state.value.totalIndexed,
        )
    }
}
