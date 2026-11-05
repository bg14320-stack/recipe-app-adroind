package com.recipebook

import com.recipebook.data.*
import com.recipebook.data.extraction.*
import org.junit.Assert.*
import org.junit.Test

class RecipeTextParserTest {
    private val link = RecipeLink("https://youtube.com/watch?v=abcdefghijk", RecipePlatform.YOUTUBE)
    private val parser = RecipeTextParser()

    @Test fun `explicit caption preserves quantities and missing optional information`() {
        val draft = parser.parse("""
            Carrot soup
            Ingredients:
            - 2 carrots
            - salt to taste
            Instructions:
            1. Chop the carrots.
            2. Boil until tender.
        """.trimIndent(), link)
        assertEquals("Carrot soup", draft.title)
        assertEquals(listOf("2 carrots", "salt to taste"), draft.ingredients)
        assertEquals(listOf("Chop the carrots.", "Boil until tender."), draft.instructions)
        assertEquals("", draft.servings)
        assertEquals("", draft.prepTime)
        assertEquals("", draft.attribution)
        assertTrue(draft.validationErrors().isEmpty())
    }

    @Test fun `metadata and inline sections are read without estimates`() {
        val draft = parser.parse("Title: Omelette\nPrep time: 5 minutes\nCooking time: 3 min\nServes: 1–2\nIngredients: 2 eggs\nMethod: Beat and cook.", link)
        assertEquals("Omelette", draft.title)
        assertEquals("5 minutes", draft.prepTime)
        assertEquals("3 min", draft.cookTime)
        assertEquals("1–2", draft.servings)
        assertEquals(listOf("2 eggs"), draft.ingredients)
        assertEquals(listOf("Beat and cook."), draft.instructions)
    }

    @Test fun `unstructured transcript never invents ingredient lists or steps`() {
        val draft = parser.parse("Here is my favourite soup. Watch me make it!", link)
        assertTrue(draft.ingredients.isEmpty())
        assertTrue(draft.instructions.isEmpty())
        assertTrue(draft.validationErrors().isNotEmpty())
    }

    @Test fun `schema Recipe graph supports sections author and permitted image reference`() {
        val draft = parser.parse("""{
          "@graph":[{"@type":"WebPage"},{"@type":["Thing","Recipe"],"name":"Rice",
          "recipeIngredient":["1 cup rice","2 cups water"],
          "recipeInstructions":[{"@type":"HowToSection","itemListElement":[{"@type":"HowToStep","text":"Rinse rice."}]},{"@type":"HowToStep","text":"Simmer."}],
          "prepTime":"PT5M","cookTime":"PT1H15M","recipeYield":["2 servings"],
          "author":{"name":"A cook"},"image":[{"url":"https://images.example/rice.jpg"}]}]
        }""", link)
        assertEquals("Rice", draft.title)
        assertEquals(listOf("Rinse rice.", "Simmer."), draft.instructions)
        assertEquals("5 min", draft.prepTime)
        assertEquals("75 min", draft.cookTime)
        assertEquals("2 servings", draft.servings)
        assertEquals("A cook", draft.attribution)
        assertEquals("https://images.example/rice.jpg", draft.imageUrl)
    }

    @Test(expected = IllegalArgumentException::class) fun `deep JSON is rejected before recursive decoding`() {
        parser.parse("[".repeat(30) + "{}" + "]".repeat(30), link)
    }

    @Test fun `unsafe image references are ignored`() {
        val draft = parser.parse("""{"@type":"Recipe","image":"http://images.example/a.jpg"}""", link)
        assertEquals("", draft.imageUrl)
    }

    @Test(expected = IllegalArgumentException::class) fun `invalid JSON is reported`() { parser.parse("{bad", link) }
    @Test(expected = IllegalArgumentException::class) fun `unrelated JSON is not presented as recipe`() { parser.parse("{}", link) }
    @Test(expected = IllegalArgumentException::class) fun `empty input is rejected`() { parser.parse(" ", link) }
    @Test(expected = IllegalArgumentException::class) fun `oversized input is rejected`() { parser.parse("a".repeat(40001), link) }

    @Test fun `validation requires source-backed fields and rejects oversized or unsafe edits`() {
        val base = RecipeDraft(sourceUrl = link.url, platform = link.platform.name)
        assertEquals(3, base.validationErrors().size)
        val complete = base.copy(title = "Egg", ingredients = listOf("egg"), instructions = listOf("Cook."))
        assertTrue(complete.validationErrors().isEmpty())
        assertTrue(complete.copy(sourceUrl = "https://youtube.com.evil.test/watch?v=123").validationErrors().isNotEmpty())
        assertTrue(complete.copy(platform = "INSTAGRAM").validationErrors().isNotEmpty())
        assertTrue(complete.copy(imageUrl = "https://user:password@host.test/a").validationErrors().isNotEmpty())
        assertTrue(complete.copy(ingredients = listOf("a".repeat(2001))).validationErrors().isNotEmpty())
    }

    @Test fun `parser works with every supported platform and source URL is retained`() {
        listOf(RecipeLink("https://instagram.com/reel/abc/", RecipePlatform.INSTAGRAM), RecipeLink("https://pin.it/abc", RecipePlatform.PINTEREST), link).forEach {
            val draft = parser.parse("Egg\nIngredients:\negg\nSteps:\nCook.", it)
            assertEquals(it.url, draft.sourceUrl)
            assertEquals(it.platform.name, draft.platform)
            assertTrue(draft.validationErrors().isEmpty())
        }
    }
}
