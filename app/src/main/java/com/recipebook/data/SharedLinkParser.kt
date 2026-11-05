package com.recipebook.data

/** Sharing apps may prepend a title or caption. Manual input remains a single URL. */
class SharedLinkParser {
    private val urlPattern = Regex("(?<![\\p{L}\\p{N}_/])https?://[^\\s<>]+", RegexOption.IGNORE_CASE)

    fun inputFrom(text: String?): String {
        val input = text.orEmpty().trim()
        // Bound parsing of untrusted external payloads. Validator reports oversized input.
        if (input.length > 16_384) return input
        val candidates = urlPattern.findAll(input).take(2).toList()
        // Preserve missing/ambiguous input so the validator rejects it with useful feedback.
        return if (candidates.size == 1) candidates.single().value else input
    }
}
