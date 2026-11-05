package com.recipebook.data.extraction

import com.recipebook.data.LinkValidation
import com.recipebook.data.RecipeLinkValidator
import java.net.URI

/** Text is kept verbatim where possible. Missing quantities/times are never estimated. */
data class RecipeDraft(
    val title: String = "",
    val ingredients: List<String> = emptyList(),
    val instructions: List<String> = emptyList(),
    val prepTime: String = "",
    val cookTime: String = "",
    val servings: String = "",
    val sourceUrl: String,
    val platform: String,
    val attribution: String = "",
    val imageUrl: String = "",
    val method: String = "Pasted source text",
    val editedByUser: Boolean = false,
) {
    fun validationErrors(): List<String> = buildList {
        if (title.isBlank()) add("Add a recipe title.")
        if (ingredients.none { it.isNotBlank() }) add("Add at least one ingredient from the source.")
        if (instructions.none { it.isNotBlank() }) add("Add at least one cooking instruction from the source.")
        if (title.length > 200) add("Keep the title under 200 characters.")
        if (ingredients.size > 200 || instructions.size > 200 ||
            (ingredients + instructions).any { it.length > 2000 } ||
            (ingredients + instructions).sumOf { it.length } > 40_000) add("Recipe text is too long.")
        if (listOf(prepTime, cookTime, servings).any { it.length > 100 } || attribution.length > 300) {
            add("Times, servings, or attribution are too long.")
        }
        val result = RecipeLinkValidator().validate(sourceUrl)
        if (result !is LinkValidation.Valid || result.link.platform.name != platform) add("A valid, matching source link is required.")
        if (imageUrl.isNotBlank() && !isSafeImageUrl(imageUrl)) add("Use an HTTPS image URL without credentials.")
    }

    fun clean() = copy(
        title = title.trim(), ingredients = ingredients.map(String::trim).filter(String::isNotEmpty),
        instructions = instructions.map(String::trim).filter(String::isNotEmpty),
        prepTime = prepTime.trim(), cookTime = cookTime.trim(), servings = servings.trim(),
        attribution = attribution.trim(), imageUrl = imageUrl.trim(),
    )
}

fun isSafeImageUrl(value: String): Boolean = try {
    val uri = URI(value)
    value.length <= 2048 && uri.scheme == "https" && !uri.host.isNullOrBlank() &&
        uri.rawUserInfo == null && uri.port == -1 && value.none { it.isISOControl() || it.isWhitespace() }
} catch (_: Exception) { false }
