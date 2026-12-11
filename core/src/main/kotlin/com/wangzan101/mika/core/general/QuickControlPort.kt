package com.wangzan101.mika.core.general

/** Host bridge for sub-second instant hardware/system controls. */
interface QuickControlPort {
    suspend fun setTorch(enabled: Boolean): QuickControlResult
    suspend fun setDnd(enabled: Boolean): QuickControlResult
    suspend fun setVolumePercent(stream: String, percent: Int): QuickControlResult
    suspend fun setBrightnessPercent(percent: Int): QuickControlResult
    suspend fun mediaAction(action: String): QuickControlResult
    suspend fun status(): QuickControlResult
}

data class QuickControlResult(
    val ok: Boolean,
    val detail: String,
)
