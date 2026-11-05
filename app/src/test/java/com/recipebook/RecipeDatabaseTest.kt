package com.recipebook

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.recipebook.data.extraction.RecipeDraft
import com.recipebook.data.extraction.RecipeTextParser
import com.recipebook.data.RecipeLink
import com.recipebook.data.RecipePlatform
import com.recipebook.data.storage.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class RecipeDatabaseTest {
    private lateinit var db: RecipeDatabase
    private lateinit var repo: RoomRecipeRepository
    private lateinit var context: Context
    private val draft = RecipeDraft(title = "Carrot soup", ingredients = listOf("2 carrots", "salt to taste"), instructions = listOf("Chop.", "Boil."),
        sourceUrl = "https://youtu.be/abcdefghijk", platform = "YOUTUBE", attribution = "A cook")
    @Before fun setup() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, RecipeDatabase::class.java).allowMainThreadQueries().build()
        repo = RoomRecipeRepository(db.recipes())
    }
    @After fun teardown() { db.close() }

    @Test fun `manual source extraction to persisted catalogue works for all platforms`() = runBlocking {
        val links = listOf(
            RecipeLink("https://instagram.com/reel/abc/", RecipePlatform.INSTAGRAM),
            RecipeLink("https://youtu.be/abcdefghijk", RecipePlatform.YOUTUBE),
            RecipeLink("https://pinterest.com/pin/12345/", RecipePlatform.PINTEREST),
        )
        for (link in links) {
            val parsed = RecipeTextParser().parse("Eggs\nIngredients:\n2 eggs\nInstructions:\nCook until set.", link)
            val id = repo.save(parsed)
            assertEquals(parsed, db.recipes().get(id)!!.toDraft())
        }
        val saved = repo.observe("eggs").first()
        assertEquals(3, saved.size)
        assertTrue(saved.all { it.ingredients == listOf("2 eggs") && it.method == "Pasted source text" })
        saved.forEach { repo.delete(it.id) }
        assertTrue(repo.observe("").first().isEmpty())
    }

    @Test fun `website metadata preserves source quantities units and servings in Room`() = runBlocking {
        val source = RecipeLink("https://www.example.com/recipes/rice", RecipePlatform.WEBSITE)
        val parsed = RecipeTextParser().parse("""{"@type":"Recipe","name":"Rice","recipeIngredient":["1½ cups rice","2 cups water"],"recipeInstructions":["Simmer until cooked."],"recipeYield":"2 servings"}""", source, method = "Website structured recipe metadata")
        val id = repo.save(parsed)
        assertEquals(parsed, db.recipes().get(id)!!.toDraft())
        assertEquals("2 servings", repo.observe("rice").first().single().servings)
    }

    @Test fun `insert and query preserve recipe quantities instructions attribution`() = runBlocking {
        val id = repo.save(draft)
        assertTrue(id > 0)
        val result = repo.observe("").first().single()
        assertEquals(draft, result.toDraft())
    }

    @Test fun `search matches title and ingredients literally and case insensitively`() = runBlocking {
        repo.save(draft)
        repo.save(draft.copy(title = "Cocoa", ingredients = listOf("50% cocoa")))
        assertEquals("Carrot soup", repo.observe("CARROT").first().single().title)
        assertEquals("Cocoa", repo.observe("%").first().single().title)
        assertTrue(repo.observe("_").first().isEmpty())
        assertTrue(repo.observe("not present").first().isEmpty())
    }

    @Test fun `search handles Unicode case and quotes without JSON escaping artifacts`() = runBlocking {
        repo.save(draft.copy(title = "CRÈME", ingredients = listOf("Chef's \"special\" cream")))
        assertEquals(1, repo.observe("crème").first().size)
        assertEquals(1, repo.observe("\"special\"").first().size)
    }

    @Test fun `update retains identity and creation time without duplication`() = runBlocking {
        val id = repo.save(draft)
        val before = db.recipes().get(id)!!
        repo.save(draft.copy(title = "Edited soup", editedByUser = true), id)
        val after = repo.observe("").first().single()
        assertEquals(id, after.id)
        assertEquals(before.createdAt, after.createdAt)
        assertEquals("Edited soup", after.title)
        assertTrue(after.editedByUser)
    }

    @Test fun `delete removes record without touching other recipes`() = runBlocking {
        val id = repo.save(draft)
        repo.save(draft.copy(title = "Other recipe"))
        repo.delete(id)
        assertNull(db.recipes().get(id))
        assertEquals("Other recipe", repo.observe("").first().single().title)
    }

    @Test fun `invalid recipes are not saved`() = runBlocking {
        try { repo.save(draft.copy(ingredients = emptyList())); fail("Expected validation error") }
        catch (_: IllegalArgumentException) { }
        assertTrue(repo.observe("").first().isEmpty())
    }

    @Test fun `recipes survive closing and reopening on-disk Room database`() = runBlocking {
        val name = "recipe-test-${UUID.randomUUID()}.db"
        try {
            val disk = Room.databaseBuilder(context, RecipeDatabase::class.java, name).allowMainThreadQueries().build()
            val id = try { RoomRecipeRepository(disk.recipes()).save(draft) } finally { disk.close() }
            val reopened = Room.databaseBuilder(context, RecipeDatabase::class.java, name).allowMainThreadQueries().build()
            try { assertEquals(draft, reopened.recipes().get(id)!!.toDraft()) } finally { reopened.close() }
        } finally { context.deleteDatabase(name) }
    }

    @Test fun `list converters preserve Unicode quotes and multiline values`() {
        val lines = listOf("½ cup दूध", "Chef's \"special\"", "line 1\nline 2")
        assertEquals(lines, RecipeConverters().decode(RecipeConverters().encode(lines)))
    }
}
