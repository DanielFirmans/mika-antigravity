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
enum class TranslateDisplayMode {
    LiveAuto,
    FullScreenInPlace,
    AreaSelect,
    FixedRegionLive,
    ComicManga,
    FloatingPanel,
}

@Serializable
data class NormalizedRect(
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int,
) {
    val width: Int get() = (right - left).coerceAtLeast(0)
    val height: Int get() = (bottom - top).coerceAtLeast(0)
}

@Serializable
data class TranslateConfig(
    val engineMode: TranslateEngineMode = TranslateEngineMode.CloudFast,
    val targetLanguage: String = "Indonesian",
    val autoFallbackToLocal: Boolean = true,
    val overlayStyle: TranslateOverlayStyle = TranslateOverlayStyle.FloatingPanel,
    val displayMode: TranslateDisplayMode = TranslateDisplayMode.FullScreenInPlace,
    val fixedRegion: NormalizedRect? = null,
    val overlayOpacity: Float = 0.92f,
    val liveDebounceMs: Long = 650L,
)

data class TranslatedSegment(
    val original: String,
    val translated: String,
    val box: List<Int> = emptyList(),
    val bgColorArgb: Long = 0xE6141418L,
    val textColorArgb: Long = 0xFFFFFFFFL,
    val isBubble: Boolean = false,
)

data class TranslateSessionUi(
    val overlayVisible: Boolean = false,
    val scanning: Boolean = false,
    val liveActive: Boolean = false,
    val selectingArea: Boolean = false,
    val inPlaceHidden: Boolean = false,
    val activeRegion: NormalizedRect? = null,
    val sourceAppLabel: String? = null,
    val engineUsed: TranslateEngineMode? = null,
    val elapsedMs: Long = 0L,
    val segments: List<TranslatedSegment> = emptyList(),
    val error: String? = null,
)
