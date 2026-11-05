package com.recipebook.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.recipebook.data.LinkValidation
import com.recipebook.data.RecipeLink
import com.recipebook.data.SharedLinkParser
import com.recipebook.data.RecipeLinkValidator
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.yield

sealed interface ImportStatus {
    data object Idle : ImportStatus
    data object Loading : ImportStatus
    data class Error(val message: String) : ImportStatus
    data class Validated(val link: RecipeLink) : ImportStatus
}

data class ImportUiState(val input: String = "", val status: ImportStatus = ImportStatus.Idle)

class ImportViewModel : ViewModel() {
    private val validator = RecipeLinkValidator()
    private val mutableState = MutableStateFlow(ImportUiState())
    val state = mutableState.asStateFlow()
    private var validationJob: Job? = null

    fun updateInput(input: String) {
        validationJob?.cancel()
        mutableState.value = ImportUiState(input)
    }

    fun receiveSharedText(text: String?) {
        updateInput(SharedLinkParser().inputFrom(text))
        validate()
    }

    fun validate() {
        validationJob?.cancel()
        val input = mutableState.value.input
        mutableState.value = ImportUiState(input, ImportStatus.Loading)
        validationJob = viewModelScope.launch {
            // Yield so UI can render the validation state; no artificial network delay.
            yield()
            val status = when (val result = validator.validate(input)) {
                is LinkValidation.Valid -> ImportStatus.Validated(result.link)
                is LinkValidation.Invalid -> ImportStatus.Error(result.message)
            }
            mutableState.value = ImportUiState(input, status)
        }
    }
}
