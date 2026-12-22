package com.example.musamer.domain.repository

import com.example.musamer.domain.model.PageComment
import kotlinx.coroutines.flow.Flow

interface CommentRepository {
    fun observePageComments(documentUri: String, pageNumber: Int): Flow<List<PageComment>>
    suspend fun addPageComment(
        documentUri: String,
        pageNumber: Int,
        anchorText: String?,
        content: String
    )
    suspend fun editPageComment(
        commentId: Long,
        content: String,
        updatedAt: Long,
        isShared: Boolean = false
    )
    suspend fun softDeletePageComment(
        commentId: Long,
        deletedAt: Long,
        isShared: Boolean = false
    )
}
