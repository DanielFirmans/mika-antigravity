package com.wangzan101.mika.chat

/**
 * Privacy mode for ephemeral incognito ("Ghost") chats:
 * - [Off]: normal persistent conversation.
 * - [WithMemory]: RAM-only chat that can READ saved memory/profile/vault context, never writes memory or history.
 * - [Pure]: RAM-only completely blank session with zero prior memory, profile, vault, or persona context.
 */
enum class GhostMode {
    Off,
    WithMemory,
    Pure,
}
