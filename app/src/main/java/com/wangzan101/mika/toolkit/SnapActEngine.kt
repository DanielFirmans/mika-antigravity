package com.wangzan101.mika.toolkit

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import com.google.zxing.BinaryBitmap
import com.google.zxing.MultiFormatReader
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.wangzan101.mika.MikaApp
import com.wangzan101.mika.cap.phone.a11y.PhoneOcr
import com.wangzan101.mika.finance.CurrencyCatalog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

enum class SnapEntityKind {
    QrBarcode,
    TrackingNumber,
    PriceCurrency,
    DateTime,
    UrlLink,
    PhoneNumber,
    EmailAddress,
}

data class SnapEntity(
    val kind: SnapEntityKind,
    val rawValue: String,
    val displayTitle: String,
    val actionHint: String,
    val extraValue: String? = null,
)

/**
 * "Snap & Act" ala Circle-to-Search: inspects screen OCR text, picked images, or pasted snippets
 * to turn Indonesian courier tracking numbers, foreign prices, dates/times, URLs, emails, and phone
 * numbers into 1-tap assistant actions.
 */
class SnapActEngine(private val app: MikaApp) {
    fun analyzeText(text: String): List<SnapEntity> =
        parseEntities(text, app.finance.state.value.fxRatesToIdr)

    suspend fun extractTextFromImageUri(context: Context, uri: Uri): String = withContext(Dispatchers.IO) {
        val raw = runCatching { context.contentResolver.openInputStream(uri)?.use { it.readBytes() } }.getOrNull() ?: return@withContext ""
        val bmp = BitmapFactory.decodeByteArray(raw, 0, raw.size) ?: return@withContext ""
        val qrText = decodeQrOrBarcode(bmp)
        val lines = runCatching { PhoneOcr.read(bmp.copy(Bitmap.Config.ARGB_8888, false)) }.getOrDefault(emptyList())
        if (!bmp.isRecycled) bmp.recycle()
        val ocr = lines.joinToString("\n") { it.text }
        if (!qrText.isNullOrBlank()) "[QR/BARCODE] $qrText\n$ocr".trim() else ocr
    }

    companion object {
        fun decodeQrOrBarcode(bitmap: Bitmap): String? = runCatching {
            val w = bitmap.width
            val h = bitmap.height
            if (w <= 0 || h <= 0) return null
            val pixels = IntArray(w * h)
            bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
            val source = RGBLuminanceSource(w, h, pixels)
            val binBitmap = BinaryBitmap(HybridBinarizer(source))
            MultiFormatReader().decode(binBitmap)?.text?.trim()?.takeIf { it.isNotEmpty() }
        }.getOrNull()

        fun parseEntities(text: String, fxRates: Map<String, Double> = emptyMap()): List<SnapEntity> {
            val out = mutableListOf<SnapEntity>()

            // 0. Explicit QR/Barcode tags if present
            Regex("""\[QR/BARCODE]\s*(.+)""").findAll(text).forEach { m ->
                val payload = m.groupValues[1].trim()
                out += SnapEntity(
                    kind = SnapEntityKind.QrBarcode,
                    rawValue = payload,
                    displayTitle = "QR/Barcode: $payload",
                    actionHint = if (payload.startsWith("http", true)) "Buka / Download" else "Salin / Tanya Mika",
                )
            }

            // 1. URLs
            val urlRx = Regex("""https?://[^\s<>"')]+""", RegexOption.IGNORE_CASE)
            for (m in urlRx.findAll(text)) {
                val url = m.value.trimEnd('.', ',', ';')
                out += SnapEntity(
                    kind = SnapEntityKind.UrlLink,
                    rawValue = url,
                    displayTitle = url,
                    actionHint = if (url.contains("tiktok", ignoreCase = true) || url.endsWith(".apk", true) || url.endsWith(".pdf", true)) {
                        "Download via Prism"
                    } else "Buka Link / Download",
                )
            }

            // 2. Foreign prices & IDR conversion ($99, USD 45, SGD 20, ¥1500, RM 120, €50)
            val fxRx = Regex("""\b(USD|SGD|MYR|EUR|GBP|JPY|CNY|AUD|KRW|THB|HKD|SAR|\$|S\$|RM|€|£|¥)\s*([0-9][0-9.,]*)""", RegexOption.IGNORE_CASE)
            for (m in fxRx.findAll(text)) {
                val tok = m.groupValues[1].uppercase(Locale.ROOT)
                val amt = m.groupValues[2].replace(",", "").toDoubleOrNull() ?: continue
                val code = when (tok) {
                    "$" -> "USD"
                    "S$" -> "SGD"
                    "RM" -> "MYR"
                    "€" -> "EUR"
                    "£" -> "GBP"
                    "¥" -> "JPY"
                    else -> tok
                }
                val inIdr = CurrencyCatalog.convert(amt, code, "IDR", fxRates)
                out += SnapEntity(
                    kind = SnapEntityKind.PriceCurrency,
                    rawValue = m.value,
                    displayTitle = "${m.value} -> ${CurrencyCatalog.format(inIdr, "IDR")}",
                    actionHint = "Catat di Finance",
                    extraValue = inIdr.toLong().toString(),
                )
            }

            // 3. Courier tracking numbers (Indonesian couriers: JNE, J&T JD/JP, SiCepat, AnterAja, SPXID, Pos)
            val trackRx = Regex("""\b(SPXID[0-9A-Z]{8,14}|JP[0-9]{10,14}|JD[0-9]{10,14}|JT[0-9]{10,14}|00[0-9]{10,14}|[0-9]{12,16})\b""")
            for (m in trackRx.findAll(text)) {
                val code = m.value
                val courier = when {
                    code.startsWith("SPX") -> "Shopee Xpress"
                    code.startsWith("JP") || code.startsWith("JD") || code.startsWith("JT") -> "J&T Express"
                    code.startsWith("00") -> "SiCepat / AnterAja"
                    else -> "Resi Ekspedisi"
                }
                out += SnapEntity(
                    kind = SnapEntityKind.TrackingNumber,
                    rawValue = code,
                    displayTitle = "$courier: $code",
                    actionHint = "Lacak Paket di Browser",
                    extraValue = "https://cekresi.com/?noresi=$code",
                )
            }

            // 4. Emails
            val mailRx = Regex("""\b[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}\b""")
            for (m in mailRx.findAll(text)) {
                out += SnapEntity(
                    kind = SnapEntityKind.EmailAddress,
                    rawValue = m.value,
                    displayTitle = m.value,
                    actionHint = "Cari di Email / Salin",
                )
            }

            // 5. Phone / WhatsApp numbers (+628..., 08...)
            val phoneRx = Regex("""(?:\+62|08)[0-9\-\s]{8,15}""")
            for (m in phoneRx.findAll(text)) {
                val clean = m.value.replace(Regex("""[\s-]"""), "")
                if (clean.length in 10..15) {
                    out += SnapEntity(
                        kind = SnapEntityKind.PhoneNumber,
                        rawValue = clean,
                        displayTitle = clean,
                        actionHint = "Kirim WA / Hubungi",
                    )
                }
            }

            // 6. Dates & Times
            val timeRx = Regex("""\b(?:jam|pukul)?\s*([01]?\d|2[0-3])[:.]([0-5]\d)\b""", RegexOption.IGNORE_CASE)
            for (m in timeRx.findAll(text)) {
                out += SnapEntity(
                    kind = SnapEntityKind.DateTime,
                    rawValue = m.value.trim(),
                    displayTitle = "Waktu: ${m.groupValues[1].padStart(2, '0')}:${m.groupValues[2]}",
                    actionHint = "Buat Pengingat",
                )
            }

            return out.distinctBy { it.kind to it.rawValue }
        }
    }
}
