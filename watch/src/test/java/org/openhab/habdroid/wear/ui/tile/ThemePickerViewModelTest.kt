package org.openhab.habdroid.wear.ui.tile

import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.openhab.habdroid.wear.data.repository.ThemeStore
import org.openhab.habdroid.wear.data.repository.TileTheme
import org.openhab.habdroid.wear.sync.WatchStatusWriter

@OptIn(ExperimentalCoroutinesApi::class)
class ThemePickerViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val themeStore = mockk<ThemeStore>(relaxed = true)
    private val writer = mockk<WatchStatusWriter>(relaxed = true)

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        coEvery { themeStore.getTheme() } returns TileTheme.entries.first()
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `theme is published after debounce`() = runTest(dispatcher) {
        val vm = ThemePickerViewModel(themeStore, writer, TestScope(dispatcher))
        advanceUntilIdle()
        vm.next()
        advanceUntilIdle()
        coVerify(exactly = 1) { writer.writeTheme(any()) }
        // Already published: flushing again must not write twice.
        vm.flushPendingTheme()
        advanceUntilIdle()
        coVerify(exactly = 1) { writer.writeTheme(any()) }
    }

    @Test
    fun `pending theme is flushed when closed within debounce window`() = runTest(dispatcher) {
        val appScope = TestScope(dispatcher)
        val vm = ThemePickerViewModel(themeStore, writer, appScope)
        advanceUntilIdle()
        vm.next()
        advanceTimeBy(50)
        vm.flushPendingTheme()
        advanceUntilIdle()
        coVerify(exactly = 1) { writer.writeTheme(TileTheme.entries[1 % TileTheme.entries.size].name) }
    }
}
