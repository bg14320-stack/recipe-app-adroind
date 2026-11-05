package com.recipebook

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import com.recipebook.ui.ImportViewModel
import com.recipebook.ui.RecipeBookApp
import com.recipebook.ui.theme.RecipeBookTheme
import kotlinx.coroutines.flow.MutableStateFlow

class MainActivity : ComponentActivity() {
    private val importViewModel: ImportViewModel by viewModels()
    private val showImport = MutableStateFlow<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) handleShare(intent)
        setContent {
            RecipeBookTheme { RecipeBookApp(importViewModel, showImport) }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleShare(intent)
    }

    private fun handleShare(intent: Intent?) {
        if (intent?.action == Intent.ACTION_SEND && intent.type == "text/plain") {
            showImport.value = java.util.UUID.randomUUID().toString()
            importViewModel.receiveSharedText(intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString())
            // Do not retain the external payload in the activity's Intent.
            intent.removeExtra(Intent.EXTRA_TEXT)
        }
    }
}
