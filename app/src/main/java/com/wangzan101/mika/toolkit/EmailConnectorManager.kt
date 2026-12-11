package com.wangzan101.mika.toolkit

import android.util.Base64
import com.wangzan101.mika.MikaApp
import com.wangzan101.mika.core.general.EmailDetailResult
import com.wangzan101.mika.core.general.EmailHeaderItem
import com.wangzan101.mika.core.general.EmailPort
import com.wangzan101.mika.core.general.EmailQueryResult
import com.wangzan101.mika.core.workspace.AtomicFiles
import com.wangzan101.mika.settings.KeystoreKeyCipher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.File
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.nio.charset.StandardCharsets
import javax.net.ssl.SSLSocketFactory

@Serializable
data class EmailImapAccount(
    val host: String = "imap.gmail.com",
    val port: Int = 993,
    val email: String = "",
    val appPassword: String = "",
) {
    val isConfigured: Boolean get() = host.isNotBlank() && email.isNotBlank() && appPassword.isNotBlank()
}

/**
 * Pure-Kotlin TLS IMAP4rev1 email connector (zero extra Mail library needed). Credentials are
 * hardware-encrypted using [KeystoreKeyCipher]. Compatible with Gmail App Passwords & any IMAP host.
 */
class EmailConnectorManager(private val app: MikaApp) {
    private val encFile = File(File(app.filesDir, "toolkit"), "imap-account.bin")
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val cipher by lazy { KeystoreKeyCipher("mika-email-imap") }

    private val _account = MutableStateFlow(loadAccount())
    val account: StateFlow<EmailImapAccount> = _account.asStateFlow()

    private val _emails = MutableStateFlow<List<EmailHeaderItem>>(emptyList())
    val emails: StateFlow<List<EmailHeaderItem>> = _emails.asStateFlow()

    private fun loadAccount(): EmailImapAccount {
        if (!encFile.isFile) return EmailImapAccount()
        return runCatching {
            val plain = String(cipher.decrypt(encFile.readBytes()), StandardCharsets.UTF_8)
            json.decodeFromString(EmailImapAccount.serializer(), plain)
        }.getOrDefault(EmailImapAccount())
    }

    fun saveAccount(cfg: EmailImapAccount) {
        _account.value = cfg
        runCatching {
            encFile.parentFile?.mkdirs()
            val bytes = cipher.encrypt(json.encodeToString(EmailImapAccount.serializer(), cfg).toByteArray(StandardCharsets.UTF_8))
            AtomicFiles.write(encFile, bytes, durable = true)
        }
    }

    suspend fun fetchRecent(limit: Int = 12): EmailQueryResult = queryImap(searchQuery = null, limit = limit)

    suspend fun search(query: String, limit: Int = 12): EmailQueryResult = queryImap(searchQuery = query.trim(), limit = limit)

    private suspend fun queryImap(searchQuery: String?, limit: Int): EmailQueryResult = withContext(Dispatchers.IO) {
        val cfg = _account.value
        if (!cfg.isConfigured) {
            return@withContext EmailQueryResult(false, reason = "IMAP account not configured yet")
        }
        runCatching {
            val sf = SSLSocketFactory.getDefault() as SSLSocketFactory
            sf.createSocket(cfg.host, cfg.port).use { socket ->
                socket.soTimeout = 15_000
                val reader = BufferedReader(InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8))
                val writer = BufferedWriter(OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8))

                reader.readLine() // server greeting
                var tagSeq = 1
                fun send(cmd: String): List<String> {
                    val tag = "A${tagSeq++}"
                    writer.write("$tag $cmd\r\n")
                    writer.flush()
                    val lines = mutableListOf<String>()
                    while (true) {
                        val line = reader.readLine() ?: break
                        lines += line
                        if (line.startsWith("$tag ")) break
                    }
                    return lines
                }

                val safeEmail = cfg.email.replace("\"", "")
                val safePass = cfg.appPassword.replace("\"", "")
                val loginResp = send("LOGIN \"$safeEmail\" \"$safePass\"")
                if (loginResp.lastOrNull()?.contains("OK", ignoreCase = true) != true) {
                    return@runCatching EmailQueryResult(false, reason = "IMAP login failed (check email/App Password)")
                }

                send("SELECT INBOX")
                val searchCmd = if (searchQuery.isNullOrBlank()) {
                    "UID SEARCH ALL"
                } else {
                    val qSafe = searchQuery.replace("\"", "")
                    "UID SEARCH TEXT \"$qSafe\""
                }
                val searchLines = send(searchCmd)
                val uids = searchLines
                    .filter { it.startsWith("* SEARCH", ignoreCase = true) }
                    .flatMap { it.removePrefix("* SEARCH").trim().split(' ') }
                    .filter { it.all(Char::isDigit) && it.isNotEmpty() }
                    .takeLast(limit)
                    .reversed()

                val items = mutableListOf<EmailHeaderItem>()
                for (uid in uids) {
                    val fetchLines = send("UID FETCH $uid (BODY.PEEK[HEADER.FIELDS (SUBJECT FROM DATE)])")
                    val headerText = fetchLines.filterNot { it.startsWith("*") || it.startsWith("A") }.joinToString("\n")
                    val subject = extractHeader(headerText, "Subject").ifEmpty { "(No Subject)" }
                    val from = extractHeader(headerText, "From").ifEmpty { "Unknown" }
                    val date = extractHeader(headerText, "Date")
                    items += EmailHeaderItem(uid = uid, subject = subject, from = from, date = date)
                }
                runCatching { send("LOGOUT") }
                _emails.value = items
                EmailQueryResult(true, items = items)
            }
        }.getOrElse { e ->
            EmailQueryResult(false, reason = e.message ?: "IMAP connection error")
        }
    }

    suspend fun readMessage(uid: String): EmailDetailResult = withContext(Dispatchers.IO) {
        val cfg = _account.value
        if (!cfg.isConfigured) {
            return@withContext EmailDetailResult(false, reason = "IMAP account not configured")
        }
        runCatching {
            val sf = SSLSocketFactory.getDefault() as SSLSocketFactory
            sf.createSocket(cfg.host, cfg.port).use { socket ->
                socket.soTimeout = 15_000
                val reader = BufferedReader(InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8))
                val writer = BufferedWriter(OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8))
                reader.readLine()
                var tagSeq = 1
                fun send(cmd: String): List<String> {
                    val tag = "A${tagSeq++}"
                    writer.write("$tag $cmd\r\n")
                    writer.flush()
                    val lines = mutableListOf<String>()
                    while (true) {
                        val line = reader.readLine() ?: break
                        lines += line
                        if (line.startsWith("$tag ")) break
                    }
                    return lines
                }
                val safeEmail = cfg.email.replace("\"", "")
                val safePass = cfg.appPassword.replace("\"", "")
                val loginResp = send("LOGIN \"$safeEmail\" \"$safePass\"")
                if (loginResp.lastOrNull()?.contains("OK", ignoreCase = true) != true) {
                    return@runCatching EmailDetailResult(false, reason = "IMAP login failed")
                }
                send("SELECT INBOX")
                val hdrLines = send("UID FETCH $uid (BODY.PEEK[HEADER.FIELDS (SUBJECT FROM DATE)])")
                val hdr = hdrLines.filterNot { it.startsWith("*") || it.startsWith("A") }.joinToString("\n")
                val bodyLines = send("UID FETCH $uid (BODY.PEEK[TEXT])")
                val rawBody = bodyLines
                    .drop(1)
                    .takeWhile { !it.startsWith("A") && it.trim() != ")" }
                    .joinToString("\n")
                    .take(4000)
                runCatching { send("LOGOUT") }
                EmailDetailResult(
                    ok = true,
                    uid = uid,
                    subject = extractHeader(hdr, "Subject").ifEmpty { "(No Subject)" },
                    from = extractHeader(hdr, "From"),
                    date = extractHeader(hdr, "Date"),
                    body = stripHtmlTags(rawBody),
                )
            }
        }.getOrElse { e ->
            EmailDetailResult(false, reason = e.message ?: "IMAP read failed")
        }
    }

    private fun extractHeader(headers: String, key: String): String {
        val raw = headers.lines()
            .firstOrNull { it.startsWith("$key:", ignoreCase = true) }
            ?.substringAfter(':')
            ?.trim()
            .orEmpty()
        return decodeMimeWords(raw)
    }

    private fun decodeMimeWords(raw: String): String {
        val b64Rx = Regex("""=\?([^?]+)\?B\?([^?]+)\?=""", RegexOption.IGNORE_CASE)
        return b64Rx.replace(raw) { m ->
            runCatching { String(Base64.decode(m.groupValues[2], Base64.DEFAULT), StandardCharsets.UTF_8) }.getOrDefault(m.value)
        }
    }

    private fun stripHtmlTags(raw: String): String =
        raw.replace(Regex("""<style[\s\S]*?</style>""", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("""<script[\s\S]*?</script>""", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("""<[^>]+>"""), " ")
            .replace(Regex("""[ \t]{2,}"""), " ")
            .trim()
}

class AppEmailPort(private val manager: EmailConnectorManager) : EmailPort {
    override suspend fun listRecent(limit: Int): EmailQueryResult = manager.fetchRecent(limit)
    override suspend fun search(query: String, limit: Int): EmailQueryResult = manager.search(query, limit)
    override suspend fun readMessage(uid: String): EmailDetailResult = manager.readMessage(uid)
}
