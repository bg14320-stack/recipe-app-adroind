package com.recipebook.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.StateFlow

@Composable
fun RecipeBookApp(viewModel: ImportViewModel, sharedImport: StateFlow<String?>) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val shared by sharedImport.collectAsStateWithLifecycle()
    var importScreen by rememberSaveable { mutableStateOf(false) }
    var handledShare by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(shared) {
        if (shared != null && shared != handledShare) {
            importScreen = true
            handledShare = shared
        }
    }
    BackHandler(enabled = importScreen) { importScreen = false }
    Scaffold { padding ->
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            Column(
                Modifier.widthIn(max = 720.dp).fillMaxWidth().imePadding()
                    .verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 20.dp),
                verticalArrangement = Arrangement.spacedBy(24.dp),
            ) {
                Text("RecipeBook", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                if (importScreen) {
                    TextButton(onClick = { importScreen = false }) { Text("← Home") }
                    ImportScreen(state, viewModel::updateInput, viewModel::validate)
                } else {
                    HomeScreen(onImport = { importScreen = true })
                }
            }
        }
    }
}

@Composable
private fun HomeScreen(onImport: () -> Unit) {
    Text("Good food.\nAll in one place.", style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Bold)
    Text("A home for the recipes you discover.", style = MaterialTheme.typography.bodyLarge)
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text("Start with a link", style = MaterialTheme.typography.headlineSmall)
            Text("Share a post from Instagram, YouTube, or Pinterest to RecipeBook, or paste a link below.")
            Button(onClick = onImport, modifier = Modifier.fillMaxWidth()) { Text("Import recipe") }
        }
    }
    Text("Your collection", style = MaterialTheme.typography.titleLarge)
    OutlinedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("A fresh start", style = MaterialTheme.typography.titleMedium)
            Text("No recipes saved yet. This first version checks recipe links. Recipe extraction and a saved collection are coming later.")
        }
    }
    Text("Private by design · No account needed", style = MaterialTheme.typography.labelLarge)
}

@Composable
private fun ImportScreen(state: ImportUiState, onInput: (String) -> Unit, onValidate: () -> Unit) {
    val loading = state.status == ImportStatus.Loading
    Text("Import a recipe", style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold)
    Text("Found something delicious? Paste the post, video, or pin link.", style = MaterialTheme.typography.bodyLarge)
    OutlinedTextField(
        value = state.input, onValueChange = onInput, modifier = Modifier.fillMaxWidth(),
        label = { Text("Recipe link") }, placeholder = { Text("https://www.instagram.com/p/…") },
        minLines = 2, maxLines = 5,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
        isError = state.status is ImportStatus.Error,
        supportingText = { Text("HTTPS links · Instagram, YouTube / Shorts, Pinterest") },
    )
    Button(onClick = onValidate, enabled = !loading, modifier = Modifier.fillMaxWidth()) {
        if (loading) {
            CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
            Spacer(Modifier.width(12.dp))
        }
        Text(if (loading) "Checking link…" else "Import recipe")
    }
    Column(Modifier.semantics { liveRegion = LiveRegionMode.Polite }) {
        when (val status = state.status) {
            is ImportStatus.Error -> Text(status.message, color = MaterialTheme.colorScheme.error)
            is ImportStatus.Validated -> Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("${status.link.platform.displayName} link ready", style = MaterialTheme.typography.titleMedium)
                    Text(status.link.url, style = MaterialTheme.typography.bodyMedium)
                    Text("The link passed local checks. No content was downloaded and no recipe has been created. Recipe extraction is coming later.")
                }
            }
            else -> Unit
        }
    }
    HorizontalDivider()
    Text("Only the link is checked", style = MaterialTheme.typography.titleMedium)
    Text("RecipeBook does not open, scrape, or download the post. Links stay in memory for this session and are not sent to a server.")
}
