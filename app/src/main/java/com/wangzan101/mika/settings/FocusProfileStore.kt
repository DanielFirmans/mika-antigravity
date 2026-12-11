package com.wangzan101.mika.settings

import com.wangzan101.mika.core.workspace.AtomicFiles
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID

/** Preset answer style options for quick switching inside the drawer focus menu. */
@Serializable
enum class AnswerStylePreset {
    Balanced,
    FastConcise,
    LongDetailed,
    StepByStep,
    Custom;

    fun directive(): String = when (this) {
        Balanced -> ""
        FastConcise -> "Keep replies concise, direct, and fast to scan with bullet points."
        LongDetailed -> "Provide comprehensive, thorough, well-structured explanations with examples."
        StepByStep -> "Explain concepts step by step with clear reasoning and actionable breakdowns."
        Custom -> ""
    }
}

/** Named focus/context profile (e.g. Work, Private, Study) with customizable answer style. */
@Serializable
data class FocusProfile(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val stylePreset: AnswerStylePreset = AnswerStylePreset.Balanced,
    val customInstructions: String = "",
    val builtIn: Boolean = false,
) {
    /** Builds the prompt directive block for the active focus profile, or empty string if trivial. */
    fun promptBlock(): String {
        val parts = buildList {
            val presetLine = stylePreset.directive()
            if (presetLine.isNotBlank()) add(presetLine)
            val custom = customInstructions.trim()
            if (custom.isNotEmpty()) add(custom)
        }
        if (parts.isEmpty()) return ""
        val body = parts.joinToString("\n")
        return "<focus_mode name=\"${name.replace("\"", "'")}\">\n$body\n</focus_mode>"
    }
}

@Serializable
private data class FocusProfilesFile(
    val version: Int = 1,
    val profiles: List<FocusProfile> = emptyList(),
    val activeId: String = FocusProfileStore.DEFAULT_WORK_ID,
)

/** Stores focus profiles and the active focus mode in `files/settings/focus-profiles.json`. */
class FocusProfileStore(private val dir: File) {
    private val file = File(dir, "focus-profiles.json")
    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
        coerceInputValues = true
    }

    private val _profiles: MutableStateFlow<List<FocusProfile>>
    private val _activeId: MutableStateFlow<String>

    init {
        val loaded = load()
        _profiles = MutableStateFlow(loaded.profiles)
        _activeId = MutableStateFlow(loaded.activeId)
    }

    val profiles: StateFlow<List<FocusProfile>> = _profiles.asStateFlow()
    val activeId: StateFlow<String> = _activeId.asStateFlow()

    fun active(): FocusProfile? = _profiles.value.firstOrNull { it.id == _activeId.value } ?: _profiles.value.firstOrNull()

    @Synchronized
    fun setActive(id: String): Boolean {
        if (_profiles.value.none { it.id == id }) return false
        if (_activeId.value == id) return true
        return save(_profiles.value, id)
    }

    @Synchronized
    fun add(
        name: String,
        stylePreset: AnswerStylePreset = AnswerStylePreset.Balanced,
        customInstructions: String = "",
        activate: Boolean = true,
    ): FocusProfile? {
        val cleanName = name.trim().take(MAX_NAME_LEN)
        if (cleanName.isEmpty() || _profiles.value.size >= MAX_PROFILES) return null
        val created = FocusProfile(
            id = "p-${UUID.randomUUID().toString().take(8)}",
            name = cleanName,
            stylePreset = stylePreset,
            customInstructions = customInstructions.trim().take(MAX_INSTRUCTIONS_LEN),
        )
        val nextList = _profiles.value + created
        val nextActive = if (activate) created.id else _activeId.value
        return if (save(nextList, nextActive)) created else null
    }

    @Synchronized
    fun rename(id: String, newName: String): Boolean {
        val clean = newName.trim().take(MAX_NAME_LEN)
        if (clean.isEmpty() || _profiles.value.none { it.id == id }) return false
        val next = _profiles.value.map { if (it.id == id) it.copy(name = clean) else it }
        return save(next, _activeId.value)
    }

    @Synchronized
    fun updateStyle(id: String, preset: AnswerStylePreset, customInstructions: String): Boolean {
        if (_profiles.value.none { it.id == id }) return false
        val clean = customInstructions.trim().take(MAX_INSTRUCTIONS_LEN)
        val next = _profiles.value.map {
            if (it.id == id) it.copy(stylePreset = preset, customInstructions = clean) else it
        }
        return save(next, _activeId.value)
    }

    @Synchronized
    fun delete(id: String): Boolean {
        if (_profiles.value.size <= 1) return false
        if (_profiles.value.none { it.id == id }) return false
        val next = _profiles.value.filterNot { it.id == id }
        val nextActive = if (_activeId.value == id) next.first().id else _activeId.value
        return save(next, nextActive)
    }

    private fun save(list: List<FocusProfile>, active: String): Boolean = runCatching {
        dir.mkdirs()
        val text = json.encodeToString(FocusProfilesFile(profiles = list, activeId = active))
        AtomicFiles.write(file, text, durable = false, move = AtomicFiles.Move.Rename, fallback = AtomicFiles.Fallback.WriteDirect)
        _profiles.value = list
        _activeId.value = active
        true
    }.getOrDefault(false)

    private fun load(): FocusProfilesFile {
        if (!file.isFile) return seedDefaults()
        val loaded = runCatching { json.decodeFromString<FocusProfilesFile>(file.readText()) }.getOrNull()
        val valid = loaded?.profiles?.filter { it.name.isNotBlank() }.orEmpty()
        if (valid.isEmpty()) return seedDefaults()
        val active = loaded?.activeId?.takeIf { id -> valid.any { it.id == id } } ?: valid.first().id
        return FocusProfilesFile(profiles = valid, activeId = active)
    }

    private fun seedDefaults(): FocusProfilesFile {
        val defaults = listOf(
            FocusProfile(
                id = DEFAULT_WORK_ID,
                name = "Work",
                stylePreset = AnswerStylePreset.FastConcise,
                customInstructions = "Prioritize productivity, clear summaries, action items, and professional tone.",
            ),
            FocusProfile(
                id = DEFAULT_PRIVATE_ID,
                name = "Private",
                stylePreset = AnswerStylePreset.Balanced,
                customInstructions = "Friendly, relaxed personal assistant style for everyday life and personal topics.",
            ),
        )
        dir.mkdirs()
        runCatching {
            val text = json.encodeToString(FocusProfilesFile(profiles = defaults, activeId = DEFAULT_WORK_ID))
            AtomicFiles.write(file, text, durable = false, move = AtomicFiles.Move.Rename, fallback = AtomicFiles.Fallback.WriteDirect)
        }
        return FocusProfilesFile(profiles = defaults, activeId = DEFAULT_WORK_ID)
    }

    companion object {
        const val DEFAULT_WORK_ID = "work"
        const val DEFAULT_PRIVATE_ID = "private"
        const val MAX_NAME_LEN = 24
        const val MAX_INSTRUCTIONS_LEN = 1200
        const val MAX_PROFILES = 16
    }
}
