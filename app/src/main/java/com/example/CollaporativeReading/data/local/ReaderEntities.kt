package com.example.CollaporativeReading.data.local

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/** The last PDF the reader should reopen, including its reading position and zoom. */
@Entity(tableName = "reading_session")
data class ReadingSessionEntity(
    @PrimaryKey val id: Int = 0,
    @ColumnInfo(name = "document_uri") val documentUri: String,
    @ColumnInfo(name = "current_page") val currentPage: Int,
    val zoom: Int,
    @ColumnInfo(name = "book_id") val bookId: String? = null
)

/** A page comment stored locally until the app has a sync backend. */
@Entity(
    tableName = "page_comments",
    indices = [Index(value = ["document_uri", "page_number"])]
)
data class PageCommentEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "document_uri") val documentUri: String,
    @ColumnInfo(name = "page_number") val pageNumber: Int,
    @ColumnInfo(name = "anchor_text") val anchorText: String? = null,
    val content: String,
    @ColumnInfo(name = "created_at") val createdAt: Long = System.currentTimeMillis(),
    @ColumnInfo(name = "updated_at", defaultValue = "0")
    val updatedAt: Long = System.currentTimeMillis(),
    @ColumnInfo(name = "deleted_at") val deletedAt: Long? = null
)

/** Local prototype room record; [id] stays the internal UUID and [code] is a short shareable code. */
@Entity(
    tableName = "reading_rooms",
    indices = [
        Index(value = ["created_at"]),
        Index(value = ["room_code"], unique = true)
    ]
)
data class ReadingRoomEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "room_code", defaultValue = "''") val code: String,
    val name: String,
    @ColumnInfo(name = "created_at") val createdAt: Long = System.currentTimeMillis()
)

/** A PDF registered in one local room. The source document is never modified. */
@Entity(
    tableName = "room_books",
    foreignKeys = [
        ForeignKey(
            entity = ReadingRoomEntity::class,
            parentColumns = ["id"],
            childColumns = ["room_id"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["room_id"])]
)
data class RoomBookEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "room_id") val roomId: String,
    val title: String,
    @ColumnInfo(name = "document_uri") val documentUri: String,
    @ColumnInfo(name = "added_at") val addedAt: Long = System.currentTimeMillis()
)

/** Per-book reading position for this local device. */
@Entity(
    tableName = "book_reading_progress",
    foreignKeys = [
        ForeignKey(
            entity = RoomBookEntity::class,
            parentColumns = ["id"],
            childColumns = ["book_id"],
            onDelete = ForeignKey.CASCADE
        )
    ]
)
data class BookReadingProgressEntity(
    @PrimaryKey @ColumnInfo(name = "book_id") val bookId: String,
    @ColumnInfo(name = "current_page") val currentPage: Int,
    val zoom: Int,
    /** Total pages in the PDF; 0 means not yet known (progress will be re-saved on first open). */
    @ColumnInfo(name = "page_count", defaultValue = "0") val pageCount: Int = 0,
    @ColumnInfo(name = "updated_at") val updatedAt: Long = System.currentTimeMillis()
)

/** A local freehand stroke stored as normalized page coordinates for stable zooming. */
@Entity(
    tableName = "freehand_strokes",
    foreignKeys = [
        ForeignKey(
            entity = RoomBookEntity::class,
            parentColumns = ["id"],
            childColumns = ["book_id"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["book_id", "page_number"])]
)
data class FreehandStrokeEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "book_id") val bookId: String,
    @ColumnInfo(name = "page_number") val pageNumber: Int,
    /** Semicolon-separated normalized x,y coordinate pairs. */
    val points: String,
    @ColumnInfo(name = "stroke_color") val strokeColor: Int,
    @ColumnInfo(name = "stroke_width_ratio") val strokeWidthRatio: Float = 0.005f,
    @ColumnInfo(name = "created_at") val createdAt: Long = System.currentTimeMillis(),
    @ColumnInfo(name = "undone_at") val undoneAt: Long? = null
)
