package com.recipebook

import com.recipebook.ui.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ImportViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    @Before fun setup() { Dispatchers.setMain(dispatcher) }
    @After fun teardown() { Dispatchers.resetMain() }

    @Test fun `validating moves from loading to validated`() = runTest(dispatcher) {
        val vm = ImportViewModel()
        vm.updateInput("https://youtu.be/abc")
        vm.validate()
        assertEquals(ImportStatus.Loading, vm.state.value.status)
        advanceUntilIdle()
        assertTrue(vm.state.value.status is ImportStatus.Validated)
    }

    @Test fun `missing shared text displays error`() = runTest(dispatcher) {
        val vm = ImportViewModel()
        vm.receiveSharedText(null)
        advanceUntilIdle()
        assertTrue(vm.state.value.status is ImportStatus.Error)
    }

    @Test fun `editing cancels stale validation and clears feedback`() = runTest(dispatcher) {
        val vm = ImportViewModel()
        vm.receiveSharedText("https://youtu.be/abc")
        vm.updateInput("new input")
        advanceUntilIdle()
        assertEquals(ImportUiState("new input"), vm.state.value)
    }

    @Test fun `new shared link replaces previous result`() = runTest(dispatcher) {
        val vm = ImportViewModel()
        vm.receiveSharedText("https://youtube.com.evil.com/recipe")
        advanceUntilIdle()
        assertTrue(vm.state.value.status is ImportStatus.Error)
        vm.receiveSharedText("https://pin.it/abc")
        advanceUntilIdle()
        assertTrue(vm.state.value.status is ImportStatus.Validated)
    }
}
