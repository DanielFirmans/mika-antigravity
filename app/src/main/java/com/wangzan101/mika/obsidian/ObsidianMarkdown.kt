package com.wangzan101.mika.obsidian

import com.wangzan101.mika.chat.ConversationSummary
import com.wangzan101.mika.core.agent.Turn
import com.wangzan101.mika.core.learn.memory.MemoryItem
import com.wangzan101.mika.core.learn.memory.MemoryStatus
import com.wangzan101.mika.core.learn.memory.ProfileEntry
import com.wangzan101.mika.core.learn.skills.PersonalSkill
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class MeetingNoteInput(
    val id: String,
    val title: String,
    val startedAtMs: Long,
    val durationMs: Long,
    val bookmarks: List<String>,
    val transcript: String,
    val minutesMarkdown: String,
)

/** Pure JVM Markdown formatters for Mika -> Obsidian vault export. */
object ObsidianMarkdown {
    private val NON_SLUG = Regex("""[^a-z0-9]+""")

    fun slugify(raw: String, fallback: String = "note"): String {
        val cleaned = NON_SLUG.replace(raw.lowercase(Locale.US), "-").trim('-').take(48)
        return cleaned.ifEmpty { fallback }
    }

    fun formatDate(epochMs: Long): String =
        SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(epochMs))

    fun formatDateTime(epochMs: Long): String =
        SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date(epochMs))

    fun formatTime(epochMs: Long): String =
        SimpleDateFormat("HH:mm", Locale.US).format(Date(epochMs))

    fun formatChat(
        summary: ConversationSummary,
        turns: List<Turn>,
        assistantName: String,
        redact: Boolean,
    ): Pair<String, String> {
        val date = formatDate(summary.updatedAt.takeIf { it > 0L } ?: System.currentTimeMillis())
        val safeTitle = summary.title.ifBlank { "Conversation" }
        val slug = slugify(safeTitle, summary.id.take(8))
        val fileName = "${date}_${slug}.md"
        val body = buildString {
            append("---\n")
            append("id: ").append(yamlScalar(summary.id)).append('\n')
            append("title: ").append(yamlScalar(ObsidianRedactor.redact(safeTitle, redact))).append('\n')
            append("updated: ").append(formatDateTime(summary.updatedAt)).append('\n')
            append("source: mika\n")
            append("type: chat\n")
            append("---\n\n")
            append("# ").append(ObsidianRedactor.redact(safeTitle, redact)).append("\n\n")
            turns.forEachIndexed { idx, turn ->
                val user = ObsidianRedactor.redact(turn.userText, redact).trim()
                val answer = ObsidianRedactor.redact(turn.note?.takeIf { it.isNotBlank() } ?: turn.outcome, redact).trim()
                append("## Turn ").append(idx + 1).append('\n')
                if (user.isNotEmpty()) {
                    append("**User:**\n").append(user).append("\n\n")
                }
                if (answer.isNotEmpty()) {
                    append("**").append(assistantName.ifBlank { "Mika" }).append(":**\n")
                    append(answer).append("\n\n")
                }
            }
        }
        return fileName to body
    }

    fun formatMemories(items: List<MemoryItem>, redact: Boolean): String = buildString {
        append("---\n")
        append("type: memory\n")
        append("source: mika\n")
        append("---\n\n")
        append("# Mika Long-Term Memories\n\n")
        val active = items.filter { it.status == MemoryStatus.active }
        if (active.isEmpty()) {
            append("_No saved memories yet._\n")
        } else {
            active.forEach { item ->
                val text = ObsidianRedactor.redact(item.content, redact)
                val tags = item.keywords.take(4).joinToString(" ") { "#${slugify(it, "tag")}" }
                val pin = if (item.pinned) " ★" else ""
                append("- [").append(item.kind.name).append("]").append(pin).append(' ').append(text)
                if (tags.isNotBlank()) append(' ').append(tags)
                append('\n')
            }
        }
    }

    fun formatProfile(entries: List<ProfileEntry>, redact: Boolean): String = buildString {
        append("---\n")
        append("type: profile\n")
        append("source: mika\n")
        append("---\n\n")
        append("# User Profile\n\n")
        if (entries.isEmpty()) {
            append("_No profile notes yet._\n")
        } else {
            entries.forEach { entry ->
                append("- ").append(ObsidianRedactor.redact(entry.text, redact)).append('\n')
            }
        }
    }

    fun formatSkill(skill: PersonalSkill, redact: Boolean): Pair<String, String> {
        val fileName = "${slugify(skill.name, "skill")}.md"
        val body = buildString {
            append("---\n")
            append("type: skill\n")
            append("name: ").append(yamlScalar(skill.name)).append('\n')
            append("status: ").append(skill.status.name).append('\n')
            append("---\n\n")
            append(ObsidianRedactor.redact(skill.markdown, redact)).append('\n')
        }
        return fileName to body
    }

    fun formatMeeting(input: MeetingNoteInput, redact: Boolean): Pair<String, String> {
        val date = formatDate(input.startedAtMs)
        val slug = slugify(input.title, input.id.take(8))
        val fileName = "${date}_${slug}.md"
        val mins = (input.durationMs / 60_000L).coerceAtLeast(0L)
        val body = buildString {
            append("---\n")
            append("type: meeting\n")
            append("id: ").append(yamlScalar(input.id)).append('\n')
            append("date: ").append(date).append('\n')
            append("duration_min: ").append(mins).append('\n')
            append("---\n\n")
            append("# ").append(ObsidianRedactor.redact(input.title, redact)).append("\n\n")
            if (input.minutesMarkdown.isNotBlank()) {
                append(ObsidianRedactor.redact(input.minutesMarkdown, redact)).append("\n\n")
            }
            if (input.bookmarks.isNotEmpty()) {
                append("## Highlighted Points\n")
                input.bookmarks.forEach { b ->
                    append("- ").append(ObsidianRedactor.redact(b, redact)).append('\n')
                }
                append('\n')
            }
            if (input.transcript.isNotBlank()) {
                append("## Transcript\n\n")
                append(ObsidianRedactor.redact(input.transcript, redact)).append('\n')
            }
        }
        return fileName to body
    }

    fun appendDailyCapture(
        existing: String?,
        text: String,
        tag: String,
        epochMs: Long,
        redact: Boolean,
    ): String {
        val date = formatDate(epochMs)
        val time = formatTime(epochMs)
        val cleanTag = slugify(tag, "note")
        val cleanText = ObsidianRedactor.redact(text.trim(), redact).replace("\n", " ")
        val line = "- [ ] $time #$cleanTag $cleanText"
        val base = existing?.takeIf { it.isNotBlank() } ?: buildString {
            append("---\n")
            append("type: daily\n")
            append("date: ").append(date).append('\n')
            append("source: mika\n")
            append("---\n\n")
            append("# Daily Notes — ").append(date).append("\n\n")
        }
        return if (base.endsWith('\n')) "$base$line\n" else "$base\n$line\n"
    }

    private fun yamlScalar(raw: String): String =
        "\"" + raw.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", " ") + "\""
}
