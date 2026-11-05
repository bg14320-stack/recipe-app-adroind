package com.recipebook.data

/** Only platform and validated URL are kept in memory. No content is fetched. */
data class RecipeLink(val url: String, val platform: RecipePlatform)

enum class RecipePlatform(val displayName: String) {
    INSTAGRAM("Instagram"), YOUTUBE("YouTube"), PINTEREST("Pinterest"), WEBSITE("Recipe website")
}

sealed interface LinkValidation {
    data class Valid(val link: RecipeLink) : LinkValidation
    data class Invalid(val message: String) : LinkValidation
}
