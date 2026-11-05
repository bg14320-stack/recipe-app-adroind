package com.recipebook.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.recipebook.data.RecipeLink
import com.recipebook.data.extraction.*
import com.recipebook.data.storage.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

/** Navigation and unfinished drafts are session-only; saved recipes live in Room. */
enum class RecipeScreen { HOME, IMPORT, PREVIEW, DETAIL }
data class CatalogState(
    val screen: RecipeScreen = RecipeScreen.HOME,
    val draft: RecipeDraft? = null,
    val selected: RecipeEntity? = null,
    val editingId: Long = 0,
    val busy: Boolean = false,
    val message: String = "",
    val error: String = "",
)

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class RecipeViewModel(
    private val repository: RecipeRepository,
    private val coordinator: RecipeImportCoordinator = RecipeImportCoordinator(),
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
    private var session = BackendSession()

    fun home() { job?.cancel(); mutableState.value = CatalogState() }
    fun showImport() { job?.cancel(); mutableState.value = CatalogState(screen = RecipeScreen.IMPORT) }
    fun backFromPreview() { job?.cancel(); mutableState.update { it.copy(screen = RecipeScreen.IMPORT, busy = false, error = "") } }
    fun open(recipe: RecipeEntity) { mutableState.value = CatalogState(screen = RecipeScreen.DETAIL, selected = recipe) }
    fun editSaved() { mutableState.update { it.copy(screen = RecipeScreen.PREVIEW, draft = it.selected?.toDraft(), editingId = it.selected?.id ?: 0) } }
    fun edit(change: (RecipeDraft) -> RecipeDraft) {
        mutableState.update { s -> s.copy(draft = s.draft?.let(change)?.copy(editedByUser = true), error = "") }
    }
    fun configureBackend(url: String, token: String): Boolean {
        val next = BackendSession(url.trim(), token.trim())
        if (!next.isConfigured()) {
            mutableState.update { it.copy(error = "Enter a valid HTTPS service URL (no query or credentials) and access token.") }
            return false
        }
        session = next
        mutableState.update { it.copy(message = "Service configured for this session. The URL will be sent only when you tap Automatic import.", error = "") }
        return true
    }
    fun clearBackend() { session = BackendSession(); mutableState.update { it.copy(message = "Automatic service disconnected.", error = "") } }
    fun parse(text: String, link: RecipeLink) = importWork {
        RecipeTextParser().parse(text, link)
    }
    fun automatic(link: RecipeLink) = importWork { coordinator.extract(link, session) }

    private fun importWork(block: suspend () -> RecipeDraft) {
        job?.cancel()
        mutableState.update { it.copy(busy = true, error = "", message = "") }
        job = viewModelScope.launch {
            try {
                val draft = block()
                val missing = draft.validationErrors()
                mutableState.value = CatalogState(screen = RecipeScreen.PREVIEW, draft = draft,
                    message = if (missing.isEmpty()) "Source text parsed. Review it before saving. No AI suggestions were used."
                        else "Some source details are missing. Fill them from the source before saving; nothing was invented.")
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
