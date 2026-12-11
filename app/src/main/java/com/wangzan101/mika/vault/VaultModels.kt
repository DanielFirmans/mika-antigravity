package com.wangzan101.mika.vault

import kotlinx.serialization.Serializable

@Serializable
enum class VaultCategory { Password, CardPin, Note }

@Serializable
data class VaultEntry(
    val id: String,
    val title: String,
    val category: VaultCategory = VaultCategory.Note,
    val secret: String,
    val notes: String = "",
    val updatedAtMs: Long = 0L,
)
