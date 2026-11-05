package com.recipebook.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val LightColors = lightColorScheme(
    primary = Color(0xFF245C44), secondary = Color(0xFF695B36),
    background = Color(0xFFF8FAF5), surface = Color(0xFFF8FAF5),
)
private val DarkColors = darkColorScheme(
    primary = Color(0xFFA0D3B5), secondary = Color(0xFFD8C695),
    background = Color(0xFF111510), surface = Color(0xFF111510),
)

@Composable
fun RecipeBookTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) DarkColors else LightColors, content = content)
}
