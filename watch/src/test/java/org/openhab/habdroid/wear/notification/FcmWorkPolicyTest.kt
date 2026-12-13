package org.openhab.habdroid.wear.notification

import androidx.work.ExistingWorkPolicy
import org.junit.Assert.assertEquals
import org.junit.Test

class FcmWorkPolicyTest {
    @Test
    fun ifNeededRunKeepsExistingWork() {
        assertEquals(ExistingWorkPolicy.KEEP, FcmRegistrationWorker.workPolicyFor(force = false))
    }

    @Test
    fun forcedRunNeverCancelsRunningWork() {
        assertEquals(ExistingWorkPolicy.APPEND_OR_REPLACE, FcmRegistrationWorker.workPolicyFor(force = true))
    }
}
