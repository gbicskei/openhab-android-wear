package org.openhab.habdroid.wear.phone.ui.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AssistantStatusParseTest {
    @Test
    fun configured() = assertEquals(TestResult(true, true), parseAssistantStatus("true|true"))

    @Test
    fun grantedNotRegistered() = assertEquals(TestResult(true, false), parseAssistantStatus("true|false"))

    @Test
    fun setupNeeded() = assertEquals(TestResult(false, false), parseAssistantStatus("false|false"))

    @Test
    fun malformedIsNull() {
        assertNull(parseAssistantStatus(""))
        assertNull(parseAssistantStatus("true"))
    }
}
