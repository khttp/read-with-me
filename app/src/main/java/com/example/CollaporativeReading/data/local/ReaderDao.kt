package com.example.CollaporativeReading.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface ReaderDao {
    @Query("SELECT * FROM reading_session WHERE id = 0 LIMIT 1")
    suspend fun getReadingSession(): ReadingSessionEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveReadingSession(session: ReadingSessionEntity)

    @Query(
        "SELECT * FROM page_comments " +
            "WHERE document_uri = :documentUri AND page_number = :pageNumber " +
            "AND deleted_at IS NULL " +
            "ORDER BY created_at, id"
    )
    fun observePageComments(documentUri: String, pageNumber: Int): Flow<List<PageCommentEntity>>

    @Insert
    suspend fun addPageComment(comment: PageCommentEntity)

    @Query(
        "UPDATE page_comments SET content = :content, updated_at = :updatedAt " +
            "WHERE id = :commentId AND deleted_at IS NULL"
    )
    suspend fun editPageComment(commentId: Long, content: String, updatedAt: Long)

    @Query(
        "UPDATE page_comments SET deleted_at = :deletedAt, updated_at = :deletedAt " +
            "WHERE id = :commentId AND deleted_at IS NULL"
    )
    suspend fun softDeletePageComment(commentId: Long, deletedAt: Long)

    @Query("SELECT * FROM reading_rooms ORDER BY created_at DESC")
    fun observeReadingRooms(): Flow<List<ReadingRoomEntity>>

    @Query("SELECT EXISTS(SELECT 1 FROM reading_rooms WHERE room_code = :code)")
    suspend fun roomCodeExists(code: String): Boolean

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertReadingRoom(room: ReadingRoomEntity)

    @Query("UPDATE reading_rooms SET name = :newName WHERE id = :roomId")
    suspend fun renameReadingRoom(roomId: String, newName: String)

    @Query("DELETE FROM reading_rooms WHERE id = :roomId")
    suspend fun deleteReadingRoom(roomId: String)

    @Query("SELECT * FROM room_books WHERE room_id = :roomId ORDER BY added_at DESC")
    fun observeRoomBooks(roomId: String): Flow<List<RoomBookEntity>>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertRoomBook(book: RoomBookEntity)

    @Query("DELETE FROM room_books WHERE id = :bookId")
    suspend fun deleteRoomBook(bookId: String)

    @Query("SELECT * FROM book_reading_progress WHERE book_id = :bookId LIMIT 1")
    suspend fun getBookReadingProgress(bookId: String): BookReadingProgressEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveBookReadingProgress(progress: BookReadingProgressEntity)

    @Query(
        "SELECT * FROM freehand_strokes " +
            "WHERE book_id = :bookId AND page_number = :pageNumber " +
            "ORDER BY created_at, id"
    )
    fun observeFreehandStrokes(bookId: String, pageNumber: Int): Flow<List<FreehandStrokeEntity>>

    @Query("DELETE FROM freehand_strokes WHERE id IN (:strokeIds)")
    suspend fun eraseFreehandStrokes(strokeIds: List<String>)

    @Query(
        "DELETE FROM freehand_strokes " +
            "WHERE book_id = :bookId AND page_number = :pageNumber AND undone_at IS NOT NULL"
    )
    suspend fun discardRedoStrokes(bookId: String, pageNumber: Int)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertFreehandStroke(stroke: FreehandStrokeEntity)

    @Transaction
    suspend fun addFreehandStroke(stroke: FreehandStrokeEntity) {
        discardRedoStrokes(stroke.bookId, stroke.pageNumber)
        insertFreehandStroke(stroke)
    }

    @Query(
        "UPDATE freehand_strokes SET undone_at = :undoneAt WHERE id = (" +
            "SELECT id FROM freehand_strokes " +
            "WHERE book_id = :bookId AND page_number = :pageNumber AND undone_at IS NULL " +
            "ORDER BY created_at DESC, id DESC LIMIT 1)"
    )
    suspend fun undoLastFreehandStroke(bookId: String, pageNumber: Int, undoneAt: Long)

    @Query(
        "UPDATE freehand_strokes SET undone_at = NULL WHERE id = (" +
            "SELECT id FROM freehand_strokes " +
            "WHERE book_id = :bookId AND page_number = :pageNumber AND undone_at IS NOT NULL " +
            "ORDER BY undone_at DESC, created_at DESC, id DESC LIMIT 1)"
    )
    suspend fun redoLastFreehandStroke(bookId: String, pageNumber: Int)

}
