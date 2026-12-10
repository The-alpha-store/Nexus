package com.willykez.nexusforge.ui.markdown

import androidx.compose.runtime.staticCompositionLocalOf

/*
 * The interactive components themselves now live in ui/richcontent (one renderer per component type, all driven by
 * the validated schema in richcontent/ComponentRegistry). Only the bridge to the conversation stays here, because
 * the chat screen already provides it at the app root.
 */

/** What interactive pieces of a reply can do to the conversation. Provided once, at the app root. */
class ChatActions(
    /** Sends text as the user's next message (a tapped choice, a submitted form). */
    val send: (String) -> Unit = {},
    /** False while the agent is busy, so a tap can't queue a second request. */
    val canSend: Boolean = true
)

val LocalChatActions = staticCompositionLocalOf { ChatActions() }
