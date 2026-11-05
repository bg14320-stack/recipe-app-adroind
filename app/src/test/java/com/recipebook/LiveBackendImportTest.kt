package com.recipebook

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.recipebook.data.*
import com.recipebook.data.extraction.*
import com.recipebook.data.storage.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Live, non-mocked production client -> deployed HTTPS service -> actual permitted source -> Room. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class LiveBackendImportTest {
    @Test fun deployed_service_imports_a_real_source_and_saves_without_invention() = runBlocking {
        val required = System.getenv("RECIPEBOOK_REQUIRE_LIVE") == "true"
        val base = System.getenv("RECIPEBOOK_BACKEND_URL").orEmpty()
        val token = System.getenv("RECIPEBOOK_SERVICE_TOKEN").orEmpty()
        val source = System.getenv("RECIPEBOOK_LIVE_RECIPE_URL").orEmpty()
        val configured = base.isNotBlank() && token.length >= 32 && source.isNotBlank()
        if (required) assertTrue("Live backend URL, service token and permitted source URL must be configured.", configured)
        else assumeTrue("No deployed service credentials/source URL; live extraction is unverified.", configured)
        val result = RecipeLinkValidator().validate(source)
        assertTrue("Live source URL must be valid.", result is LinkValidation.Valid)
        val link = (result as LinkValidation.Valid).link
        assertEquals("The APK default must be the actual deployed service URL.", base.trimEnd('/'), com.recipebook.BuildConfig.RECIPEBOOK_BACKEND_URL.trimEnd('/'))
        val draft = RecipeImportCoordinator().extract(link, BackendSession(base, token))
        assertTrue("The real source must provide a complete recipe; partial metadata is not a pass.", draft.validationErrors().isEmpty())
        assertEquals(link.url, draft.sourceUrl)
        assertTrue(draft.method != "Pasted source text")
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, RecipeDatabase::class.java).allowMainThreadQueries().build()
        try {
            val id = RoomRecipeRepository(db.recipes()).save(draft)
            assertEquals(draft.clean(), db.recipes().get(id)!!.toDraft())
        } finally { db.close() }
    }
}
