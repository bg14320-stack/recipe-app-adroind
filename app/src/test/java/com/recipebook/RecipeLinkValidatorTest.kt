package com.recipebook

import com.recipebook.data.*
import org.junit.Assert.*
import org.junit.Test

class RecipeLinkValidatorTest {
    private val validator = RecipeLinkValidator()

    @Test fun `supported links identify platforms`() {
        val cases = mapOf(
            "https://www.instagram.com/p/ABC/" to RecipePlatform.INSTAGRAM,
            "https://instagram.com/reel/ABC/" to RecipePlatform.INSTAGRAM,
            "https://www.youtube.com/watch?v=abc123" to RecipePlatform.YOUTUBE,
            "https://youtube.com/shorts/abc123" to RecipePlatform.YOUTUBE,
            "https://m.youtube.com/watch?v=abc123" to RecipePlatform.YOUTUBE,
            "https://youtu.be/abc123" to RecipePlatform.YOUTUBE,
            "https://www.pinterest.com/pin/123456/" to RecipePlatform.PINTEREST,
            "https://pinterest.com/pin/123456/" to RecipePlatform.PINTEREST,
            "https://pin.it/abc123" to RecipePlatform.PINTEREST,
        )
        cases.forEach { (url, platform) ->
            val result = validator.validate(url)
            assertTrue(url, result is LinkValidation.Valid)
            assertEquals(platform, (result as LinkValidation.Valid).link.platform)
        }
    }

    @Test fun `trims input and normalizes case without tracking`() {
        val result = validator.validate("  HTTPS://WWW.INSTAGRAM.COM/p/ABC/?igsh=secret#fragment  ") as LinkValidation.Valid
        assertEquals("https://www.instagram.com/p/ABC/", result.link.url)
    }

    @Test fun `keeps youtube identifier but removes tracking`() {
        val result = validator.validate("https://youtube.com/watch?si=tracking&v=abc123&t=20") as LinkValidation.Valid
        assertEquals("https://youtube.com/watch?v=abc123", result.link.url)
    }

    @Test fun `recipe website URLs are routed without losing meaningful query parameters`() {
        val result = validator.validate("https://www.example.com/recipe?p=42&utm_source=tracking#part") as LinkValidation.Valid
        assertEquals(RecipePlatform.WEBSITE, result.link.platform)
        assertEquals("https://www.example.com/recipe?p=42", result.link.url)
        listOf("https://127.0.0.1/recipe", "https://localhost/recipe", "https://host.internal/recipe", "https://pin.it.evil.com/recipe").forEach(::assertInvalid)
    }

    @Test fun `missing input is rejected`() {
        listOf("", " ", "\n\t").forEach(::assertInvalid)
    }

    @Test fun `unsupported domains are rejected`() {
        listOf("https://tiktok.com/video/123", "https://pinterest.co.uk/pin/123").forEach(::assertInvalid)
    }

    @Test fun `lookalikes user info and unusual ports are rejected`() {
        listOf(
            "https://instagram.com.evil.com/p/abc", "https://evilinstagram.com/p/abc",
            "https://youtube.com@evil.com/watch?v=123", "https://evil.com@youtube.com/watch?v=123",
            "https://www.youtube.com.evil.test/shorts/abc", "https://pinterest.com.evil.test/pin/123",
            "https://instagrаm.com/p/abc", "https://xn--instagrm-7fg.com/p/abc",
            "https://instagram.com./p/abc", "https://instagram.com:443/p/abc",
            "https://instagram.com:/p/abc", "https://%69nstagram.com/p/abc",
            "https://instagram.com\\@evil.com/p/abc", "https://instagram.com%2fevil.com/p/abc",
        ).forEach(::assertInvalid)
    }

    @Test fun `malformed insecure and multiple links are rejected`() {
        listOf(
            "not a url", "www.youtube.com/watch?v=abc", "http://youtube.com/watch?v=abc",
            "javascript:alert(1)", "file:///recipe", "https:///pin/123", "https://",
            "https://youtube.com/watch?v=%zz", "https://instagram.com/p/a\nb",
            "https://instagram.com/p/a https://youtu.be/b", "Look at this https://youtu.be/a",
            "https://youtube.com/watch?v=abc\u0000", "https://instagram.com/p/" + "a".repeat(4096),
        ).forEach(::assertInvalid)
    }

    @Test fun `homepages and youtube watch without id are rejected`() {
        listOf("https://instagram.com", "https://pinterest.com/", "https://youtube.com/watch", "https://youtube.com/watch?v=").forEach(::assertInvalid)
    }

    private fun assertInvalid(url: String) {
        assertTrue("Expected rejection: $url", validator.validate(url) is LinkValidation.Invalid)
    }
}
