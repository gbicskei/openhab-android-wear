package org.openhab.habdroid.wear.phone.ui.setup

import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.coVerifyOrder
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.openhab.habdroid.wear.phone.data.ConnectionTester
import org.openhab.habdroid.wear.phone.data.PhoneCredentialStore
import org.openhab.habdroid.wear.phone.sync.PhoneDataLayerSender
import org.openhab.habdroid.wear.phone.sync.WatchStatusReader
import org.openhab.habdroid.wear.shared.sync.ConnectionPayload

/** Verifies the Save & Sync ordering: store write first, nothing sent when the user cancels. */
@OptIn(ExperimentalCoroutinesApi::class)
class SendToWatchTest {

    private val tester = mockk<ConnectionTester>(relaxed = true)
    private val sender = mockk<PhoneDataLayerSender>(relaxed = true)
    private val store = mockk<PhoneCredentialStore>(relaxed = true)
    private val statusReader = mockk<WatchStatusReader>(relaxed = true)

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        every { store.credentials } returns flowOf(null)
        every { store.localConfig } returns flowOf(null)
        every { store.debugModeFlow } returns MutableStateFlow(false)
        every { sender.watchConnectionState } returns MutableSharedFlow()
        coEvery { statusReader.readStatus() } returns null
        coEvery { sender.sendConnection(any()) } returns Result.success(Unit)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun viewModel(): SetupViewModel {
        val vm = SetupViewModel(tester, sender, store, statusReader)
        vm.onServerUrlChanged("https://example.org")
        return vm
    }

    @Test
    fun saveSucceeds_storeWrittenBeforeSend_singlePayloadWithReload() {
        coEvery { tester.testConnection(any(), any(), any()) } returns Result.success(Unit)
        val vm = viewModel()

        vm.sendToWatch()

        val payload = slot<ConnectionPayload>()
        coVerifyOrder {
            store.saveCredentials(any())
            sender.sendConnection(capture(payload))
        }
        coVerify(exactly = 1) { sender.sendConnection(any()) }
        assertTrue(payload.captured.triggerReload)
        assertEquals("https://example.org", payload.captured.serverUrl)
    }

    @Test
    fun cancelWarningDialog_sendsNothing() {
        coEvery { tester.testConnection(any(), any(), any()) } returns Result.failure(RuntimeException("down"))
        val vm = viewModel()

        vm.sendToWatch()
        assertTrue(vm.uiState.value.saveStatus is SaveStatus.Warning)
        vm.dismissSaveWarning()

        coVerify(exactly = 0) { sender.sendConnection(any()) }
        coVerify(exactly = 0) { store.saveCredentials(any()) }
        assertNull(vm.uiState.value.syncResult)
    }

    @Test
    fun saveAnyway_savesThenSyncsOnce() {
        coEvery { tester.testConnection(any(), any(), any()) } returns Result.failure(RuntimeException("down"))
        val vm = viewModel()

        vm.sendToWatch()
        coVerify(exactly = 0) { sender.sendConnection(any()) }
        vm.forceSave()

        val payload = slot<ConnectionPayload>()
        coVerifyOrder {
            store.saveCredentials(any())
            sender.sendConnection(capture(payload))
        }
        coVerify(exactly = 1) { sender.sendConnection(any()) }
        assertTrue(payload.captured.triggerReload)
    }

    @Test
    fun forceSaveWriteFailure_reportsSyncErrorAndSendsNothing() {
        coEvery { tester.testConnection(any(), any(), any()) } returns Result.failure(RuntimeException("down"))
        coEvery { store.saveCredentials(any()) } throws IllegalStateException("keystore unavailable")
        val vm = viewModel()
        vm.sendToWatch()
        vm.forceSave()
        coVerify(exactly = 0) { sender.sendConnection(any()) }
        assertEquals(SaveStatus.Idle, vm.uiState.value.saveStatus)
        assertTrue(vm.uiState.value.syncResult is SyncResult.Error)
    }

    @Test
    fun configSyncCheckFailure_clearsOutOfSyncHint() {
        val vm = viewModel()
        // First check: watch has no timestamp yet -> out of sync
        vm.checkConfigSync()
        assertTrue(vm.uiState.value.configOutOfSync)
        // Second check fails -> hint cleared, not kept from the earlier check
        coEvery { statusReader.readStatus() } throws RuntimeException("data layer down")
        vm.checkConfigSync()
        assertEquals(false, vm.uiState.value.configOutOfSync)
    }
}
