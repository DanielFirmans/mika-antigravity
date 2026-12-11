package com.wangzan101.mika.chat

/**
 * Available shortcuts for the customizable sidebar grid (up to [DrawerShortcutsCatalog.MAX_SHORTCUTS] tiles
 * laid out uniformly across 3-column rows).
 */
enum class DrawerShortcutId(val tag: String) {
    Browser("drawer-browser"),
    Teach("drawer-teach"),
    Calls("drawer-calls"),
    Meeting("drawer-meeting"),
    QuickCapture("drawer-capture"),
    Briefing("drawer-briefing"),
    Reminders("drawer-reminders"),
    GhostMemory("drawer-ghost-memory"),
    GhostPure("drawer-ghost-pure"),
    Plans("drawer-plans"),
    Memory("drawer-memory"),
    Personal("drawer-personal"),
    Screens("drawer-screens"),
    Downloads("drawer-downloads"),
    ScreenTranslate("drawer-translate"),
    DocFinder("drawer-doc-finder"),
    Finance("drawer-finance"),
    Toolkit("drawer-toolkit"),
    DeepWork("drawer-deepwork"),
    PlaceTriggers("drawer-triggers"),
    Habits("drawer-habits"),
    Vault("drawer-vault"),
    ScamShield("drawer-scam-shield"),
    Flashcards("drawer-flashcards"),
    ShizukuTools("drawer-shizuku-tools"),
}

object DrawerShortcutsCatalog {
    const val MIN_SHORTCUTS = 1
    const val MAX_SHORTCUTS = 6

    val DEFAULT: List<DrawerShortcutId> = listOf(
        DrawerShortcutId.Browser,
        DrawerShortcutId.Teach,
        DrawerShortcutId.Calls,
        DrawerShortcutId.Meeting,
        DrawerShortcutId.QuickCapture,
        DrawerShortcutId.Briefing,
    )

    fun parse(raw: String?): List<DrawerShortcutId> {
        if (raw.isNullOrBlank()) return DEFAULT
        val parsed = raw.split(',')
            .mapNotNull { token -> DrawerShortcutId.entries.firstOrNull { it.name == token.trim() } }
            .distinct()
            .take(MAX_SHORTCUTS)
        return if (parsed.size >= MIN_SHORTCUTS) parsed else DEFAULT
    }

    fun format(items: List<DrawerShortcutId>): String =
        items.distinct().take(MAX_SHORTCUTS).joinToString(",") { it.name }

    fun toggle(current: List<DrawerShortcutId>, id: DrawerShortcutId): List<DrawerShortcutId> {
        return if (id in current) {
            if (current.size <= MIN_SHORTCUTS) current else current - id
        } else {
            if (current.size >= MAX_SHORTCUTS) current else current + id
        }
    }

    fun move(current: List<DrawerShortcutId>, index: Int, delta: Int): List<DrawerShortcutId> {
        val target = index + delta
        if (index !in current.indices || target !in current.indices) return current
        return current.toMutableList().apply {
            val item = removeAt(index)
            add(target, item)
        }
    }
}
