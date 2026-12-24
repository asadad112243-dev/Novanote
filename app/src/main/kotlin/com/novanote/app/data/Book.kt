package com.novanote.app.data

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import com.novanote.app.rag.Chunk
import com.novanote.app.rag.Chunker
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlinx.coroutines.flow.Flow

/** One searchable passage of a book, with its embedding once the search index has been built. */
@Entity(
    tableName = "book_chunks",
    foreignKeys = [ForeignKey(entity = DocumentEntity::class, parentColumns = ["id"], childColumns = ["documentId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("documentId")],
)
data class BookChunkEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val documentId: Long,
    /** Position in the book, 0-based; neighbours are idx - 1 and idx + 1. */
    val idx: Int,
    val page: Int,
    val text: String,
    val embedding: ByteArray? = null,
    /** Id of the embedding model that produced [embedding]. */
    val embedModel: String? = null,
)

/** level 0 = summary of a section, 1.. = summaries of summaries, [BookRepository.FINAL_LEVEL] = whole-book summary. */
@Entity(
    tableName = "book_summaries",
    foreignKeys = [ForeignKey(entity = DocumentEntity::class, parentColumns = ["id"], childColumns = ["documentId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("documentId")],
)
data class BookSummaryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val documentId: Long,
    val level: Int,
    val startPage: Int,
    val endPage: Int,
    val text: String,
    val createdAt: Long,
    /** For [BookRepository.CUSTOM_LEVEL] summaries: what was summarized, e.g. "pages 40–55". */
    @ColumnInfo(defaultValue = "''") val label: String = "",
)

/** Passage links for one book, built from the embeddings of one model. */
@Entity(
    tableName = "book_graph",
    foreignKeys = [ForeignKey(entity = DocumentEntity::class, parentColumns = ["id"], childColumns = ["documentId"], onDelete = ForeignKey.CASCADE)],
)
class BookGraphEntity(
    @PrimaryKey val documentId: Long,
    val model: String,
    val chunkCount: Int,
    val data: ByteArray,
)

class GraphInfo(val model: String, val chunkCount: Int)

@Entity(
    tableName = "plan_items",
    foreignKeys = [ForeignKey(entity = DocumentEntity::class, parentColumns = ["id"], childColumns = ["documentId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("documentId")],
)
data class PlanItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val documentId: Long,
    /** Days since 1970-01-01 (local date). */
    val epochDay: Long,
    val startPage: Int,
    val endPage: Int,
    val title: String,
    /** "study" or "revise". */
    val kind: String,
    val done: Boolean = false,
)

@Dao
interface BookDao {
    @Insert suspend fun insertChunks(chunks: List<BookChunkEntity>)
    @Query("SELECT * FROM book_chunks WHERE documentId = :doc ORDER BY idx") suspend fun chunks(doc: Long): List<BookChunkEntity>
    @Query("SELECT COUNT(*) FROM book_chunks WHERE documentId = :doc") suspend fun chunkCount(doc: Long): Int
    @Query("SELECT COUNT(*) FROM book_chunks WHERE documentId = :doc AND embedModel = :model") suspend fun embeddedCount(doc: Long, model: String): Int
    @Query("SELECT * FROM book_chunks WHERE documentId = :doc AND (embedModel IS NULL OR embedModel != :model) ORDER BY idx LIMIT :limit")
    suspend fun unembedded(doc: Long, model: String, limit: Int): List<BookChunkEntity>
    @Query("UPDATE book_chunks SET embedding = :bytes, embedModel = :model WHERE id = :id")
    suspend fun setEmbedding(id: Long, bytes: ByteArray, model: String)
    @Query("DELETE FROM book_chunks WHERE documentId = :doc") suspend fun deleteChunks(doc: Long)

    @Insert suspend fun insertSummary(s: BookSummaryEntity)
    @Query("SELECT * FROM book_summaries WHERE documentId = :doc ORDER BY level, startPage, id") suspend fun summaries(doc: Long): List<BookSummaryEntity>
    @Query("SELECT * FROM book_summaries WHERE documentId = :doc AND level = :level ORDER BY startPage, id") suspend fun summariesAt(doc: Long, level: Int): List<BookSummaryEntity>
    @Query("SELECT * FROM book_summaries WHERE documentId = :doc AND level = :level LIMIT 1") fun observeLevel(doc: Long, level: Int): Flow<BookSummaryEntity?>
    @Query("DELETE FROM book_summaries WHERE documentId = :doc AND level >= :level AND level < 200") suspend fun deleteSummariesFrom(doc: Long, level: Int)
    @Query("DELETE FROM book_summaries WHERE documentId = :doc AND level = 0 AND NOT (startPage = :start AND endPage = :end)")
    suspend fun deleteLevel0Except(doc: Long, start: Int, end: Int)
    @Query("DELETE FROM book_summaries WHERE documentId = :doc AND level < 200") suspend fun deleteAllSummaries(doc: Long)
    @Query("SELECT * FROM book_summaries WHERE documentId = :doc AND level = 200 ORDER BY createdAt DESC") fun observeCustom(doc: Long): Flow<List<BookSummaryEntity>>
    @Query("DELETE FROM book_summaries WHERE id = :id") suspend fun deleteSummary(id: Long)

    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun saveGraph(g: BookGraphEntity)
    @Query("SELECT * FROM book_graph WHERE documentId = :doc") suspend fun graph(doc: Long): BookGraphEntity?
    @Query("SELECT model, chunkCount FROM book_graph WHERE documentId = :doc") suspend fun graphInfo(doc: Long): GraphInfo?

    @Insert suspend fun insertPlan(items: List<PlanItemEntity>)
    @Query("SELECT * FROM plan_items WHERE documentId = :doc ORDER BY epochDay, startPage") fun observePlan(doc: Long): Flow<List<PlanItemEntity>>
    @Query("SELECT * FROM plan_items WHERE epochDay <= :day AND done = 0 ORDER BY epochDay, startPage LIMIT :limit")
    fun observeOpenUntil(day: Long, limit: Int): Flow<List<PlanItemEntity>>
    @Query("UPDATE plan_items SET done = :done WHERE id = :id") suspend fun setDone(id: Long, done: Boolean)
    @Query("DELETE FROM plan_items WHERE documentId = :doc") suspend fun deletePlan(doc: Long)
}

class BookRepository(private val dao: BookDao) {
    companion object {
        const val FINAL_LEVEL = 100
        /** Summaries of a page range or topic, kept next to the whole-book summary. */
        const val CUSTOM_LEVEL = 200
    }

    fun dao() = dao

    /** Creates the searchable chunks from the extracted pages if they do not exist yet. */
    suspend fun ensureChunks(documentId: Long, pages: List<DocumentPageEntity>) {
        if (dao.chunkCount(documentId) > 0) return
        var idx = 0
        val rows = ArrayList<BookChunkEntity>()
        for (p in pages) {
            for (c in Chunker.chunkPage(documentId, p.pageNumber, p.text)) {
                rows += BookChunkEntity(documentId = documentId, idx = idx++, page = c.page, text = c.text)
            }
        }
        if (rows.isNotEmpty()) dao.insertChunks(rows)
    }

    suspend fun chunks(documentId: Long): List<BookChunkEntity> = dao.chunks(documentId)
    suspend fun chunkCount(documentId: Long) = dao.chunkCount(documentId)
    suspend fun embeddedCount(documentId: Long, model: String) = dao.embeddedCount(documentId, model)
    suspend fun unembedded(documentId: Long, model: String, limit: Int) = dao.unembedded(documentId, model, limit)
    suspend fun setEmbedding(id: Long, vector: FloatArray, model: String) = dao.setEmbedding(id, VectorCodec.toBytes(vector), model)

    suspend fun graph(documentId: Long): BookGraphEntity? = dao.graph(documentId)
    suspend fun graphInfo(documentId: Long): GraphInfo? = dao.graphInfo(documentId)
    suspend fun saveGraph(documentId: Long, model: String, chunkCount: Int, data: ByteArray) =
        dao.saveGraph(BookGraphEntity(documentId, model, chunkCount, data))

    fun customSummaries(documentId: Long): Flow<List<BookSummaryEntity>> = dao.observeCustom(documentId)
    suspend fun deleteSummary(id: Long) = dao.deleteSummary(id)

    suspend fun summaries(documentId: Long) = dao.summaries(documentId)
    suspend fun summariesAt(documentId: Long, level: Int) = dao.summariesAt(documentId, level)
    suspend fun finalSummary(documentId: Long): BookSummaryEntity? = dao.summariesAt(documentId, FINAL_LEVEL).firstOrNull()
    fun observeFinalSummary(documentId: Long): Flow<BookSummaryEntity?> = dao.observeLevel(documentId, FINAL_LEVEL)
    suspend fun saveSummary(s: BookSummaryEntity) = dao.insertSummary(s)
    suspend fun clearSummariesFrom(documentId: Long, level: Int) = dao.deleteSummariesFrom(documentId, level)
    suspend fun clearAllSummaries(documentId: Long) = dao.deleteAllSummaries(documentId)

    fun plan(documentId: Long): Flow<List<PlanItemEntity>> = dao.observePlan(documentId)
    fun openPlanItems(untilEpochDay: Long, limit: Int = 5): Flow<List<PlanItemEntity>> = dao.observeOpenUntil(untilEpochDay, limit)
    suspend fun replacePlan(documentId: Long, items: List<PlanItemEntity>) {
        dao.deletePlan(documentId)
        if (items.isNotEmpty()) dao.insertPlan(items)
    }
    suspend fun setPlanDone(id: Long, done: Boolean) = dao.setDone(id, done)
    suspend fun deletePlan(documentId: Long) = dao.deletePlan(documentId)
}

object VectorCodec {
    fun toBytes(v: FloatArray): ByteArray {
        val b = ByteBuffer.allocate(v.size * 4).order(ByteOrder.LITTLE_ENDIAN)
        for (x in v) b.putFloat(x)
        return b.array()
    }

    fun fromBytes(bytes: ByteArray): FloatArray {
        val b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        return FloatArray(bytes.size / 4) { b.getFloat() }
    }
}

fun BookChunkEntity.toChunk() = Chunk(documentId = documentId, page = page, text = text, idx = idx)
