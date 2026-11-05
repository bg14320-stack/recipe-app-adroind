package com.recipebook

import com.recipebook.data.*
import org.junit.Assert.*
import org.junit.Test

class SharedLinkParserTest {
    private val parser = SharedLinkParser()
    private val validator = RecipeLinkValidator()

    @Test fun `pinterest caption and youtube title extract one URL`() {
        assertEquals("https://pin.it/abc", parser.inputFrom("Take a look! 📌 https://pin.it/abc"))
        assertEquals("https://youtu.be/abc", parser.inputFrom("My recipe\nhttps://youtu.be/abc"))
    }

    @Test fun `multiple URLs remain invalid`() {
        val input = parser.inputFrom("https://youtu.be/abc https://pin.it/def")
        assertTrue(validator.validate(input) is LinkValidation.Invalid)
    }

    @Test fun `missing URL remains invalid`() {
        assertTrue(validator.validate(parser.inputFrom(null)) is LinkValidation.Invalid)
        assertTrue(validator.validate(parser.inputFrom("Just a caption")) is LinkValidation.Invalid)
    }

    @Test fun `captions do not bypass host validation`() {
        listOf("Recipe https://youtube.com.evil.test/watch?v=123", "Recipe https://youtube.com@evil.test/watch?v=123").forEach {
            assertTrue(validator.validate(parser.inputFrom(it)) is LinkValidation.Invalid)
        }
    }

    @Test fun `oversized external payload is rejected`() {
        assertTrue(validator.validate(parser.inputFrom("x".repeat(17000) + " https://youtu.be/abc")) is LinkValidation.Invalid)
    }
}
