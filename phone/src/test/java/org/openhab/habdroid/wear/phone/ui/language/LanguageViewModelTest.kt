package org.openhab.habdroid.wear.phone.ui.language

import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.openhab.habdroid.wear.phone.data.PhoneCredentialStore
import org.openhab.habdroid.wear.phone.sync.WatchSettingsDataItemClient

@OptIn(ExperimentalCoroutinesApi::class)
class LanguageViewModelTest {
    private val languageState = MutableStateFlow("")
    private val store = mockk<PhoneCredentialStore>(relaxed = true)
    private val client = mockk<WatchSettingsDataItemClient>(relaxed = true)
    private val publishScope = TestScope()

    private fun viewModel() = LanguageViewModel(store, client, publishScope)

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        every { store.appLanguageState } returns languageState
        coEvery { client.writeAppLanguage(any()) } returns Result.success(Unit)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun selectingStoresTheTagAndTellsTheWatch() {
        val viewModel = viewModel()
        viewModel.selectLanguage("de")
        verify { store.saveAppLanguage("de") }
        publishScope.advanceUntilIdle()
        coVerify { client.writeAppLanguage("de") }
    }

    @Test
    fun savingDoesNotWaitForTheWatch() {
        // The screen closes right after the choice: the phone must be saved even if the watch
        // write has not run (yet), and a failed watch write must not undo it.
        coEvery { client.writeAppLanguage(any()) } returns Result.failure(RuntimeException("no watch"))
        val viewModel = viewModel()
        viewModel.selectLanguage("fi")
        verify { store.saveAppLanguage("fi") }
        coVerify(exactly = 0) { client.writeAppLanguage(any()) }
        publishScope.advanceUntilIdle()
        coVerify { client.writeAppLanguage("fi") }
    }

    @Test
    fun selectingSystemDefaultStoresEmptyTag() {
        val viewModel = viewModel()
        viewModel.selectLanguage("")
        verify { store.saveAppLanguage("") }
        publishScope.advanceUntilIdle()
        coVerify { client.writeAppLanguage("") }
    }

    @Test
    fun stateFollowsStore() {
        val viewModel = viewModel()
        assertEquals("", viewModel.appLanguage.value)
        languageState.value = "fi"
        assertEquals("fi", viewModel.appLanguage.value)
    }
}
