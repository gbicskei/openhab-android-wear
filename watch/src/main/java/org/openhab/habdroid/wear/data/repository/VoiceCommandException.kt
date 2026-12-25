package org.openhab.habdroid.wear.data.repository

import org.openhab.habdroid.wear.util.UiText

/**
 * A voice command the server rejected. [message] is English (logs); [uiText] is what the user sees:
 * the server's own message as is, or a translated text for the HTTP status.
 */
class VoiceCommandException(
    override val message: String,
    val uiText: UiText = UiText.Plain(message)
) : Exception(message)
