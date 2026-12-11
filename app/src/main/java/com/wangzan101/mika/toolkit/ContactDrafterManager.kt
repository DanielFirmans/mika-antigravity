package com.wangzan101.mika.toolkit

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.ContactsContract
import androidx.core.content.ContextCompat
import com.wangzan101.mika.MikaApp
import com.wangzan101.mika.core.model.Author
import com.wangzan101.mika.core.model.Message
import com.wangzan101.mika.core.model.ModelRole
import com.wangzan101.mika.core.model.Part
import com.wangzan101.mika.core.model.Role
import com.wangzan101.mika.settings.ProviderStore
import com.wangzan101.mika.settings.modelFor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.URLEncoder

data class ContactEntry(
    val id: String,
    val name: String,
    val phone: String,
)

/**
 * Smart Contact Drafter: searches phone contacts, prepares AI-polished or template messages,
 * shows 1-tap confirmation, and opens WhatsApp, Telegram, or SMS directly.
 */
class ContactDrafterManager(private val app: MikaApp) {
    fun hasContactsPermission(context: Context = app): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED

    suspend fun searchContacts(query: String, limit: Int = 25): List<ContactEntry> = withContext(Dispatchers.IO) {
        if (!hasContactsPermission()) return@withContext emptyList()
        val out = LinkedHashMap<String, ContactEntry>()
        val q = query.trim()
        val sel = if (q.isNotEmpty()) "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} LIKE ?" else null
        val args = if (q.isNotEmpty()) arrayOf("%$q%") else null

        runCatching {
            app.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                arrayOf(
                    ContactsContract.CommonDataKinds.Phone.CONTACT_ID,
                    ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                    ContactsContract.CommonDataKinds.Phone.NUMBER,
                ),
                sel,
                args,
                "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} ASC",
            )?.use { c ->
                while (c.moveToNext() && out.size < limit) {
                    val id = c.getString(0) ?: continue
                    val name = c.getString(1)?.trim().orEmpty()
                    val num = c.getString(2)?.replace(Regex("""[\s\-()]"""), "").orEmpty()
                    if (name.isNotEmpty() && num.isNotEmpty() && num !in out) {
                        out[num] = ContactEntry(id, name, num)
                    }
                }
            }
        }
        out.values.toList()
    }

    suspend fun polishMessage(recipientName: String, rawIdea: String): String = withContext(Dispatchers.IO) {
        val idea = rawIdea.trim()
        if (idea.isEmpty()) return@withContext ""
        val model = runCatching {
            val ps = ProviderStore.get(app)
            ps.modelFor(ModelRole.Light) ?: ps.modelFor(ModelRole.Main)
        }.getOrNull() ?: app.localAi.buildOfflineFallbackModel() ?: return@withContext idea

        runCatching {
            val sys = "You are a helpful personal secretary. Turn the user's brief intent into a polite, natural message addressed to $recipientName in the same language. Return only the ready-to-send message."
            val reply = model.complete(sys, listOf(Message(Role.User, listOf(Part.Text(idea)), Author.User)), emptyList())
            reply.parts.filterIsInstance<Part.Text>().joinToString("\n") { it.text }.trim().ifEmpty { idea }
        }.getOrDefault(idea)
    }

    fun normalizePhoneForWhatsApp(raw: String): String {
        val digits = raw.filter { it.isDigit() || it == '+' }.removePrefix("+")
        return if (digits.startsWith("0")) "62${digits.drop(1)}" else digits
    }

    fun openWhatsApp(context: Context, phone: String, message: String): Boolean {
        val waNum = normalizePhoneForWhatsApp(phone)
        val enc = URLEncoder.encode(message, "UTF-8")
        val uri = Uri.parse("https://wa.me/$waNum?text=$enc")
        return runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            true
        }.getOrDefault(false)
    }

    fun openTelegram(context: Context, phone: String, message: String): Boolean {
        val intl = normalizePhoneForWhatsApp(phone)
        val enc = URLEncoder.encode(message, "UTF-8")
        val uri = Uri.parse("https://t.me/+$intl?text=$enc")
        return runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            true
        }.getOrDefault(false)
    }

    fun openSms(context: Context, phone: String, message: String): Boolean {
        val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:$phone")).apply {
            putExtra("sms_body", message)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching { context.startActivity(intent); true }.getOrDefault(false)
    }
}
