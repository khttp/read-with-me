package com.example.musamer.data.remote

import com.example.musamer.domain.model.PageComment
import com.example.musamer.domain.repository.CommentRepository
import com.example.musamer.domain.repository.SharedRoomAnnotationsRepository
import kotlinx.coroutines.flow.Flow

internal class RoomAwareCommentRepository(
    private val local: CommentRepository,
    private val shared: SharedRoomAnnotationsRepository?,
    private val sharedBookId: String?
) : CommentRepository {
    override fun observePageComments(
        documentUri: String,
        pageNumber: Int
    ): Flow<List<PageComment>> {
        return if (sharedBookId == null) {
            local.observePageComments(documentUri, pageNumber)
        } else {
            requireNotNull(shared) { "Shared comments are unavailable." }
                .observeSharedPageComments(sharedBookId, pageNumber)
        }
    }

    override suspend fun addPageComment(
        documentUri: String,
        pageNumber: Int,
        anchorText: String?,
        content: String
    ) {
        if (sharedBookId == null) {
            local.addPageComment(documentUri, pageNumber, anchorText, content)
        } else {
            requireNotNull(shared) { "Shared comments are unavailable." }
                .addSharedPageComment(sharedBookId, pageNumber, anchorText, content)
        }
    }

    override suspend fun editPageComment(
        commentId: Long,
        content: String,
        updatedAt: Long,
        isShared: Boolean
    ) {
        if (isShared) {
            requireNotNull(shared) { "Shared comments are unavailable." }
                .editSharedPageComment(commentId, content)
        } else {
            local.editPageComment(commentId, content, updatedAt)
        }
    }

    override suspend fun softDeletePageComment(
        commentId: Long,
        deletedAt: Long,
        isShared: Boolean
    ) {
        if (isShared) {
            requireNotNull(shared) { "Shared comments are unavailable." }
                .deleteSharedPageComment(commentId)
        } else {
            local.softDeletePageComment(commentId, deletedAt)
        }
    }
}
