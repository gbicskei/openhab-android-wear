package org.openhab.habdroid.wear.phone.ui.setup

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ConfigOutOfSyncTest {
    @Test
    fun equalVersions_isInSync() = assertFalse(computeConfigOutOfSync(3, 3))

    @Test
    fun differentVersions_isOutOfSync() = assertTrue(computeConfigOutOfSync(2, 3))

    @Test
    fun serverUnreachable_isNotOutOfSync() = assertFalse(computeConfigOutOfSync(3, null))

    @Test
    fun watchTimestampMissing_isOutOfSync() {
        assertTrue(computeConfigOutOfSync(null, 3))
        assertTrue(computeConfigOutOfSync(null, null))
    }
}
