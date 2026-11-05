package com.recipebook.ui

import android.content.ActivityNotFoundException
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.recipebook.data.extraction.*
import com.recipebook.data.storage.RecipeEntity

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecipeBookApp(imports: ImportViewModel, recipes: RecipeViewModel) {
    val importState by imports.state.collectAsStateWithLifecycle()
    val catalog by recipes.state.collectAsStateWithLifecycle()
    val saved by recipes.recipes.collectAsStateWithLifecycle()
    val query by recipes.query.collectAsStateWithLifecycle()
    BackHandler(catalog.screen != RecipeScreen.HOME) {
        if (catalog.screen == RecipeScreen.PREVIEW) recipes.backFromPreview() else recipes.home()
    }
    Scaffold(
        topBar = { TopAppBar(title = { Text("RecipeBook", fontWeight = FontWeight.Bold) }, navigationIcon = {
            if (catalog.screen != RecipeScreen.HOME) TextButton(onClick = {
                if (catalog.screen == RecipeScreen.PREVIEW) recipes.backFromPreview() else recipes.home()
            }) { Text("Back") }
        }) },
        bottomBar = {
            NavigationBar {
                NavigationBarItem(selected = catalog.screen == RecipeScreen.HOME, onClick = recipes::home, icon = { Text("⌂") }, label = { Text("My recipes") })
                NavigationBarItem(selected = catalog.screen == RecipeScreen.IMPORT || catalog.screen == RecipeScreen.PREVIEW,
                    onClick = recipes::showImport, icon = { Text("+") }, label = { Text("Import") })
            }
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            Column(Modifier.widthIn(max = 840.dp).fillMaxSize().imePadding().padding(horizontal = 20.dp)) {
                Status(catalog)
                when (catalog.screen) {
                    RecipeScreen.HOME -> HomeScreen(saved, query, { recipes.query.value = it }, recipes::open, recipes::showImport)
                    RecipeScreen.IMPORT -> ImportScreen(importState, imports, recipes, catalog)
                    RecipeScreen.PREVIEW -> catalog.draft?.let { DraftEditor(it, catalog.busy, recipes::edit, recipes::save) }
                    RecipeScreen.DETAIL -> catalog.selected?.let { RecipeDetail(it, recipes, catalog.busy) }
                }
            }
        }
    }
}

@Composable
private fun Status(state: CatalogState) {
    Column(Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite }) {
        if (state.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (state.message.isNotBlank()) Text(state.message, modifier = Modifier.padding(vertical = 8.dp), color = MaterialTheme.colorScheme.primary)
        if (state.error.isNotBlank() && !(state.screen == RecipeScreen.IMPORT && state.automatic.issue != null)) Text(state.error, modifier = Modifier.padding(vertical = 8.dp), color = MaterialTheme.colorScheme.error)
    }
}

@Composable
private fun HomeScreen(saved: List<RecipeEntity>, query: String, search: (String) -> Unit, open: (RecipeEntity) -> Unit, onImport: () -> Unit) {
    Text("Your recipe collection", style = MaterialTheme.typography.headlineMedium)
    Text("Saved on this device. No account required.", modifier = Modifier.padding(vertical = 8.dp))
    Button(onClick = onImport, modifier = Modifier.fillMaxWidth()) { Text("Import a recipe") }
    OutlinedTextField(value = query, onValueChange = search, label = { Text("Search titles or ingredients") }, singleLine = true, modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp))
    LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(bottom = 20.dp)) {
        if (saved.isEmpty()) item {
            OutlinedCard(Modifier.fillMaxWidth()) {
                Text(if (query.isBlank()) "No saved recipes yet. Import a social recipe link to start your collection." else "No matching recipes.", Modifier.padding(20.dp))
            }
        }
        items(saved, key = { it.id }) { recipe ->
            Card(onClick = { open(recipe) }, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(recipe.title, style = MaterialTheme.typography.titleLarge)
                    Text("${recipe.ingredients.size} ingredients · ${recipe.instructions.size} steps")
                    Text(recipe.platform.lowercase().replaceFirstChar(Char::uppercase), style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}

@Composable
private fun ImportScreen(state: ImportUiState, imports: ImportViewModel, recipes: RecipeViewModel, catalog: CatalogState) {
    val text by recipes.pastedText.collectAsStateWithLifecycle()
    val fallback by recipes.showManualFallback.collectAsStateWithLifecycle()
    val savedUrl by recipes.connectionUrl.collectAsStateWithLifecycle()
    var settings by remember { mutableStateOf(false) }
    var endpoint by remember(savedUrl) { mutableStateOf(savedUrl) }
    var token by remember { mutableStateOf("") }
    val attempt = catalog.automatic
    Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text("Import a recipe", style = MaterialTheme.typography.headlineMedium)
        Text("Paste an Instagram post/Reel, YouTube video/Short, Pinterest Pin, or approved recipe-website link. RecipeBook will request accessible source text and extract only details present in it.")
        OutlinedTextField(value = state.input, onValueChange = { imports.updateInput(it); recipes.inputChanged() }, label = { Text("Source URL") },
            modifier = Modifier.fillMaxWidth(), maxLines = 4, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
            isError = attempt.issue?.code == "invalid_url" || state.status is ImportStatus.Error)
        Button(onClick = { imports.validate(); recipes.importUrl(state.input) }, enabled = !catalog.busy, modifier = Modifier.fillMaxWidth()) {
            Text(if (catalog.busy) "Importing…" else "Import recipe automatically")
        }
        if (catalog.busy) Text("Contacting the configured service. A recipe is not considered extracted until required fields are present.", style = MaterialTheme.typography.bodySmall)
        attempt.issue?.let { problem ->
            OutlinedCard(Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite }) {
                Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(if (attempt.stage == AutomaticStage.INCOMPLETE) "Source text is incomplete" else "Automatic import could not finish", style = MaterialTheme.typography.titleMedium)
                    Text(problem.explanation, color = MaterialTheme.colorScheme.error)
                    Text(problem.remedy)
                    attempt.missing.forEach { Text(it) }
                    if (catalog.draft != null) OutlinedButton(onClick = recipes::reviewPartial) { Text("Review partial source details") }
                    if (attempt.link != null && !fallback) TextButton(onClick = recipes::useManualFallback) { Text("Use pasted source text as fallback") }
                }
            }
        }
        if (fallback) attempt.link?.let { link ->
            Text("Manual fallback · ${link.platform.displayName}", style = MaterialTheme.typography.titleMedium)
            OutlinedTextField(value = text, onValueChange = { recipes.pastedText.value = it }, modifier = Modifier.fillMaxWidth(),
                label = { Text("Permitted caption / transcript / recipe text") }, minLines = 7, maxLines = 16,
                supportingText = { Text("Use Ingredients: and Instructions: headings or schema.org Recipe JSON. Missing details stay missing. Maximum 40,000 characters.") })
            OutlinedButton(onClick = { recipes.parse(text, link) }, enabled = !catalog.busy, modifier = Modifier.fillMaxWidth()) { Text("Extract pasted fallback text") }
        }
        TextButton(onClick = { settings = !settings }) { Text(if (settings) "Hide import connection" else "Import connection") }
        if (settings) {
            Text("Automatic import requires a deployed HTTPS service with approved platform access. Its address can be supplied by the app publisher. When you tap Import or share a link to RecipeBook, that URL is sent to this service. Platform API keys stay on the server.")
            OutlinedTextField(value = endpoint, onValueChange = { endpoint = it }, label = { Text("HTTPS service base URL") }, readOnly = com.recipebook.BuildConfig.RECIPEBOOK_BACKEND_URL.isNotBlank(), modifier = Modifier.fillMaxWidth(), singleLine = true)
            OutlinedTextField(value = token, onValueChange = { token = it }, label = { Text("Service access token") },
                visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password), singleLine = true, modifier = Modifier.fillMaxWidth(),
                supportingText = { Text("Stored encrypted using Android Keystore. Leave blank to retain the token for this same service; a different address requires its own token.") })
            Button(onClick = { if (recipes.configureBackend(endpoint, token)) token = "" }) { Text("Save import connection") }
            TextButton(onClick = { recipes.clearBackend(); token = "" }) { Text("Remove saved connection") }
        }
    }
}

@Composable
private fun DraftEditor(draft: RecipeDraft, busy: Boolean, edit: ((RecipeDraft) -> RecipeDraft) -> Unit, save: () -> Unit) {
    Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text("Review your recipe", style = MaterialTheme.typography.headlineMedium)
        Text("${draft.method}${if (draft.editedByUser) " · edited by you" else ""}. No AI-generated suggestions.")
        Text("Keep only details supported by the source. Unknown quantities, times, or servings can stay blank; title, ingredients, and instructions are required.")
        EditorField("Title", draft.title, busy) { value -> edit { it.copy(title = value) } }
        EditorField("Ingredients and quantities — one per line", draft.ingredients.joinToString("\n"), busy, true) { value -> edit { it.copy(ingredients = value.lines()) } }
        EditorField("Instructions — one step per line", draft.instructions.joinToString("\n"), busy, true) { value -> edit { it.copy(instructions = value.lines()) } }
        EditorField("Preparation time (optional)", draft.prepTime, busy) { value -> edit { it.copy(prepTime = value) } }
        EditorField("Cooking time (optional)", draft.cookTime, busy) { value -> edit { it.copy(cookTime = value) } }
        EditorField("Servings (optional)", draft.servings, busy) { value -> edit { it.copy(servings = value) } }
        EditorField("Creator / attribution (optional)", draft.attribution, busy) { value -> edit { it.copy(attribution = value) } }
        EditorField("Permitted HTTPS image URL (optional)", draft.imageUrl, busy) { value -> edit { it.copy(imageUrl = value) } }
        Text("Images are not copied or loaded automatically. Only add an image you have permission to use.", style = MaterialTheme.typography.bodySmall)
        Text("Source: ${draft.sourceUrl}", style = MaterialTheme.typography.bodySmall)
        Button(onClick = save, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text(if (busy) "Saving…" else "Save recipe on this device") }
    }
}

@Composable
private fun EditorField(label: String, value: String, busy: Boolean, multiline: Boolean = false, onValue: (String) -> Unit) {
    OutlinedTextField(value = value, onValueChange = onValue, label = { Text(label) }, enabled = !busy,
        modifier = Modifier.fillMaxWidth(), minLines = if (multiline) 4 else 1, maxLines = if (multiline) 15 else 3)
}

@Composable
private fun RecipeDetail(recipe: RecipeEntity, model: RecipeViewModel, busy: Boolean) {
    var confirmDelete by remember { mutableStateOf(false) }
    var showImage by remember(recipe.id) { mutableStateOf(false) }
    val browser = LocalUriHandler.current
    val context = LocalContext.current
    Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text(recipe.title, style = MaterialTheme.typography.headlineLarge)
        Text("${recipe.method}${if (recipe.editedByUser) " · edited by you" else ""}", style = MaterialTheme.typography.labelLarge)
        if (recipe.attribution.isNotBlank()) Text("By ${recipe.attribution}")
        listOf("Preparation" to recipe.prepTime, "Cooking" to recipe.cookTime, "Servings" to recipe.servings).forEach { (label, value) ->
            if (value.isNotBlank()) Text("$label: $value")
        }
        if (isSafeImageUrl(recipe.imageUrl)) {
            if (showImage) {
                var imageFailed by remember(recipe.imageUrl) { mutableStateOf(false) }
                AsyncImage(model = recipe.imageUrl, contentDescription = "Source image for ${recipe.title}",
                    onError = { imageFailed = true }, modifier = Modifier.fillMaxWidth().height(220.dp))
                if (imageFailed) Text("The source image could not be loaded. The saved recipe is still available.")
            } else OutlinedButton(onClick = { showImage = true }) { Text("Load permitted image (contacts image host)") }
        }
        Text("Ingredients", style = MaterialTheme.typography.titleLarge)
        recipe.ingredients.forEach { Text("• $it") }
        Text("Instructions", style = MaterialTheme.typography.titleLarge)
        recipe.instructions.forEachIndexed { index, step -> Text("${index + 1}. $step") }
        Text(recipe.sourceUrl, style = MaterialTheme.typography.bodySmall)
        OutlinedButton(onClick = {
            try { browser.openUri(recipe.sourceUrl) }
            catch (_: ActivityNotFoundException) { Toast.makeText(context, "No browser is available.", Toast.LENGTH_SHORT).show() }
            catch (_: IllegalArgumentException) { Toast.makeText(context, "The source link could not be opened.", Toast.LENGTH_SHORT).show() }
        }) { Text("Open original source") }
        Button(onClick = model::editSaved, enabled = !busy) { Text("Edit recipe") }
        TextButton(onClick = { confirmDelete = true }, enabled = !busy) { Text("Delete recipe") }
    }
    if (confirmDelete) AlertDialog(onDismissRequest = { confirmDelete = false },
        title = { Text("Delete this saved recipe?") }, text = { Text("This removes it from this device. It does not remove the original post.") },
        confirmButton = { TextButton(onClick = { confirmDelete = false; model.deleteSelected() }) { Text("Delete") } },
        dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } })
}
