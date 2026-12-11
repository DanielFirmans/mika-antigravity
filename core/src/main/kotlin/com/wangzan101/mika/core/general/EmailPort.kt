package com.wangzan101.mika.core.general

/** Host bridge for encrypted IMAP/Gmail inbox access. */
interface EmailPort {
    suspend fun listRecent(limit: Int = 10): EmailQueryResult
    suspend fun search(query: String, limit: Int = 10): EmailQueryResult
    suspend fun readMessage(uid: String): EmailDetailResult
}

data class EmailHeaderItem(
    val uid: String,
    val subject: String,
    val from: String,
    val date: String,
)

data class EmailQueryResult(
    val ok: Boolean,
    val items: List<EmailHeaderItem> = emptyList(),
    val reason: String? = null,
)

data class EmailDetailResult(
    val ok: Boolean,
    val uid: String = "",
    val subject: String = "",
    val from: String = "",
    val date: String = "",
    val body: String = "",
    val reason: String? = null,
)
