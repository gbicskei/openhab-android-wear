package org.openhab.habdroid.wear.util

import org.junit.Assert.assertEquals
import org.junit.Test
import org.openhab.habdroid.wear.shared.debug.LogRedaction

class LogRedactionTest {
    @Test
    fun redactsKeyAsOnlyParameter() {
        assertEquals(
            "--> POST https://texttospeech.googleapis.com/v1/text:synthesize?key=██",
            LogRedaction.redactApiKey("--> POST https://texttospeech.googleapis.com/v1/text:synthesize?key=AIzaSECRET123")
        )
    }

    @Test
    fun redactsKeyBeforeAndAfterOtherParameters() {
        assertEquals(
            "GET https://x/v1/voices?key=██&languageCode=en-US",
            LogRedaction.redactApiKey("GET https://x/v1/voices?key=abc-DEF_1&languageCode=en-US")
        )
        assertEquals(
            "GET https://x/v1/voices?languageCode=en-US&key=██ http/1.1",
            LogRedaction.redactApiKey("GET https://x/v1/voices?languageCode=en-US&key=abc http/1.1")
        )
    }

    @Test
    fun leavesOtherMessagesUntouched() {
        val msg = "<-- 200 OK https://example.org/rest/items?monkey=1 (35ms)"
        assertEquals(msg, LogRedaction.redactApiKey(msg))
    }
}
