package com.wangzan101.mika.ui.theme

import android.content.Context
import android.graphics.Typeface
import android.net.Uri
import android.provider.OpenableColumns
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import com.wangzan101.mika.R
import com.wangzan101.mika.settings.AppFont
import com.wangzan101.mika.settings.FeatureFlags
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** Manages bundled OFL geometric sans and user-imported `.ttf` / `.otf` custom fonts. */
object AppFonts {
    private const val DIR_NAME = "font"
    private const val FILE_NAME = "custom_font"
    private const val MAX_FONT_BYTES = 20L * 1024 * 1024

    fun customFontFile(context: Context): File = File(File(context.filesDir, DIR_NAME), FILE_NAME)

    fun hasCustomFont(context: Context): Boolean = customFontFile(context).let { it.isFile && it.length() > 0L }

    fun customFontDisplayName(context: Context): String? =
        FeatureFlags.get(context).customFontName().takeIf { !it.isNullOrBlank() }

    suspend fun importCustomFont(context: Context, uri: Uri): Boolean = withContext(Dispatchers.IO) {
        val dir = File(context.filesDir, DIR_NAME).apply { mkdirs() }
        val tmp = File(dir, "tmp_${System.nanoTime()}")
        try {
            val cr = context.contentResolver
            val displayName = cr.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            } ?: uri.lastPathSegment?.substringAfterLast('/') ?: "Custom Font"
            val copied = cr.openInputStream(uri)?.use { ins ->
                tmp.outputStream().use { out ->
                    val buf = ByteArray(8192)
                    var total = 0L
                    while (true) {
                        val n = ins.read(buf)
                        if (n < 0) break
                        total += n
                        if (total > MAX_FONT_BYTES) return@withContext false
                        out.write(buf, 0, n)
                    }
                    total
                }
            } ?: return@withContext false
            if (copied < 256L) return@withContext false
            // Validate font header & Android typeface parser before accepting.
            runCatching { Typeface.createFromFile(tmp) }.getOrNull() ?: return@withContext false
            val target = customFontFile(context)
            if (!tmp.renameTo(target)) {
                tmp.copyTo(target, overwrite = true)
                tmp.delete()
            }
            val flags = FeatureFlags.get(context)
            flags.setCustomFontName(displayName)
            flags.setCustomFontVersion(System.currentTimeMillis())
            flags.setAppFont(AppFont.Custom)
            true
        } catch (_: Exception) {
            false
        } finally {
            tmp.delete()
        }
    }

    fun clearCustomFont(context: Context) {
        runCatching { customFontFile(context).delete() }
        val flags = FeatureFlags.get(context)
        flags.setCustomFontName(null)
        flags.setCustomFontVersion(0L)
        if (flags.appFont() == AppFont.Custom) flags.setAppFont(AppFont.Device)
    }

    @OptIn(ExperimentalTextApi::class)
    fun fontFamily(context: Context, font: AppFont, customVersion: Long): FontFamily = when (font) {
        AppFont.Device -> FontFamily.Default
        AppFont.GoogleSans -> runCatching {
            FontFamily(
                Font(R.font.plus_jakarta_sans, FontWeight.Normal, variationSettings = FontVariation.Settings(FontVariation.weight(400))),
                Font(R.font.plus_jakarta_sans, FontWeight.Medium, variationSettings = FontVariation.Settings(FontVariation.weight(500))),
                Font(R.font.plus_jakarta_sans, FontWeight.SemiBold, variationSettings = FontVariation.Settings(FontVariation.weight(600))),
                Font(R.font.plus_jakarta_sans, FontWeight.Bold, variationSettings = FontVariation.Settings(FontVariation.weight(700))),
            )
        }.getOrDefault(FontFamily.SansSerif)
        AppFont.Custom -> {
            if (customVersion <= 0L) FontFamily.Default
            else runCatching {
                val file = customFontFile(context)
                if (!file.isFile) FontFamily.Default
                else FontFamily(Typeface.createFromFile(file))
            }.getOrDefault(FontFamily.Default)
        }
    }
}
