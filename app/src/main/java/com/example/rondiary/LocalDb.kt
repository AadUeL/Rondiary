package com.example.rondiary

import android.content.Context
import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

// [ТЕЛЕФОН] Таблица записей.
// synced = false: ещё не на сервере; dirty = true: изменена, правка не ушла;
// deleted = true: удалена, ждём сервер; edited = true: показываем «изменено»
// replyToId: ответ на сообщение; categoryId: категория; albumId: общий номер альбома фото;
// pinned: закреплено (хранится только на телефоне)
@Entity(tableName = "entries")
data class LocalEntry(
    @PrimaryKey val id: String,
    val type: String,          // "Text", "Video", "Photo", "Audio" или "File"
    val mediaPath: String?,
    val content: String?,
    val moodId: Int?,
    val parentEntryId: String?,
    val createdAt: Long,
    val synced: Boolean = false,
    @ColumnInfo(defaultValue = "0") val dirty: Boolean = false,
    @ColumnInfo(defaultValue = "0") val deleted: Boolean = false,
    @ColumnInfo(defaultValue = "0") val edited: Boolean = false,
    val replyToId: String? = null,
    val categoryId: String? = null,
    val albumId: String? = null,
    @ColumnInfo(defaultValue = "0") val pinned: Boolean = false
)

@Entity(tableName = "categories")
data class LocalCategory(
    @PrimaryKey val id: String,
    val name: String,
    val createdAt: Long,
    val synced: Boolean = false,
    val deleted: Boolean = false
)

data class ReplyCount(val parentId: String, val cnt: Int)

@Dao
interface EntryDao {
    @Query("SELECT * FROM entries WHERE parentEntryId IS NULL AND deleted = 0 ORDER BY createdAt ASC")
    fun feed(): Flow<List<LocalEntry>>

    @Query("SELECT * FROM entries WHERE parentEntryId = :parentId AND deleted = 0 ORDER BY createdAt ASC")
    fun thread(parentId: String): Flow<List<LocalEntry>>

    // Все записи: для поиска, цитат и альбомов
    @Query("SELECT * FROM entries WHERE deleted = 0 ORDER BY createdAt ASC")
    fun all(): Flow<List<LocalEntry>>

    // Закреплённые (новые первыми)
    @Query("SELECT * FROM entries WHERE pinned = 1 AND deleted = 0 AND parentEntryId IS NULL ORDER BY createdAt DESC")
    fun pinned(): Flow<List<LocalEntry>>

    @Query("SELECT * FROM entries WHERE id = :id AND deleted = 0")
    fun observeOne(id: String): Flow<List<LocalEntry>>

    @Query("SELECT parentEntryId AS parentId, COUNT(*) AS cnt FROM entries WHERE parentEntryId IS NOT NULL AND deleted = 0 GROUP BY parentEntryId")
    fun replyCounts(): Flow<List<ReplyCount>>

    @Query("SELECT (SELECT COUNT(*) FROM entries WHERE NOT synced OR dirty = 1 OR deleted = 1) + (SELECT COUNT(*) FROM categories WHERE NOT synced OR deleted = 1)")
    fun pendingCount(): Flow<Int>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(e: LocalEntry)

    @Query("SELECT * FROM entries WHERE NOT synced AND deleted = 0 ORDER BY createdAt ASC")
    suspend fun unsynced(): List<LocalEntry>

    @Query("SELECT * FROM entries WHERE dirty = 1 AND synced = 1 AND deleted = 0 ORDER BY createdAt ASC")
    suspend fun dirtyList(): List<LocalEntry>

    @Query("SELECT * FROM entries WHERE deleted = 1 ORDER BY createdAt ASC")
    suspend fun deletedList(): List<LocalEntry>

    @Query("UPDATE entries SET synced = 1 WHERE id = :id")
    suspend fun markSynced(id: String)

    @Query("UPDATE entries SET dirty = 0 WHERE id = :id")
    suspend fun markClean(id: String)

    @Query("UPDATE entries SET moodId = :moodId, dirty = 1 WHERE id = :id")
    suspend fun setMood(id: String, moodId: Int?)

    @Query("UPDATE entries SET content = :content, dirty = 1, edited = 1 WHERE id = :id")
    suspend fun updateContent(id: String, content: String?)

    @Query("UPDATE entries SET categoryId = :categoryId, dirty = 1 WHERE id = :id")
    suspend fun setCategory(id: String, categoryId: String?)

    // закреп только локальный: dirty не ставим
    @Query("UPDATE entries SET pinned = :pinned WHERE id = :id")
    suspend fun setPinned(id: String, pinned: Boolean)

    @Query("DELETE FROM entries WHERE (id = :id OR parentEntryId = :id) AND NOT synced")
    suspend fun removeUnsyncedTree(id: String)

    @Query("UPDATE entries SET deleted = 1 WHERE id = :id OR parentEntryId = :id")
    suspend fun markDeletedTree(id: String)

    @Query("DELETE FROM entries WHERE id = :id")
    suspend fun purge(id: String)

    // --- категории ---
    @Query("SELECT * FROM categories WHERE deleted = 0 ORDER BY createdAt ASC")
    fun categories(): Flow<List<LocalCategory>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCategory(c: LocalCategory)

    @Query("SELECT * FROM categories WHERE NOT synced AND deleted = 0 ORDER BY createdAt ASC")
    suspend fun unsyncedCategories(): List<LocalCategory>

    @Query("SELECT * FROM categories WHERE deleted = 1")
    suspend fun deletedCategories(): List<LocalCategory>

    @Query("UPDATE categories SET synced = 1 WHERE id = :id")
    suspend fun markCategorySynced(id: String)

    @Query("UPDATE categories SET deleted = 1 WHERE id = :id")
    suspend fun markCategoryDeleted(id: String)

    @Query("DELETE FROM categories WHERE id = :id")
    suspend fun purgeCategory(id: String)

    @Query("UPDATE entries SET categoryId = NULL WHERE categoryId = :id")
    suspend fun clearCategory(id: String)

    // для загрузки с сервера: какие записи и категории уже есть на телефоне
    @Query("SELECT id FROM entries")
    suspend fun allIds(): List<String>

    @Query("SELECT id FROM categories")
    suspend fun allCategoryIds(): List<String>
}

val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE entries ADD COLUMN dirty INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE entries ADD COLUMN deleted INTEGER NOT NULL DEFAULT 0")
    }
}

val MIGRATION_2_3 = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE entries ADD COLUMN edited INTEGER NOT NULL DEFAULT 0")
    }
}

val MIGRATION_3_4 = object : Migration(3, 4) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE entries ADD COLUMN replyToId TEXT")
        db.execSQL("ALTER TABLE entries ADD COLUMN categoryId TEXT")
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS categories (id TEXT NOT NULL, name TEXT NOT NULL, " +
                    "createdAt INTEGER NOT NULL, synced INTEGER NOT NULL, deleted INTEGER NOT NULL, PRIMARY KEY(id))"
        )
    }
}

// версия 5: альбомы и закреп
val MIGRATION_4_5 = object : Migration(4, 5) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE entries ADD COLUMN albumId TEXT")
        db.execSQL("ALTER TABLE entries ADD COLUMN pinned INTEGER NOT NULL DEFAULT 0")
    }
}

@Database(entities = [LocalEntry::class, LocalCategory::class], version = 5, exportSchema = false)
abstract class LocalDb : RoomDatabase() {
    abstract fun entries(): EntryDao

    companion object {
        @Volatile private var instance: LocalDb? = null

        fun get(context: Context): LocalDb = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(
                context.applicationContext, LocalDb::class.java, "rondiary.db"
            ).addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5)
                .build().also { instance = it }
        }
    }
}