package com.wangzan101.mika.vault

import com.wangzan101.mika.core.workspace.AtomicFiles
import com.wangzan101.mika.settings.KeyCipher
import com.wangzan101.mika.settings.KeystoreKeyCipher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.File
import java.nio.charset.StandardCharsets
import java.util.UUID

/**
 * Private Biometric Vault: encrypted on disk using hardware-backed [KeystoreKeyCipher] AES-256-GCM.
 * STRICT PRIVACY INVARIANT: ZERO exposure to AI tools, prompts, memory, cloud providers, or Obsidian sync.
 * Plaintext secrets exist in memory ONLY while unlocked and are wiped on [lock].
 */
class BiometricVaultManager(
    vaultDir: File,
    private val cipher: KeyCipher = KeystoreKeyCipher(KEY_ALIAS),
) {
    private val encFile = File(vaultDir, "vault.bin")
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val lockObj = Any()

    private val _unlocked = MutableStateFlow(false)
    val unlocked: StateFlow<Boolean> = _unlocked.asStateFlow()

    private val _entries = MutableStateFlow<List<VaultEntry>>(emptyList())
    val entries: StateFlow<List<VaultEntry>> = _entries.asStateFlow()

    fun unlockAfterBiometricAuth() {
        synchronized(lockObj) {
            val loaded = if (!encFile.isFile) {
                emptyList()
            } else {
                runCatching {
                    val plain = String(cipher.decrypt(encFile.readBytes()), StandardCharsets.UTF_8)
                    json.decodeFromString(ListSerializer(VaultEntry.serializer()), plain)
                }.getOrDefault(emptyList())
            }
            _entries.value = loaded
            _unlocked.value = true
        }
    }

    fun lock() {
        synchronized(lockObj) {
            _entries.value = emptyList()
            _unlocked.value = false
        }
    }

    fun upsert(entry: VaultEntry) {
        synchronized(lockObj) {
            if (!_unlocked.value) return
            val stamped = if (entry.id.isBlank()) {
                entry.copy(
                    id = "v_${UUID.randomUUID().toString().replace("-", "").take(8)}",
                    updatedAtMs = System.currentTimeMillis(),
                )
            } else {
                entry.copy(updatedAtMs = System.currentTimeMillis())
            }
            val exists = _entries.value.any { it.id == stamped.id }
            val next = if (exists) _entries.value.map { if (it.id == stamped.id) stamped else it }
            else listOf(stamped) + _entries.value
            persistLocked(next)
        }
    }

    fun delete(id: String) {
        synchronized(lockObj) {
            if (!_unlocked.value) return
            persistLocked(_entries.value.filterNot { it.id == id })
        }
    }

    private fun persistLocked(next: List<VaultEntry>) {
        _entries.value = next
        runCatching {
            encFile.parentFile?.mkdirs()
            val payload = json.encodeToString(ListSerializer(VaultEntry.serializer()), next).toByteArray(StandardCharsets.UTF_8)
            val encrypted = cipher.encrypt(payload)
            AtomicFiles.write(encFile, encrypted, durable = true)
        }
    }

    companion object {
        const val KEY_ALIAS = "mika-biometric-vault"
    }
}
