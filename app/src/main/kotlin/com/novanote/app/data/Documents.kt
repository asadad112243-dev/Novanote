package com.novanote.app.data

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

object DocStatus {
    const val IMPORTING = "importing"
    const val READY = "ready"
    const val NO_TEXT = "no_text" // scanned PDF: no selectable text, needs OCR
}

@Entity(tableName = "documents")
data class DocumentEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val fileName: String,
    val sizeBytes: Long,
    val pageCount: Int,
    val status: String,
    val createdAt: Long,
)

@Entity(
    tableName = "document_pages",
    foreignKeys = [
        ForeignKey(
            entity = DocumentEntity::class,
            parentColumns = ["id"],
            childColumns = ["documentId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("documentId")],
)
data class DocumentPageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val documentId: Long,
    val pageNumber: Int,
    val text: String,
)

@Dao
interface DocumentDao {
    @Query("SELECT * FROM documents ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<DocumentEntity>>

    @Query("SELECT * FROM documents WHERE id = :id")
    fun observe(id: Long): Flow<DocumentEntity?>

    @Query("SELECT * FROM document_pages WHERE documentId = :documentId ORDER BY pageNumber")
    fun observePages(documentId: Long): Flow<List<DocumentPageEntity>>

    @Query("SELECT * FROM document_pages WHERE documentId = :documentId ORDER BY pageNumber")
    suspend fun getPages(documentId: Long): List<DocumentPageEntity>

    @Insert
    suspend fun insert(document: DocumentEntity): Long

    @Insert
    suspend fun insertPages(pages: List<DocumentPageEntity>)

    @Query("UPDATE documents SET pageCount = :pageCount, status = :status WHERE id = :id")
    suspend fun finish(id: Long, pageCount: Int, status: String)

    @Query("DELETE FROM documents WHERE id = :id")
    suspend fun delete(id: Long)

    /** Imports interrupted by the app being killed. */
    @Query("DELETE FROM documents WHERE status = 'importing'")
    suspend fun deleteStale()
}
