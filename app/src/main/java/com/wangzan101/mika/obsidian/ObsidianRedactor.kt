package com.wangzan101.mika.obsidian

/**
 * Redacts credentials, OAuth codes, OTPs, and payment card numbers before exporting
 * conversation/memory Markdown to an external unencrypted Obsidian vault folder.
 */
object ObsidianRedactor {
    private val TOKEN_PATTERNS = listOf(
        Regex("""\bsk-[A-Za-z0-9_-]{12,}\b"""),
        Regex("""\bAIza[A-Za-z0-9_-]{16,}\b"""),
        Regex("""\b(?:ghp|gho|ghu|ghs)_[A-Za-z0-9]{16,}\b"""),
        Regex("""\bgithub_pat_[A-Za-z0-9_]{16,}\b"""),
        Regex("""\bxox[baprs]-[A-Za-z0-9-]{12,}\b"""),
        Regex("""\bBearer\s+[A-Za-z0-9._-]{12,}""", RegexOption.IGNORE_CASE),
        Regex("""4/[A-Za-z0-9_-]{15,}"""),
    )

    private val SECRET_ASSIGNMENT = Regex(
        """(?i)\b(password|passcode|kata sandi|pin|secret|api[_ -]?key|token)\s*[:=]\s*\S+""",
    )
    private val OTP_PATTERN = Regex(
        """(?i)\b(otp|verification code|kode verifikasi|kode otp)\b([^\d\r\n]{0,16})\b\d{4,8}\b""",
    )
    private val CARD_PATTERN = Regex("""\b(?:\d{4}[- ]?){3}\d{4}\b""")

    private const val REDACTED = "[REDACTED]"

    fun redact(text: String, enabled: Boolean): String {
        if (!enabled || text.isEmpty()) return text
        var out = text
        for (p in TOKEN_PATTERNS) {
            out = p.replace(out, REDACTED)
        }
        out = SECRET_ASSIGNMENT.replace(out) { m -> "${m.groupValues[1]}=$REDACTED" }
        out = OTP_PATTERN.replace(out) { m -> "${m.groupValues[1]}${m.groupValues[2]}$REDACTED" }
        out = CARD_PATTERN.replace(out, "[REDACTED-CARD]")
        return out
    }
}
