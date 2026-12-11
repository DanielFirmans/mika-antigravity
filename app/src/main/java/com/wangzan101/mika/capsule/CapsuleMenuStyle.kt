package com.wangzan101.mika.capsule

/** Layout style of the expanded floating capsule launcher menu. */
enum class CapsuleMenuStyle {
    Arc,
    Vertical;

    companion object {
        fun parse(raw: String?): CapsuleMenuStyle = entries.firstOrNull { it.name == raw } ?: Arc
    }
}
