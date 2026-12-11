package com.wangzan101.mika.translator

import kotlinx.serialization.Serializable

@Serializable
enum class TranslateEngineMode {
    MlKitOffline,
    CloudFast,
    LocalAi,
}

@Serializable
enum class TranslateOverlayStyle {
    FloatingPanel,
    CompactBadges,
}

@Serializable
data class TranslateConfig(
    val engineMode: TranslateEngineMode = TranslateEngineMode.CloudFast,
    val targetLanguage: String = "Indonesian",
    val autoFallbackToLocal: Boolean = true,
    val overlayStyle: TranslateOverlayStyle = TranslateOverlayStyle.FloatingPanel,
)

data class TranslatedSegment(
    val original: String,
    val translated: String,
    val box: List<Int> = emptyList(),
)

data class TranslateSessionUi(
    val overlayVisible: Boolean = false,
    val scanning: Boolean = false,
    val sourceAppLabel: String? = null,
    val engineUsed: TranslateEngineMode? = null,
    val elapsedMs: Long = 0L,
    val segments: List<TranslatedSegment> = emptyList(),
    val error: String? = null,
)
