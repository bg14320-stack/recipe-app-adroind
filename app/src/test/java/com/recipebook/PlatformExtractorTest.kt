package com.recipebook

import com.recipebook.data.*
import com.recipebook.data.extraction.*
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

class PlatformExtractorTest {
    private val link = RecipeLink("https://youtu.be/abcdefghijk", RecipePlatform.YOUTUBE)
    private val session = BackendSession("https://service.example", "session-token")

    @Test fun `unconfigured service never pretends extraction succeeded`() = runTest {
        var called = false
        val service = object : SourceContentService {
            override suspend fun fetch(link: RecipeLink, session: BackendSession): SourceContent { called = true; error("unexpected") }
        }
        try { RecipeImportCoordinator(service).extract(link, BackendSession()); fail("Expected configuration requirement") }
        catch (_: IllegalArgumentException) { }
        assertFalse(called)
    }

    @Test fun `official source text passes same parser and retains provenance`() = runTest {
        val service = object : SourceContentService {
            override suspend fun fetch(link: RecipeLink, session: BackendSession) = SourceContent("Ingredients:\n1 egg\nSteps:\nCook.", "Egg", "Chef")
        }
        val draft = RecipeImportCoordinator(service).extract(link, session)
        assertEquals("Official API source text", draft.method)
        assertEquals("Egg", draft.title)
        assertEquals("Chef", draft.attribution)
        assertTrue(draft.validationErrors().isEmpty())
    }

    @Test fun `platform adapter rejects wrong platform`() = runTest {
        val service = object : SourceContentService {
            override suspend fun fetch(link: RecipeLink, session: BackendSession): SourceContent = error("unexpected")
        }
        try { InstagramExtractor(service).extract(link, session); fail("Expected platform mismatch") }
        catch (_: IllegalArgumentException) { }
    }

    @Test fun `service requires HTTPS credentials-free URL and nonempty token`() {
        assertTrue(session.isConfigured())
        listOf("http://service.example", "https://user:secret@service.example", "https://service.example?token=secret", "https://service.example#fragment").forEach {
            assertFalse(BackendSession(it, "token").isConfigured())
        }
        assertFalse(BackendSession("https://service.example", "").isConfigured())
        assertFalse(BackendSession("https://service.example", "x\r\nheader").isConfigured())
    }
}
