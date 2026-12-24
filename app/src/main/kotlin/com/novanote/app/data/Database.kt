package com.novanote.app.data

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "notebooks")
data class NotebookEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val createdAt: Long,
    val updatedAt: Long,
)

@Entity(
    tableName = "pages",
    foreignKeys = [
        ForeignKey(
            entity = NotebookEntity::class,
            parentColumns = ["id"],
            childColumns = ["notebookId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("notebookId")],
)
data class PageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val notebookId: Long,
    val title: String,
    /** Canonical Markdown. Parsed into [com.novanote.app.domain.Block]s for rendering. */
    val content: String,
    val createdAt: Long,
    val updatedAt: Long,
)

data class NotebookRow(
    @Embedded val notebook: NotebookEntity,
    @ColumnInfo(name = "pageCount") val pageCount: Int,
)

@Dao
interface NotebookDao {
    @Query(
        "SELECT n.*, (SELECT COUNT(*) FROM pages p WHERE p.notebookId = n.id) AS pageCount " +
            "FROM notebooks n ORDER BY n.updatedAt DESC",
    )
    fun observeAll(): Flow<List<NotebookRow>>

    @Query("SELECT * FROM notebooks WHERE id = :id")
    fun observe(id: Long): Flow<NotebookEntity?>

    @Query("SELECT COUNT(*) FROM notebooks")
    suspend fun count(): Int

    @Insert
    suspend fun insert(notebook: NotebookEntity): Long

    @Query("DELETE FROM notebooks WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("UPDATE notebooks SET updatedAt = :now WHERE id = :id")
    suspend fun touch(id: Long, now: Long)
}

@Dao
interface PageDao {
    @Query("SELECT * FROM pages WHERE notebookId = :notebookId ORDER BY updatedAt DESC")
    fun observeByNotebook(notebookId: Long): Flow<List<PageEntity>>

    @Query("SELECT * FROM pages ORDER BY updatedAt DESC LIMIT :limit")
    fun observeRecent(limit: Int): Flow<List<PageEntity>>

    @Query("SELECT * FROM pages WHERE id = :id")
    suspend fun get(id: Long): PageEntity?

    @Insert
    suspend fun insert(page: PageEntity): Long

    @Query("UPDATE pages SET title = :title, content = :content, updatedAt = :now WHERE id = :id")
    suspend fun update(id: Long, title: String, content: String, now: Long)

    @Query("DELETE FROM pages WHERE id = :id")
    suspend fun delete(id: Long)

    @Query(
        "SELECT * FROM pages WHERE title LIKE '%' || :q || '%' OR content LIKE '%' || :q || '%' " +
            "ORDER BY updatedAt DESC LIMIT 50",
    )
    fun search(q: String): Flow<List<PageEntity>>
}

@Database(
    entities = [
        NotebookEntity::class, PageEntity::class, DocumentEntity::class, DocumentPageEntity::class,
        FlashcardEntity::class, BookChunkEntity::class, BookSummaryEntity::class, PlanItemEntity::class,
        BookGraphEntity::class,
    ],
    version = 5,
    exportSchema = false,
)
abstract class NovaDatabase : RoomDatabase() {
    abstract fun notebookDao(): NotebookDao
    abstract fun pageDao(): PageDao
    abstract fun documentDao(): DocumentDao
    abstract fun flashcardDao(): FlashcardDao
    abstract fun bookDao(): BookDao
}

/** Adds the Library tables without touching existing notes. */
val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `documents` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "`title` TEXT NOT NULL, `fileName` TEXT NOT NULL, `sizeBytes` INTEGER NOT NULL, " +
                "`pageCount` INTEGER NOT NULL, `status` TEXT NOT NULL, `createdAt` INTEGER NOT NULL)",
        )
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `document_pages` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "`documentId` INTEGER NOT NULL, `pageNumber` INTEGER NOT NULL, `text` TEXT NOT NULL, " +
                "FOREIGN KEY(`documentId`) REFERENCES `documents`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )",
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_document_pages_documentId` ON `document_pages` (`documentId`)")
    }
}

val MIGRATION_2_3 = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `flashcards` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "`deck` TEXT NOT NULL, `front` TEXT NOT NULL, `back` TEXT NOT NULL, " +
                "`createdAt` INTEGER NOT NULL, `dueAt` INTEGER NOT NULL, `intervalDays` INTEGER NOT NULL, " +
                "`ease` REAL NOT NULL, `reps` INTEGER NOT NULL)",
        )
    }
}

/** Passage links (GraphRAG-style, no LLM) and labelled summaries of page ranges or topics. */
val MIGRATION_4_5 = object : Migration(4, 5) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `book_summaries` ADD COLUMN `label` TEXT NOT NULL DEFAULT ''")
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `book_graph` (`documentId` INTEGER NOT NULL, `model` TEXT NOT NULL, " +
                "`chunkCount` INTEGER NOT NULL, `data` BLOB NOT NULL, PRIMARY KEY(`documentId`), " +
                "FOREIGN KEY(`documentId`) REFERENCES `documents`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )",
        )
    }
}

/** Book search index, book summaries, study plan items, and per-card weakness tracking. */
val MIGRATION_3_4 = object : Migration(3, 4) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `book_chunks` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "`documentId` INTEGER NOT NULL, `idx` INTEGER NOT NULL, `page` INTEGER NOT NULL, `text` TEXT NOT NULL, " +
                "`embedding` BLOB, `embedModel` TEXT, " +
                "FOREIGN KEY(`documentId`) REFERENCES `documents`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )",
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_book_chunks_documentId` ON `book_chunks` (`documentId`)")
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `book_summaries` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "`documentId` INTEGER NOT NULL, `level` INTEGER NOT NULL, `startPage` INTEGER NOT NULL, " +
                "`endPage` INTEGER NOT NULL, `text` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, " +
                "FOREIGN KEY(`documentId`) REFERENCES `documents`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )",
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_book_summaries_documentId` ON `book_summaries` (`documentId`)")
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `plan_items` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "`documentId` INTEGER NOT NULL, `epochDay` INTEGER NOT NULL, `startPage` INTEGER NOT NULL, " +
                "`endPage` INTEGER NOT NULL, `title` TEXT NOT NULL, `kind` TEXT NOT NULL, `done` INTEGER NOT NULL, " +
                "FOREIGN KEY(`documentId`) REFERENCES `documents`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )",
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_plan_items_documentId` ON `plan_items` (`documentId`)")
        db.execSQL("ALTER TABLE `flashcards` ADD COLUMN `lapses` INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE `flashcards` ADD COLUMN `reviews` INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE `flashcards` ADD COLUMN `topic` TEXT NOT NULL DEFAULT ''")
    }
}
