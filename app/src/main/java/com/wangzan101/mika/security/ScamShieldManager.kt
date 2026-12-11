package com.wangzan101.mika.security

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.wangzan101.mika.MikaApp
import com.wangzan101.mika.R
import com.wangzan101.mika.core.workspace.AtomicFiles
import com.wangzan101.mika.ui.MainActivity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.Json
import java.io.File
import java.util.Locale
import java.util.UUID

object ScamShieldAnalyzer {
    private val URL_RX = Regex("""https?://[^\s<>"')]+""", RegexOption.IGNORE_CASE)
    private val IP_HOST_RX = Regex("""^https?://\d{1,3}(?:\.\d{1,3}){3}""")
    private val SUSPICIOUS_TLD = setOf("xyz", "top", "buzz", "click", "site", "online", "icu", "vip", "monster", "cfd", "shop")
    private val SHORTENERS = setOf("bit.ly", "tinyurl.com", "s.id", "t.co", "cutt.ly", "rb.gy", "is.gd")

    private val APK_BAIT_WORDS = listOf(
        "undangan", "pernikahan", "resi", "paket", "kurir", "tilang", "surat", "tagihan", "bpjs", "pajak", "foto", "lihat",
    )
    private val PHISH_WORDS = listOf(
        "otp", "pin", "cvv", "blokir", "rekening", "tarif", "transfer", "hadiah", "menang", "verifikasi", "darurat", "urgent",
    )

    fun inspect(rawText: String): Pair<ScamRiskLevel, String>? {
        val text = rawText.trim()
        if (text.length < 4) return null
        val lower = text.lowercase(Locale.ROOT)

        // 1. Classic Indonesian APK bait scam (undangan/resi/tilang + .apk)
        val hasApk = Regex("""\S+\.apk\b""", RegexOption.IGNORE_CASE).containsMatchIn(lower)
        if (hasApk && APK_BAIT_WORDS.any { it in lower }) {
            return ScamRiskLevel.High to "Peringatan: File .apk mencurigakan dengan pola undangan/resi/surat palsu!"
        }
        if (hasApk) {
            return ScamRiskLevel.Suspicious to "Waspada: File installer .apk dari pesan/clipboard tidak dikenal."
        }

        // 2. Analyze URLs inside text
        val urls = URL_RX.findAll(text).map { it.value }.toList()
        for (url in urls) {
            val uLower = url.lowercase(Locale.ROOT)
            if ("xn--" in uLower) {
                return ScamRiskLevel.High to "Peringatan Phishing: Domain Punycode (karakter tiruan) terdeteksi!"
            }
            if (IP_HOST_RX.containsMatchIn(uLower)) {
                return ScamRiskLevel.High to "Peringatan: Tautan langsung mengarah ke alamat IP mentah."
            }
            val host = uLower.removePrefix("https://").removePrefix("http://").substringBefore('/').substringBefore('?').substringBefore(':')
            val tld = host.substringAfterLast('.', "")
            val hasPhishContext = PHISH_WORDS.any { it in lower }

            if (tld in SUSPICIOUS_TLD && hasPhishContext) {
                return ScamRiskLevel.High to "Peringatan Phishing: Domain .$tld berkombinasi dengan kata bank/OTP/tarif."
            }
            if (host in SHORTENERS && hasPhishContext) {
                return ScamRiskLevel.Suspicious to "Waspada: Tautan singkat ($host) dengan konteks OTP/blokir/hadiah."
            }
            if (tld in SUSPICIOUS_TLD) {
                return ScamRiskLevel.Suspicious to "Waspada: Domain .$tld sering dipakai tautan penipuan."
            }
        }
        return null
    }
}

/**
 * Local-only Anti-Scam & Phishing Link Shield (with user ON/OFF toggle) protecting Clipboard & Notifications.
 */
class ScamShieldManager(private val app: MikaApp) {
    private val file = File(File(app.filesDir, "security"), "scam-shield.json")
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val lock = Any()
    private val _state = MutableStateFlow(load())
    val state: StateFlow<ScamShieldState> = _state.asStateFlow()

    private fun load(): ScamShieldState {
        if (!file.isFile) return ScamShieldState()
        return runCatching {
            json.decodeFromString(ScamShieldState.serializer(), file.readText())
        }.getOrDefault(ScamShieldState())
    }

    private fun update(transform: (ScamShieldState) -> ScamShieldState) {
        synchronized(lock) {
            val next = transform(_state.value)
            _state.value = next
            runCatching {
                file.parentFile?.mkdirs()
                AtomicFiles.write(file, json.encodeToString(ScamShieldState.serializer(), next), durable = false)
            }
        }
    }

    fun setEnabled(enabled: Boolean) = update { it.copy(enabled = enabled) }
    fun setScanClipboard(enabled: Boolean) = update { it.copy(scanClipboard = enabled) }
    fun setScanNotifications(enabled: Boolean) = update { it.copy(scanNotifications = enabled) }
    fun clearAlerts() = update { it.copy(alerts = emptyList()) }

    fun inspectIncoming(source: String, text: String, notifyUser: Boolean = true): ScamAlertRecord? {
        val cur = _state.value
        if (!cur.enabled) return null
        if (source.equals("Clipboard", true) && !cur.scanClipboard) return null
        if (!source.equals("Clipboard", true) && !source.equals("Manual", true) && !cur.scanNotifications) return null

        val hit = ScamShieldAnalyzer.inspect(text) ?: return null
        val rec = ScamAlertRecord(
            id = "sc_${UUID.randomUUID().toString().replace("-", "").take(8)}",
            source = source.take(40),
            risk = hit.first,
            reason = hit.second,
            snippet = text.trim().take(180),
            timestampMs = System.currentTimeMillis(),
        )
        val duplicateRecent = cur.alerts.firstOrNull()?.let { prev ->
            prev.snippet == rec.snippet && (rec.timestampMs - prev.timestampMs) < 15_000L
        } ?: false
        if (!duplicateRecent) {
            update { it.copy(alerts = (listOf(rec) + it.alerts).take(50)) }
            if (notifyUser) postWarningNotification(rec)
        }
        return rec
    }

    private fun postWarningNotification(rec: ScamAlertRecord) {
        val nm = app.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val chId = "mika_scam_shield"
        if (nm.getNotificationChannel(chId) == null) {
            nm.createNotificationChannel(
                NotificationChannel(chId, "Anti-Scam Shield", NotificationManager.IMPORTANCE_HIGH),
            )
        }
        val pi = PendingIntent.getActivity(
            app,
            4510,
            Intent(app, MainActivity::class.java).apply {
                putExtra(MainActivity.EXTRA_OPEN_SCAM_SHIELD, true)
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notif = NotificationCompat.Builder(app, chId)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("${rec.risk.name.uppercase(Locale.ROOT)} • Anti-Scam Shield (${rec.source})")
            .setContentText(rec.reason)
            .setStyle(NotificationCompat.BigTextStyle().bigText("${rec.reason}\n${rec.snippet}"))
            .setContentIntent(pi)
            .setAutoCancel(true)
            .build()
        runCatching { nm.notify(rec.id.hashCode(), notif) }
    }
}
