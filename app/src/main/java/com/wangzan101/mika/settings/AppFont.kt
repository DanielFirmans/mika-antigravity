package com.wangzan101.mika.settings

/** Application typeface choice. */
enum class AppFont {
    Device,
    GoogleSans,
    Custom;

    companion object {
        fun parse(raw: String?): AppFont = entries.firstOrNull { it.name == raw } ?: Device
    }
}
