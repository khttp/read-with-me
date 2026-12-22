package com.example.musamer.domain.repository

import com.example.musamer.domain.model.FreehandStroke
import com.example.musamer.domain.model.PageComment
import kotlinx.coroutines.flow.Flow

interface SharedRoomAnnotationsRepository {
    fun observeSharedPageComments(bookId: String, pageNumber: Int): Flow<List<PageComment>>
    suspend fun refreshSharedPageComments(bookId: String, pageNumber: Int)
    suspend fun addSharedPageComment(
        bookId: String,
        pageNumber: Int,
        anchorText: String?,
        content: String
    )
    suspend fun editSharedPageComment(commentId: Long, content: String)
    suspend fun deleteSharedPageComment(commentId: Long)

    fun observeSharedStrokes(bookId: String, pageNumber: Int): Flow<List<FreehandStroke>>
    suspend fun refreshSharedStrokes(bookId: String, pageNumber: Int)
    suspend fun addSharedStroke(stroke: FreehandStroke, type: SharedStrokeType)
    suspend fun eraseSharedStrokes(bookId: String, strokeIds: List<String>)
    suspend fun setSharedStrokeUndone(
        strokeId: String,
        undoneAt: Long?
    )
}

enum class SharedStrokeType(val apiValue: String) {
    PEN("pen"),
    HIGHLIGHTER("highlighter")
}
