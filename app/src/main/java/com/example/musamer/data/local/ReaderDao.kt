package com.example.musamer.data.local

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

/** Flat join of room_books + reading_rooms + book_reading_progress for the Library screen. */
data class BookWithProgressRow(
    // from room_books
    @ColumnInfo(name = "book_id") val bookId: String,
    @ColumnInfo(name = "book_title") val bookTitle: String,
    @ColumnInfo(name = "document_uri") val documentUri: String,
    @ColumnInfo(name = "added_at") val addedAt: Long,
    // from reading_rooms
    @ColumnInfo(name = "room_id") val roomId: String,
    @ColumnInfo(name = "room_name") val roomName: String,
    // from book_reading_progress (nullable — book may never have been opened)
    @ColumnInfo(name = "current_page") val currentPage: Int?,
    @ColumnInfo(name = "page_count") val pageCount: Int?,
    @ColumnInfo(name = "updated_at") val updatedAt: Long?
)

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

    @Query("SELECT * FROM reading_rooms WHERE room_code = :code LIMIT 1")
    suspend fun getReadingRoomByCode(code: String): ReadingRoomEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertReadingRoom(room: ReadingRoomEntity)

    @Query("UPDATE reading_rooms SET name = :newName WHERE id = :roomId")
    suspend fun renameReadingRoom(roomId: String, newName: String)

    @Query(
        "DELETE FROM freehand_strokes " +
            "WHERE book_id IN (SELECT id FROM room_books WHERE room_id = :roomId)"
    )
    suspend fun deleteFreehandStrokesForRoom(roomId: String)

    @Query("DELETE FROM reading_rooms WHERE id = :roomId")
    suspend fun deleteReadingRoomRecord(roomId: String)

    @Transaction
    suspend fun deleteReadingRoom(roomId: String) {
        deleteFreehandStrokesForRoom(roomId)
        deleteReadingRoomRecord(roomId)
    }

    @Query("SELECT * FROM room_books WHERE room_id = :roomId ORDER BY added_at DESC")
    fun observeRoomBooks(roomId: String): Flow<List<RoomBookEntity>>

    @Query("SELECT COUNT(*) FROM room_books WHERE room_id = :roomId")
    suspend fun countRoomBooks(roomId: String): Int

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertRoomBook(book: RoomBookEntity)

    @Transaction
    suspend fun insertRoomBookIfBelowLimit(book: RoomBookEntity, limit: Int): Boolean {
        if (countRoomBooks(book.roomId) >= limit) return false
        insertRoomBook(book)
        return true
    }

    @Query("DELETE FROM freehand_strokes WHERE book_id = :bookId")
    suspend fun deleteFreehandStrokesForBook(bookId: String)

    @Query("DELETE FROM room_books WHERE id = :bookId")
    suspend fun deleteRoomBookRecord(bookId: String)

    @Transaction
    suspend fun deleteRoomBook(bookId: String) {
        deleteFreehandStrokesForBook(bookId)
        deleteRoomBookRecord(bookId)
    }

    @Query("SELECT * FROM book_reading_progress WHERE book_id = :bookId LIMIT 1")
    suspend fun getBookReadingProgress(bookId: String): BookReadingProgressEntity?

    @Query("SELECT * FROM book_reading_progress")
    fun observeAllBookReadingProgress(): Flow<List<BookReadingProgressEntity>>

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

    /**
     * Live join of all books with their rooms and optional reading progress.
     * Ordered newest-added first; books never opened have NULL progress columns.
     */
    @Query(
        "SELECT " +
            "rb.id AS book_id, " +
            "rb.title AS book_title, " +
            "rb.document_uri AS document_uri, " +
            "rb.added_at AS added_at, " +
            "rr.id AS room_id, " +
            "rr.name AS room_name, " +
            "brp.current_page AS current_page, " +
            "brp.page_count AS page_count, " +
            "brp.updated_at AS updated_at " +
            "FROM room_books rb " +
            "INNER JOIN reading_rooms rr ON rb.room_id = rr.id " +
            "LEFT JOIN book_reading_progress brp ON brp.book_id = rb.id " +
            "ORDER BY rb.added_at DESC"
    )
    fun observeAllBooksWithProgress(): Flow<List<BookWithProgressRow>>

}
