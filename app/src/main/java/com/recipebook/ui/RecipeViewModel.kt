package com.recipebook.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.recipebook.data.RecipeLink
import com.recipebook.data.LinkValidation
import com.recipebook.data.RecipeLinkValidator
import com.recipebook.data.settings.BackendSessionStore
import com.recipebook.data.settings.MemoryBackendSessionStore
import com.recipebook.data.extraction.*
import com.recipebook.data.storage.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.yield
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

/** Navigation and unfinished drafts are session-only; saved recipes live in Room. */
enum class RecipeScreen { HOME, IMPORT, PREVIEW, DETAIL }
enum class AutomaticStage { IDLE, VALIDATING, FETCHING, REVIEW, INCOMPLETE, FAILED }
data class AutomaticState(
    val stage: AutomaticStage = AutomaticStage.IDLE,
    val link: RecipeLink? = null,
    val issue: ImportProblem? = null,
    val missing: List<String> = emptyList(),
)
data class CatalogState(
    val screen: RecipeScreen = RecipeScreen.HOME,
    val draft: RecipeDraft? = null,
    val selected: RecipeEntity? = null,
    val editingId: Long = 0,
    val busy: Boolean = false,
    val message: String = "",
    val error: String = "",
    val automatic: AutomaticState = AutomaticState(),
)

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class RecipeViewModel(
    private val repository: RecipeRepository,
    private val coordinator: RecipeImportCoordinator = RecipeImportCoordinator(),
    private val sessionStore: BackendSessionStore = MemoryBackendSessionStore(),
) : ViewModel() {
    private val mutableState = MutableStateFlow(CatalogState())
    val state = mutableState.asStateFlow()
    val query = MutableStateFlow("")
    val pastedText = MutableStateFlow("")
    val recipes = query.flatMapLatest(repository::observe).catch {
        mutableState.update { it.copy(error = "Saved recipes could not be read. Try reopening the app; do not uninstall if you need your data.") }
        emit(emptyList())
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    private var job: Job? = null
    private var session = sessionStore.read()
    val connectionUrl = MutableStateFlow(session.baseUrl)
    val showManualFallback = MutableStateFlow(false)

    fun home() { job?.cancel(); showManualFallback.value = false; mutableState.value = CatalogState() }
    fun showImport() { job?.cancel(); showManualFallback.value = false; mutableState.value = CatalogState(screen = RecipeScreen.IMPORT) }
    fun backFromPreview() { job?.cancel(); mutableState.update { it.copy(screen = RecipeScreen.IMPORT, busy = false, error = "") } }
    fun open(recipe: RecipeEntity) { mutableState.value = CatalogState(screen = RecipeScreen.DETAIL, selected = recipe) }
    fun editSaved() { mutableState.update { it.copy(screen = RecipeScreen.PREVIEW, draft = it.selected?.toDraft(), editingId = it.selected?.id ?: 0) } }
    fun edit(change: (RecipeDraft) -> RecipeDraft) {
        mutableState.update { s -> s.copy(draft = s.draft?.let(change)?.copy(editedByUser = true), error = "") }
    }
    fun configureBackend(url: String, token: String): Boolean {
        val cleanedUrl = url.trim().trimEnd('/')
        val next = BackendSession(cleanedUrl, token.trim().ifBlank {
            if (cleanedUrl == session.baseUrl.trimEnd('/')) session.accessToken else ""
        })
        if (!next.isConfigured()) {
            mutableState.update { it.copy(error = "Enter a valid HTTPS service URL and its service token. A token is never reused for a different service.") }
            return false
        }
        try { sessionStore.write(next) }
        catch (_: Exception) {
            mutableState.update { it.copy(error = "The connection could not be securely saved. Please try again.") }
            return false
        }
        job?.cancel()
        session = next
        connectionUrl.value = next.baseUrl
        mutableState.update { it.copy(busy = false, message = "Import connection saved securely. Tap Import recipe to retry.", error = "", automatic = AutomaticState(link = it.automatic.link)) }
        return true
    }
    fun clearBackend() {
        try { sessionStore.clear() }
        catch (_: Exception) { mutableState.update { it.copy(error = "The saved connection could not be removed.") }; return }
        job?.cancel()
        session = sessionStore.read()
        connectionUrl.value = session.baseUrl
        mutableState.update { it.copy(busy = false, message = "Saved service token removed. Automatic import needs reconnection.", error = "", automatic = AutomaticState(link = it.automatic.link)) }
    }
    fun inputChanged() {
        job?.cancel()
        pastedText.value = ""
        showManualFallback.value = false
        mutableState.value = CatalogState(screen = RecipeScreen.IMPORT)
    }
    fun useManualFallback() {
        if (state.value.automatic.link != null && state.value.automatic.issue != null) showManualFallback.value = true
    }
    fun reviewPartial() { if (state.value.draft != null) mutableState.update { it.copy(screen = RecipeScreen.PREVIEW) } }
    fun parse(text: String, link: RecipeLink) {
        mutableState.update { it.copy(automatic = it.automatic.copy(link = link)) }
        importWork { RecipeTextParser().parse(text, link) }
    }
    fun automatic(link: RecipeLink) = importUrl(link.url)

    /** One operation from URL validation to permitted-source retrieval and complete/partial classification. */
    fun importUrl(input: String) {
        job?.cancel()
        showManualFallback.value = false
        mutableState.value = CatalogState(screen = RecipeScreen.IMPORT, busy = true,
            message = "Validating source URL…", automatic = AutomaticState(AutomaticStage.VALIDATING))
        job = viewModelScope.launch {
            yield()
            val validation = RecipeLinkValidator().validate(input)
            if (validation is LinkValidation.Invalid) {
                val issue = ImportProblem("invalid_url", validation.message, "Correct the source URL before importing.")
                mutableState.update { it.copy(busy = false, message = "", error = issue.explanation,
                    automatic = AutomaticState(AutomaticStage.FAILED, issue = issue)) }
                return@launch
            }
            val link = (validation as LinkValidation.Valid).link
            mutableState.update { it.copy(message = "Requesting permitted ${link.platform.displayName} source text…",
                automatic = AutomaticState(AutomaticStage.FETCHING, link)) }
            try {
                val draft = coordinator.extract(link, session)
                currentCoroutineContext().ensureActive()
                val missing = draft.validationErrors()
                if (missing.isEmpty()) {
                    mutableState.value = CatalogState(screen = RecipeScreen.PREVIEW, draft = draft,
                        message = "Recipe fields extracted from accessible source text. Review before saving; no details were invented.",
                        automatic = AutomaticState(AutomaticStage.REVIEW, link))
                } else {
                    val issue = ImportProblems.from("incomplete_recipe")
                    mutableState.value = CatalogState(screen = RecipeScreen.IMPORT, draft = draft, error = issue.explanation,
                        automatic = AutomaticState(AutomaticStage.INCOMPLETE, link, issue, missing))
                }
            } catch (e: CancellationException) { throw e }
            catch (e: AutomaticImportException) { currentCoroutineContext().ensureActive(); automaticFailed(link, e.problem) }
            catch (_: Exception) { currentCoroutineContext().ensureActive(); automaticFailed(link, ImportProblems.from("network_unavailable")) }
        }
    }
    private fun automaticFailed(link: RecipeLink, issue: ImportProblem) {
        mutableState.value = CatalogState(screen = RecipeScreen.IMPORT, error = issue.explanation,
            automatic = AutomaticState(AutomaticStage.FAILED, link, issue))
    }

    private fun importWork(block: suspend () -> RecipeDraft) {
        job?.cancel()
        mutableState.update { it.copy(busy = true, error = "", message = "") }
        job = viewModelScope.launch {
            try {
                val draft = block()
                val missing = draft.validationErrors()
                mutableState.value = CatalogState(screen = RecipeScreen.PREVIEW, draft = draft,
                    message = if (missing.isEmpty()) "Source text parsed. Review it before saving. No AI suggestions were used."
                        else "Some source details are missing. Fill them from the source before saving; nothing was invented.",
                    automatic = mutableState.value.automatic)
            } catch (e: CancellationException) { throw e }
            catch (e: IllegalArgumentException) {
                mutableState.update { it.copy(busy = false, error = e.message ?: "Check the source text and try again.") }
            } catch (e: IllegalStateException) {
                mutableState.update { it.copy(busy = false, error = e.message ?: "Automatic access is unavailable. Paste source text instead.") }
            } catch (_: Exception) {
                mutableState.update { it.copy(busy = false, error = "Import failed. Check the connection or paste source text below.") }
            }
        }
    }

    fun save() {
        if (state.value.busy) return
        val draft = state.value.draft ?: return
        val errors = draft.validationErrors()
        if (errors.isNotEmpty()) { mutableState.update { it.copy(error = errors.joinToString(" ")) }; return }
        val id = state.value.editingId
        mutableState.update { it.copy(busy = true, error = "") }
        job = viewModelScope.launch {
            try {
                repository.save(draft, id)
                pastedText.value = ""
                mutableState.value = CatalogState(message = "Recipe saved on this device.")
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { mutableState.update { it.copy(busy = false, error = "Saving failed. Your draft is still here; please try again.") } }
        }
    }
    fun deleteSelected() {
        if (state.value.busy) return
        val id = state.value.selected?.id ?: return
        mutableState.update { it.copy(busy = true, error = "") }
        job = viewModelScope.launch {
            try {
                repository.delete(id)
                mutableState.value = CatalogState(message = "Recipe deleted from this device.")
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { mutableState.update { it.copy(busy = false, error = "Deletion failed. Please try again.") } }
        }
    }
}
