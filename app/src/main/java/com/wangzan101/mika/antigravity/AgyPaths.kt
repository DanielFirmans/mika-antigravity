package com.wangzan101.mika.antigravity

import com.wangzan101.mika.cap.sandbox.SandboxDirs
import java.io.File
import java.net.URLDecoder
import java.security.MessageDigest

/** Host and sandbox paths used by the bundled official Antigravity CLI (`agy`). */
object AgyPaths {
    const val SANDBOX_BIN = "/root/.local/bin/agy"
    const val SANDBOX_TOKEN = "/root/.gemini/antigravity-cli/antigravity-oauth-token"
    const val SANDBOX_SESSIONS_ROOT = "/root/.mika-agy"
    const val SANDBOX_PATH = "/root/.local/bin:/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin"
    const val INSTALLER_URL = "https://antigravity.google/cli/install.sh"

    private val SAFE_KEY = Regex("^[A-Za-z0-9_-]{1,48}$")
    private val CODE_PARAM = Regex("""[?&]code=([^&\s]+)""")
    private val RAW_AUTH_CODE = Regex("""4/[A-Za-z0-9_-]{15,}""")

    fun hostBinary(dirs: SandboxDirs): File = File(dirs.home, ".local/bin/agy")

    fun hostToken(dirs: SandboxDirs): File = File(dirs.home, ".gemini/antigravity-cli/antigravity-oauth-token")

    fun hostSessionDir(dirs: SandboxDirs, sessionKey: String): File =
        File(dirs.home, ".mika-agy/${safeSessionKey(sessionKey)}")

    fun sandboxSessionDir(sessionKey: String): String =
        "$SANDBOX_SESSIONS_ROOT/${safeSessionKey(sessionKey)}"

    fun isBinaryInstalled(dirs: SandboxDirs): Boolean {
        val bin = hostBinary(dirs)
        return bin.isFile && bin.length() > 1_000_000L
    }

    fun hasOAuthToken(dirs: SandboxDirs): Boolean {
        val token = hostToken(dirs)
        return token.isFile && token.length() > 10L
    }

    fun safeSessionKey(raw: String): String {
        val clean = raw.trim()
        if (SAFE_KEY.matches(clean)) return clean
        val digest = MessageDigest.getInstance("SHA-256").digest(clean.toByteArray(Charsets.UTF_8))
        return "s-" + digest.joinToString("") { "%02x".format(it) }.take(24)
    }

    /**
     * Extracts a Google OAuth authorization code (`4/...`) from either a pasted code
     * or a pasted `http://localhost:.../?code=4%2F...` callback URL.
     */
    fun extractOAuthCode(raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        CODE_PARAM.find(trimmed)?.groupValues?.getOrNull(1)?.let { encoded ->
            val decoded = runCatching { URLDecoder.decode(encoded, "UTF-8") }.getOrDefault(encoded).trim()
            if (decoded.isNotEmpty()) return decoded
        }
        RAW_AUTH_CODE.find(trimmed)?.value?.let { return it }
        val decodedFull = runCatching { URLDecoder.decode(trimmed, "UTF-8") }.getOrDefault(trimmed)
        RAW_AUTH_CODE.find(decodedFull)?.value?.let { return it }
        return if (!trimmed.contains("://") && !trimmed.contains(' ') && trimmed.length >= 16) trimmed else null
    }
}
