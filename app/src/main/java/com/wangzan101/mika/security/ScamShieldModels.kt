package com.wangzan101.mika.security

import kotlinx.serialization.Serializable

@Serializable
enum class ScamRiskLevel { Safe, Suspicious, High }

@Serializable
data class ScamAlertRecord(
    val id: String,
    val source: String,
    val risk: ScamRiskLevel,
    val reason: String,
    val snippet: String,
    val timestampMs: Long,
)

@Serializable
data class ScamShieldState(
    val enabled: Boolean = true,
    val scanClipboard: Boolean = true,
    val scanNotifications: Boolean = true,
    val alerts: List<ScamAlertRecord> = emptyList(),
)
