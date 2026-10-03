package com.workoutwarden.startup

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class StartupViewModelTest {
    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `stays loading until init completes, then ready`() = runTest(dispatcher) {
        val gate = CompletableDeferred<Unit>()
        val vm = StartupViewModel { gate.await() }
        advanceUntilIdle()
        assertEquals(StartupState.Loading, vm.state.value)
        gate.complete(Unit)
        advanceUntilIdle()
        assertEquals(StartupState.Ready, vm.state.value)
    }

    @Test
    fun `init failure becomes Failed with the message`() = runTest(dispatcher) {
        val vm = StartupViewModel { error("disk full") }
        advanceUntilIdle()
        assertEquals(StartupState.Failed("disk full"), vm.state.value)
    }

    @Test
    fun `exception without message falls back to the class name`() = runTest(dispatcher) {
        val vm = StartupViewModel { throw IllegalStateException() }
        advanceUntilIdle()
        assertEquals(StartupState.Failed("IllegalStateException"), vm.state.value)
    }

    @Test
    fun `retry after failure runs init again`() = runTest(dispatcher) {
        var calls = 0
        val vm = StartupViewModel {
            calls++
            if (calls == 1) error("disk full")
        }
        advanceUntilIdle()
        vm.retry()
        advanceUntilIdle()
        assertEquals(StartupState.Ready, vm.state.value)
        assertEquals(2, calls)
    }

    @Test
    fun `retry while loading or ready is ignored`() = runTest(dispatcher) {
        // Phase 1 puts seedDB behind this gate: two concurrent runs must never happen.
        var calls = 0
        val gate = CompletableDeferred<Unit>()
        val vm = StartupViewModel {
            calls++
            gate.await()
        }
        advanceUntilIdle()
        vm.retry()
        advanceUntilIdle()
        assertEquals(1, calls)
        gate.complete(Unit)
        advanceUntilIdle()
        vm.retry()
        advanceUntilIdle()
        assertEquals(1, calls)
        assertEquals(StartupState.Ready, vm.state.value)
    }

    @Test
    fun `double tap on retry after a failure starts only one init`() = runTest(dispatcher) {
        var calls = 0
        val vm = StartupViewModel {
            calls++
            if (calls == 1) error("disk full")
        }
        advanceUntilIdle()
        // Both taps land before the retry coroutine runs: the second must
        // already see Loading, or Phase 1 would run seedDB twice concurrently.
        vm.retry()
        vm.retry()
        advanceUntilIdle()
        assertEquals(2, calls)
        assertEquals(StartupState.Ready, vm.state.value)
    }

    @Test
    fun `an Error during init shows the error screen instead of crashing`() = runTest(dispatcher) {
        // e.g. ExceptionInInitializerError from a seed object's static initializer
        val vm = StartupViewModel { throw ExceptionInInitializerError("seed init") }
        advanceUntilIdle()
        assertEquals(StartupState.Failed("seed init"), vm.state.value)
    }
}
