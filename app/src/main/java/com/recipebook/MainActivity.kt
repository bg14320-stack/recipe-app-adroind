package com.recipebook

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.recipebook.data.settings.SecureBackendSessionStore
import com.recipebook.data.storage.RecipeDatabase
import com.recipebook.data.storage.RoomRecipeRepository
import com.recipebook.ui.RecipeViewModel
import com.recipebook.ui.ImportViewModel
import com.recipebook.ui.RecipeBookApp
import com.recipebook.ui.theme.RecipeBookTheme

class MainActivity : ComponentActivity() {
    private val importViewModel: ImportViewModel by viewModels()
    private val recipes: RecipeViewModel by viewModels {
        object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                require(modelClass.isAssignableFrom(RecipeViewModel::class.java))
                return RecipeViewModel(RoomRecipeRepository(RecipeDatabase.get(applicationContext).recipes()),
                    sessionStore = SecureBackendSessionStore(applicationContext, BuildConfig.RECIPEBOOK_BACKEND_URL)) as T
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) handleShare(intent)
        setContent {
            RecipeBookTheme { RecipeBookApp(importViewModel, recipes) }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleShare(intent)
    }

    private fun handleShare(intent: Intent?) {
        if (intent?.action == Intent.ACTION_SEND && intent.type == "text/plain") {
            importViewModel.receiveSharedText(intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString())
            recipes.pastedText.value = ""
            recipes.importUrl(importViewModel.state.value.input)
            // Do not retain the external payload in the activity's Intent.
            intent.removeExtra(Intent.EXTRA_TEXT)
        }
    }
}
