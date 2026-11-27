package id.temantumbuh.app.data.local

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.Transaction
import id.temantumbuh.app.domain.model.Category
import id.temantumbuh.app.domain.model.LearningContent

/** Offline cache of public learning data. Never stores payment, entitlement or account data. */
@Entity(tableName = "learning_categories")
data class LearningCategoryEntity(
    @PrimaryKey val id: String,
    val code: String?,
    val name: String,
    val slug: String,
    val sortOrder: Int,
)

@Entity(tableName = "learning_contents")
data class LearningContentEntity(
    @PrimaryKey val id: String,
    val categoryCode: String,
    val key: String,
    val display: String,
    val quantity: Int?,
    val emoji: String?,
    val imageUrl: String?,
    val wordId: String?,
    val wordEn: String?,
    val sentenceId: String?,
    val sentenceEn: String?,
    val audioTextId: String?,
    val audioTextEn: String?,
    val sortOrder: Int,
)

interface LearningDao {
    suspend fun categories(): List<LearningCategoryEntity>
    suspend fun replaceCategories(items: List<LearningCategoryEntity>)
    suspend fun contents(categoryCode: String): List<LearningContentEntity>
    suspend fun replaceContents(categoryCode: String, items: List<LearningContentEntity>)
}

@Dao
abstract class RoomLearningDao : LearningDao {
    @Query("SELECT * FROM learning_categories ORDER BY sortOrder")
    abstract override suspend fun categories(): List<LearningCategoryEntity>

    @Query("SELECT * FROM learning_contents WHERE categoryCode = :categoryCode ORDER BY sortOrder")
    abstract override suspend fun contents(categoryCode: String): List<LearningContentEntity>

    @Query("DELETE FROM learning_categories")
    abstract suspend fun deleteCategories()

    @Query("DELETE FROM learning_contents WHERE categoryCode = :categoryCode")
    abstract suspend fun deleteContents(categoryCode: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun insertCategories(items: List<LearningCategoryEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun insertContents(items: List<LearningContentEntity>)

    @Transaction
    override suspend fun replaceCategories(items: List<LearningCategoryEntity>) {
        deleteCategories(); insertCategories(items)
    }

    @Transaction
    override suspend fun replaceContents(categoryCode: String, items: List<LearningContentEntity>) {
        deleteContents(categoryCode); insertContents(items)
    }
}

@Database(entities = [LearningCategoryEntity::class, LearningContentEntity::class], version = 1, exportSchema = true)
abstract class AppDatabase : RoomDatabase() {
    abstract fun learningDao(): RoomLearningDao
}

fun Category.toEntity() = LearningCategoryEntity(id, code, name, slug, sortOrder)
fun LearningCategoryEntity.toModel() = Category(id = id, type = "LEARNING", code = code, name = name, slug = slug, sortOrder = sortOrder)

fun LearningContent.toEntity() = LearningContentEntity(
    id, categoryCode, key, display, quantity, emoji, imageUrl, wordId, wordEn,
    sentenceId, sentenceEn, audioTextId, audioTextEn, sortOrder,
)

fun LearningContentEntity.toModel() = LearningContent(
    id = id, categoryCode = categoryCode, key = key, display = display, quantity = quantity, emoji = emoji,
    imageUrl = imageUrl, wordId = wordId, wordEn = wordEn, sentenceId = sentenceId, sentenceEn = sentenceEn,
    audioTextId = audioTextId, audioTextEn = audioTextEn, sortOrder = sortOrder,
)
