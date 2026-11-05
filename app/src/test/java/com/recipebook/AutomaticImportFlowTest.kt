package com.recipebook

import com.recipebook.data.RecipeLink
import com.recipebook.data.extraction.*
import com.recipebook.data.settings.MemoryBackendSessionStore
import com.recipebook.data.storage.*
import com.recipebook.ui.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.*
import org.junit.*
import org.junit.Assert.*

@OptIn(ExperimentalCoroutinesApi::class)
class AutomaticImportFlowTest {
    private val dispatcher = StandardTestDispatcher()
    private val store = MemoryBackendSessionStore(BackendSession("https://service.example", "service-session"))
    private val complete = SourceContent("Ingredients:\n2 eggs\nInstructions:\nBeat.\nCook until set.", "Omelette", "Original cook")
    private class Repository : RecipeRepository {
        var saved: RecipeDraft? = null
        override fun observe(query: String) = flowOf(emptyList<RecipeEntity>())
        override suspend fun save(draft: RecipeDraft, id: Long): Long { saved = draft; return 1 }
        override suspend fun delete(id: Long) {}
    }
    @Before fun setup() { Dispatchers.setMain(dispatcher) }
    @After fun teardown() { Dispatchers.resetMain() }
    private fun vm(repo: Repository = Repository(), block: suspend (RecipeLink) -> SourceContent): RecipeViewModel {
        val service = object : SourceContentService {
            override suspend fun fetch(link: RecipeLink, session: BackendSession) = block(link)
        }
        return RecipeViewModel(repo, RecipeImportCoordinator(service), store)
    }

    @Test fun `one import action validates fetches previews and saves for all platforms`() = runTest(dispatcher) {
        for (url in listOf("https://instagram.com/reel/abc/", "https://youtu.be/abcdefghijk", "https://pinterest.com/pin/12345/")) {
            val repo = Repository()
            var requested: String? = null
            val model = vm(repo) { requested = it.url; complete }
            model.importUrl(url)
            assertEquals(AutomaticStage.VALIDATING, model.state.value.automatic.stage)
            advanceUntilIdle()
            assertEquals(url, requested)
            assertEquals(AutomaticStage.REVIEW, model.state.value.automatic.stage)
            assertEquals(RecipeScreen.PREVIEW, model.state.value.screen)
            assertEquals(listOf("2 eggs"), model.state.value.draft!!.ingredients)
            assertFalse(model.showManualFallback.value)
            assertNull(repo.saved) // Preview never silently persists or overwrites a saved recipe.
            model.save(); advanceUntilIdle()
            assertEquals(url, repo.saved!!.sourceUrl)
        }
    }

    @Test fun `deceptive URL never reaches backend or exposes manual import as success`() = runTest(dispatcher) {
        var called = false
        val model = vm { called = true; complete }
        model.importUrl("https://youtube.com.evil.test/watch?v=abcdefghijk"); advanceUntilIdle()
        assertFalse(called)
        assertEquals("invalid_url", model.state.value.automatic.issue!!.code)
        assertNull(model.state.value.automatic.link)
        assertNull(model.state.value.draft)
    }

    @Test fun `fetching state is visible while source is requested`() = runTest(dispatcher) {
        val response = CompletableDeferred<SourceContent>()
        val model = vm { response.await() }
        model.importUrl("https://youtu.be/abcdefghijk"); runCurrent()
        assertEquals(AutomaticStage.FETCHING, model.state.value.automatic.stage)
        assertTrue(model.state.value.busy)
        response.complete(complete); advanceUntilIdle()
        assertEquals(AutomaticStage.REVIEW, model.state.value.automatic.stage)
    }

    @Test fun `incomplete source is not reported as successful extraction`() = runTest(dispatcher) {
        val repo = Repository()
        val model = vm(repo) { SourceContent("Watch my video for the recipe!", "Dinner") }
        model.importUrl("https://youtu.be/abcdefghijk"); advanceUntilIdle()
        assertEquals(RecipeScreen.IMPORT, model.state.value.screen)
        assertEquals(AutomaticStage.INCOMPLETE, model.state.value.automatic.stage)
        assertTrue(model.state.value.draft!!.ingredients.isEmpty())
        assertTrue(model.state.value.automatic.missing.any { it.contains("ingredient") })
        assertFalse(model.showManualFallback.value)
        model.useManualFallback(); assertTrue(model.showManualFallback.value)
        model.save(); advanceUntilIdle(); assertNull(repo.saved)
    }

    @Test fun `platform restriction is displayed with specific reason and fallback`() = runTest(dispatcher) {
        val model = vm { throw AutomaticImportException(ImportProblems.from("media_not_in_authorized_account")) }
        model.importUrl("https://instagram.com/reel/abc/"); advanceUntilIdle()
        assertEquals(AutomaticStage.FAILED, model.state.value.automatic.stage)
        assertTrue(model.state.value.error.contains("professional account"))
        assertNull(model.state.value.draft)
        model.useManualFallback(); assertTrue(model.showManualFallback.value)
    }

    @Test fun `changing input cancels a late result and clears old fallback`() = runTest(dispatcher) {
        val started = CompletableDeferred<Unit>()
        val response = CompletableDeferred<SourceContent>()
        val model = vm { withContext(NonCancellable) { started.complete(Unit); response.await() } }
        model.importUrl("https://youtu.be/abcdefghijk"); runCurrent(); started.await()
        model.inputChanged(); response.complete(complete); advanceUntilIdle()
        assertEquals(AutomaticStage.IDLE, model.state.value.automatic.stage)
        assertNull(model.state.value.draft)
        assertFalse(model.state.value.busy)
    }

    @Test fun `late failure cannot replace a newly edited URL state`() = runTest(dispatcher) {
        val response = CompletableDeferred<Unit>()
        val model = vm { withContext(NonCancellable) {
            response.await()
            throw AutomaticImportException(ImportProblems.from("provider_access_unavailable"))
        } }
        model.importUrl("https://youtu.be/abcdefghijk"); runCurrent()
        model.inputChanged(); response.complete(Unit); advanceUntilIdle()
        assertEquals(AutomaticStage.IDLE, model.state.value.automatic.stage)
        assertEquals("", model.state.value.error)
    }

    @Test fun `saved connection is reused after ViewModel recreation`() = runTest(dispatcher) {
        val model = vm { complete }
        assertTrue(model.configureBackend("https://other.example", "replacement-session"))
        var used: BackendSession? = null
        val service = object : SourceContentService {
            override suspend fun fetch(link: RecipeLink, session: BackendSession): SourceContent { used = session; return complete }
        }
        val recreated = RecipeViewModel(Repository(), RecipeImportCoordinator(service), store)
        recreated.importUrl("https://youtu.be/abcdefghijk"); advanceUntilIdle()
        assertEquals("https://other.example", used!!.baseUrl)
        assertEquals("replacement-session", used!!.accessToken)
        assertFalse(recreated.configureBackend("https://new-host.example", ""))
    }

    @Test fun `missing connection produces honest configuration failure`() = runTest(dispatcher) {
        store.clear()
        val model = vm { error("Must not fetch without a connection") }
        model.importUrl("https://youtu.be/abcdefghijk"); advanceUntilIdle()
        assertEquals("service_not_configured", model.state.value.automatic.issue!!.code)
        assertNull(model.state.value.draft)
    }
}
