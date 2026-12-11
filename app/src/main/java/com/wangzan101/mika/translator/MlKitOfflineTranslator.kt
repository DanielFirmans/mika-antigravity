package com.wangzan101.mika.translator

import com.google.android.gms.tasks.Task
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.nl.languageid.LanguageIdentification
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.TranslatorOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Ultra-fast (~0.3-0.6s) completely offline neural translation powered by ML Kit On-Device Translate.
 * Downloads compact ~30MB language packs on demand when first used for a language pair.
 */
object MlKitOfflineTranslator {
    fun mapLanguageCode(languageNameOrTag: String): String {
        val raw = languageNameOrTag.trim().lowercase(Locale.ROOT)
        return when {
            raw.startsWith("indones") || raw == "id" -> TranslateLanguage.INDONESIAN
            raw.startsWith("engl") || raw == "en" -> TranslateLanguage.ENGLISH
            raw.startsWith("japan") || raw == "ja" -> TranslateLanguage.JAPANESE
            raw.startsWith("chin") || raw == "zh" -> TranslateLanguage.CHINESE
            raw.startsWith("kor") || raw == "ko" -> TranslateLanguage.KOREAN
            raw.startsWith("malay") || raw == "ms" -> TranslateLanguage.MALAY
            raw.startsWith("arab") || raw == "ar" -> TranslateLanguage.ARABIC
            raw.startsWith("span") || raw == "es" -> TranslateLanguage.SPANISH
            raw.startsWith("fren") || raw == "fr" -> TranslateLanguage.FRENCH
            raw.startsWith("germ") || raw == "de" -> TranslateLanguage.GERMAN
            raw.startsWith("thai") || raw == "th" -> TranslateLanguage.THAI
            raw.startsWith("viet") || raw == "vi" -> TranslateLanguage.VIETNAMESE
            raw.startsWith("portug") || raw == "pt" -> TranslateLanguage.PORTUGUESE
            raw.startsWith("russ") || raw == "ru" -> TranslateLanguage.RUSSIAN
            raw.startsWith("turk") || raw == "tr" -> TranslateLanguage.TURKISH
            else -> TranslateLanguage.fromLanguageTag(raw) ?: TranslateLanguage.INDONESIAN
        }
    }

    suspend fun translateBatch(
        lines: List<String>,
        targetLanguageName: String,
    ): List<String> = withContext(Dispatchers.IO) {
        if (lines.isEmpty()) return@withContext emptyList()
        val targetTag = mapLanguageCode(targetLanguageName)
        val sample = lines.take(4).joinToString(" ").take(240)
        val langIdClient = LanguageIdentification.getClient()
        val detectedTag = try {
            val tag = langIdClient.identifyLanguage(sample).awaitResult()
            if (tag == "und" || tag.isBlank()) TranslateLanguage.ENGLISH
            else TranslateLanguage.fromLanguageTag(tag) ?: TranslateLanguage.ENGLISH
        } catch (_: Throwable) {
            TranslateLanguage.ENGLISH
        } finally {
            runCatching { langIdClient.close() }
        }

        val sourceTag = if (detectedTag == targetTag) {
            if (targetTag == TranslateLanguage.ENGLISH) TranslateLanguage.INDONESIAN else TranslateLanguage.ENGLISH
        } else detectedTag

        val options = TranslatorOptions.Builder()
            .setSourceLanguage(sourceTag)
            .setTargetLanguage(targetTag)
            .build()
        val translator = Translation.getClient(options)
        try {
            translator.downloadModelIfNeeded(DownloadConditions.Builder().build()).awaitResult()
            lines.map { line ->
                runCatching { translator.translate(line).awaitResult() }.getOrDefault(line)
            }
        } finally {
            runCatching { translator.close() }
        }
    }

    private suspend fun <T> Task<T>.awaitResult(): T = suspendCancellableCoroutine { cont ->
        addOnSuccessListener { value ->
            if (cont.isActive) cont.resume(value)
        }
        addOnFailureListener { exc ->
            if (cont.isActive) cont.resumeWithException(exc)
        }
        addOnCanceledListener {
            cont.cancel()
        }
    }
}
