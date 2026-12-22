package com.example.musamer.domain.repository

import com.example.musamer.domain.model.FreehandStroke
import kotlinx.coroutines.flow.Flow

interface AnnotationRepository {
    fun observeFreehandStrokes(bookId: String, pageNumber: Int): Flow<List<FreehandStroke>>
    suspend fun addFreehandStroke(stroke: FreehandStroke)
    suspend fun eraseFreehandStrokes(strokeIds: List<String>)
    suspend fun undoLastFreehandStroke(bookId: String, pageNumber: Int, undoneAt: Long)
    suspend fun redoLastFreehandStroke(bookId: String, pageNumber: Int)
}
