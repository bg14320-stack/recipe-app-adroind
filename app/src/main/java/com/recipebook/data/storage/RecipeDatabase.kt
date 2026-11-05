package com.recipebook.data.storage

import android.content.Context
import androidx.room.*
import com.recipebook.data.extraction.RecipeDraft
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.Locale

@Entity(tableName = "recipes")
data class RecipeEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val ingredients: List<String>,
    val instructions: List<String>,
    val prepTime: String,
    val cookTime: String,
    val servings: String,
    val sourceUrl: String,
    val platform: String,
    val attribution: String,
    val imageUrl: String,
    val method: String,
    val editedByUser: Boolean,
    val createdAt: Long,
    val updatedAt: Long,
    val searchText: String = (listOf(title) + ingredients).joinToString("\n").lowercase(Locale.ROOT),
) {
    fun toDraft() = RecipeDraft(title, ingredients, instructions, prepTime, cookTime, servings, sourceUrl, platform, attribution, imageUrl, method, editedByUser)
}

class RecipeConverters {
    @TypeConverter fun encode(value: List<String>): String = Json.encodeToString(value)
    @TypeConverter fun decode(value: String): List<String> = Json.decodeFromString(value)
}

@Dao
interface RecipeDao {
    @Query("SELECT * FROM recipes WHERE instr(searchText, :query) > 0 ORDER BY updatedAt DESC, id DESC")
    fun observe(query: String): Flow<List<RecipeEntity>>
    @Query("SELECT * FROM recipes WHERE id = :id") suspend fun get(id: Long): RecipeEntity?
    @Upsert suspend fun upsert(recipe: RecipeEntity): Long
    @Query("DELETE FROM recipes WHERE id = :id") suspend fun delete(id: Long)
}

@Database(entities = [RecipeEntity::class], version = 1, exportSchema = true)
@TypeConverters(RecipeConverters::class)
abstract class RecipeDatabase : RoomDatabase() {
    abstract fun recipes(): RecipeDao
    companion object {
        @Volatile private var instance: RecipeDatabase? = null
        fun get(context: Context): RecipeDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(context.applicationContext, RecipeDatabase::class.java, "recipebook.db")
                .build().also { instance = it }
        }
    }
}

interface RecipeRepository {
    fun observe(query: String): Flow<List<RecipeEntity>>
    suspend fun save(draft: RecipeDraft, id: Long = 0): Long
    suspend fun delete(id: Long)
}

class RoomRecipeRepository(private val dao: RecipeDao) : RecipeRepository {
    override fun observe(query: String) = dao.observe(query.trim().lowercase(Locale.ROOT))
    override suspend fun save(draft: RecipeDraft, id: Long): Long {
        val clean = draft.clean()
        require(clean.validationErrors().isEmpty()) { clean.validationErrors().joinToString(" ") }
        val now = System.currentTimeMillis()
        val entity = RecipeEntity(
            id = id, title = clean.title, ingredients = clean.ingredients, instructions = clean.instructions,
            prepTime = clean.prepTime, cookTime = clean.cookTime, servings = clean.servings,
            sourceUrl = clean.sourceUrl, platform = clean.platform, attribution = clean.attribution,
            imageUrl = clean.imageUrl, method = clean.method, editedByUser = clean.editedByUser,
            createdAt = dao.get(id)?.createdAt ?: now, updatedAt = now,
        )
        val result = dao.upsert(entity)
        return if (id == 0L) result else id
    }
    override suspend fun delete(id: Long) = dao.delete(id)
}
