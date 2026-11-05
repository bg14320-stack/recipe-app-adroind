package com.recipebook.data.extraction

import com.recipebook.data.RecipeLink
import kotlinx.serialization.json.*
import java.time.Duration

/** Deterministic parser: explicit sections or schema.org Recipe JSON, never AI guesses. */
class RecipeTextParser {
    fun parse(text: String, link: RecipeLink, titleHint: String = "", author: String = "", image: String = "", method: String = "Pasted source text"): RecipeDraft {
        require(text.length <= 40_000) { "Paste at most 40,000 characters at a time." }
        require(text.isNotBlank()) { "Paste a caption, transcript, recipe text, or Recipe JSON first." }
        var draft = RecipeDraft(sourceUrl = link.url, platform = link.platform.name, method = method)
        val trimmed = text.trim()
        if (trimmed.startsWith("{") || trimmed.startsWith("[")) {
            checkJsonDepth(trimmed)
            val element = try { Json.parseToJsonElement(trimmed) } catch (_: Exception) {
                throw IllegalArgumentException("This JSON is malformed. Paste valid Recipe JSON or plain recipe text.")
            }
            val recipe = findRecipe(element, 0)
                ?: throw IllegalArgumentException("No schema.org Recipe object was found in this JSON.")
            draft = draft.copy(
                title = scalar(recipe["name"]), ingredients = strings(recipe["recipeIngredient"]),
                instructions = steps(recipe["recipeInstructions"]),
                prepTime = time(scalar(recipe["prepTime"])), cookTime = time(scalar(recipe["cookTime"])),
                servings = strings(recipe["recipeYield"]).joinToString(", "),
                attribution = authorName(recipe["author"]), imageUrl = imageUrl(recipe["image"]),
            )
        } else {
            val ingredients = mutableListOf<String>()
            val instructions = mutableListOf<String>()
            var section = ""
            var title = ""
            var prep = ""; var cook = ""; var servings = ""
            val heading = Regex("^(ingredients?|what you need|instructions?|directions?|method|steps?|notes?|nutrition)\\s*:?(.*)$", RegexOption.IGNORE_CASE)
            val metadata = Regex("^(title|prep(?:aration)? time|cook(?:ing)? time|servings|serves)\\s*:\\s*(.*)$", RegexOption.IGNORE_CASE)
            for (raw in text.lines()) {
                val line = raw.trim().removePrefix("# ").trim()
                if (line.isEmpty()) continue
                val meta = metadata.matchEntire(line)
                if (meta != null) {
                    val key = meta.groupValues[1].lowercase(); val value = meta.groupValues[2].trim()
                    when {
                        key == "title" -> title = value
                        key.startsWith("prep") -> prep = value
                        key.startsWith("cook") -> cook = value
                        else -> servings = value
                    }
                    continue
                }
                // Require a standalone heading or colon; avoid treating ordinary sentences as sections.
                val h = heading.matchEntire(line)?.takeIf { it.groupValues[2].isBlank() || ':' in line }
                var content = line
                if (h != null) {
                    val key = h.groupValues[1].lowercase()
                    section = when {
                        key.startsWith("ingredient") || key == "what you need" -> "ingredients"
                        key.startsWith("note") || key == "nutrition" -> ""
                        else -> "instructions"
                    }
                    content = h.groupValues[2].trim().removePrefix(":").trim()
                    if (content.isEmpty()) continue
                }
                val clean = content.replace(Regex("^(?:[-*•]|\\d+[.)])\\s+"), "").trim()
                when (section) {
                    "ingredients" -> ingredients.add(clean)
                    "instructions" -> instructions.add(clean)
                    else -> if (title.isEmpty() && h == null && !line.startsWith("http") && !line.startsWith("#")) title = clean
                }
            }
            draft = draft.copy(title = title, ingredients = ingredients, instructions = instructions, prepTime = prep, cookTime = cook, servings = servings)
        }
        return draft.copy(
            title = draft.title.ifBlank { titleHint.take(200) },
            attribution = draft.attribution.ifBlank { author.take(300) },
            imageUrl = draft.imageUrl.ifBlank { image.takeIf(::isSafeImageUrl).orEmpty() },
        ).clean()
    }

    private fun checkJsonDepth(text: String) {
        var depth = 0
        var quoted = false
        var escaped = false
        for (char in text) {
            if (quoted) {
                if (escaped) escaped = false
                else if (char == '\\') escaped = true
                else if (char == '"') quoted = false
            } else when (char) {
                '"' -> quoted = true
                '{', '[' -> { depth++; require(depth <= 20) { "This Recipe JSON is nested too deeply." } }
                '}', ']' -> depth--
            }
        }
    }

    private fun findRecipe(e: JsonElement, depth: Int): JsonObject? {
        if (depth > 10) return null
        if (e is JsonObject) {
            if (strings(e["@type"]).any { it == "Recipe" || it == "https://schema.org/Recipe" || it == "http://schema.org/Recipe" }) return e
            return e.values.firstNotNullOfOrNull { findRecipe(it, depth + 1) }
        }
        return (e as? JsonArray)?.firstNotNullOfOrNull { findRecipe(it, depth + 1) }
    }
    private fun scalar(e: JsonElement?): String = (e as? JsonPrimitive)?.takeUnless { it is JsonNull }?.content.orEmpty().trim()
    private fun strings(e: JsonElement?): List<String> = when (e) {
        is JsonArray -> e.mapNotNull { scalar(it).takeIf(String::isNotBlank) }
        is JsonPrimitive -> listOfNotNull(scalar(e).takeIf(String::isNotBlank))
        else -> emptyList()
    }
    private fun steps(e: JsonElement?, depth: Int = 0): List<String> {
        if (depth > 10) return emptyList()
        return when (e) {
            is JsonArray -> e.flatMap { steps(it, depth + 1) }
            is JsonObject -> if (e["itemListElement"] != null) steps(e["itemListElement"], depth + 1) else listOfNotNull(scalar(e["text"]).takeIf(String::isNotBlank))
            is JsonPrimitive -> scalar(e).lines().filter(String::isNotBlank)
            else -> emptyList()
        }
    }
    private fun authorName(e: JsonElement?): String = when (e) {
        is JsonObject -> scalar(e["name"])
        is JsonArray -> e.map(::authorName).filter(String::isNotBlank).joinToString(", ")
        else -> scalar(e)
    }
    private fun imageUrl(e: JsonElement?): String {
        val value = when (e) {
            is JsonObject -> scalar(e["url"])
            is JsonArray -> e.firstNotNullOfOrNull { imageUrl(it).takeIf(String::isNotBlank) }.orEmpty()
            else -> scalar(e)
        }
        return value.takeIf(::isSafeImageUrl).orEmpty()
    }
    private fun time(value: String): String = try {
        val d = Duration.parse(value)
        if (d.isNegative) value else if (d.toMinutes() > 0) "${d.toMinutes()} min" else value
    } catch (_: Exception) { value }
}
