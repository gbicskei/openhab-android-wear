package org.openhab.habdroid.wear.shared.debug

/** Redaction helpers for strings that are about to be written to logcat. */
object LogRedaction {
    private val API_KEY_PARAM = Regex("""([?&]key=)[^&\s"]+""", RegexOption.IGNORE_CASE)
    private const val MASK = "██"

    /** Replaces the value of any `key=` query parameter (e.g. the Google TTS API key) with a mask. */
    fun redactApiKey(message: String): String = API_KEY_PARAM.replace(message) { it.groupValues[1] + MASK }
}
