package com.novanote.app.data

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "flashcards")
data class FlashcardEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val deck: String,
    val front: String,
    val back: String,
    val createdAt: Long,
    val dueAt: Long,
    val intervalDays: Int = 0,
    val ease: Double = 2.5,
    val reps: Int = 0,
    /** Times the card was graded "Again" and total gradings; used to find weak topics. */
    @ColumnInfo(defaultValue = "0") val lapses: Int = 0,
    @ColumnInfo(defaultValue = "0") val reviews: Int = 0,
    /** Subject of the card (e.g. "Mitosis"); empty = use [deck]. */
    @ColumnInfo(defaultValue = "''") val topic: String = "",
)

@Dao
interface FlashcardDao {
    @Query("SELECT * FROM flashcards ORDER BY createdAt DESC, id DESC")
    fun observeAll(): Flow<List<FlashcardEntity>>

    @Query("SELECT * FROM flashcards WHERE dueAt <= :now ORDER BY dueAt LIMIT :limit")
    suspend fun due(now: Long, limit: Int): List<FlashcardEntity>

    @Query("SELECT * FROM flashcards")
    suspend fun all(): List<FlashcardEntity>

    @Insert
    suspend fun insertAll(cards: List<FlashcardEntity>)

    @Update
    suspend fun update(card: FlashcardEntity)

    @Query("DELETE FROM flashcards WHERE id = :id")
    suspend fun delete(id: Long)
}
