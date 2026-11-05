package com.recipebook

import com.recipebook.data.*
import com.recipebook.data.storage.*
import com.recipebook.data.extraction.*
import com.recipebook.ui.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.*
import org.junit.*
import org.junit.Assert.*

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class RecipeViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val link = RecipeLink("https://youtu.be/abcdefghijk", RecipePlatform.YOUTUBE)
    @Before fun setup() { Dispatchers.setMain(dispatcher) }
    @After fun teardown() { Dispatchers.resetMain() }
    private class Repository : RecipeRepository {
        var failSaving = false
        var saved = 0
        override fun observe(query: String) = flowOf(emptyList<RecipeEntity>())
        override suspend fun save(draft: RecipeDraft, id: Long): Long {
            if (failSaving) error("disk failure")
            saved++; return 1
        }
        override suspend fun delete(id: Long) {}
    }
    @Test fun `manual import preview edit save is a real state transition`() = runTest(dispatcher) {
        val repo = Repository(); val vm = RecipeViewModel(repo)
        vm.parse("Egg\nIngredients:\n1 egg\nInstructions:\nCook.", link)
        advanceUntilIdle()
        assertEquals(RecipeScreen.PREVIEW, vm.state.value.screen)
        vm.edit { it.copy(title = "Edited egg") }
        assertTrue(vm.state.value.draft!!.editedByUser)
        vm.save(); advanceUntilIdle()
        assertEquals(1, repo.saved)
        assertEquals(RecipeScreen.HOME, vm.state.value.screen)
        assertEquals("Recipe saved on this device.", vm.state.value.message)
    }
    @Test fun `incomplete extraction cannot be saved`() = runTest(dispatcher) {
        val repo = Repository(); val vm = RecipeViewModel(repo)
        vm.parse("Not enough recipe information", link); advanceUntilIdle()
        vm.save(); advanceUntilIdle()
        assertEquals(0, repo.saved)
        assertTrue(vm.state.value.error.contains("ingredient"))
    }
    @Test fun `failed persistence keeps editable draft and reports error`() = runTest(dispatcher) {
        val repo = Repository().apply { failSaving = true }; val vm = RecipeViewModel(repo)
        vm.parse("Egg\nIngredients:\n1 egg\nInstructions:\nCook.", link); advanceUntilIdle()
        vm.save(); advanceUntilIdle()
        assertEquals(RecipeScreen.PREVIEW, vm.state.value.screen)
        assertNotNull(vm.state.value.draft)
        assertFalse(vm.state.value.busy)
        assertTrue(vm.state.value.error.startsWith("Saving failed"))
    }
    @Test fun `unconfigured automatic import clearly offers manual fallback`() = runTest(dispatcher) {
        val vm = RecipeViewModel(Repository()); vm.showImport(); vm.automatic(link); advanceUntilIdle()
        assertEquals(RecipeScreen.IMPORT, vm.state.value.screen)
        assertNull(vm.state.value.draft)
        assertEquals("service_not_configured", vm.state.value.automatic.issue!!.code)
    }
    @Test fun `leaving import cancels pending operation`() = runTest(dispatcher) {
        val vm = RecipeViewModel(Repository()); vm.parse("Egg\nIngredients:\n1 egg\nInstructions:\nCook.", link)
        vm.home(); advanceUntilIdle()
        assertEquals(CatalogState(), vm.state.value)
    }
}
