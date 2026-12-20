package com.example.CollaporativeReading.data.local

import com.example.CollaporativeReading.domain.model.BookReadingProgress as BookReadingProgressModel
import com.example.CollaporativeReading.domain.model.FreehandStroke
import com.example.CollaporativeReading.domain.model.PageComment
import com.example.CollaporativeReading.domain.model.ReadingSession
import com.example.CollaporativeReading.domain.repository.AnnotationRepository
import com.example.CollaporativeReading.domain.repository.CommentRepository
import com.example.CollaporativeReading.domain.repository.ReadingProgressRepository
import com.example.CollaporativeReading.domain.repository.RoomRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class LocalReaderRepositories(
    val rooms: RoomRepository,
    val readingProgress: ReadingProgressRepository,
    val comments: CommentRepository,
    val annotations: AnnotationRepository
) {
    companion object {
        fun create(database: ReaderDatabase): LocalReaderRepositories {
            val readerDao = database.readerDao()
            return LocalReaderRepositories(
                rooms = LocalRoomRepository(readerDao),
                readingProgress = LocalReadingProgressRepository(readerDao),
                comments = LocalCommentRepository(readerDao),
                annotations = LocalAnnotationRepository(readerDao)
            )
        }
    }
}

class LocalReadingProgressRepository(
    private val readerDao: ReaderDao
) : ReadingProgressRepository {
    override suspend fun getReadingSession(): ReadingSession? =
        readerDao.getReadingSession()?.toDomain()

    override suspend fun saveReadingSession(session: ReadingSession) {
        readerDao.saveReadingSession(session.toEntity())
    }

    override suspend fun getBookReadingProgress(bookId: String): BookReadingProgressModel? =
        readerDao.getBookReadingProgress(bookId)?.toDomain()

    override suspend fun saveBookReadingProgress(progress: BookReadingProgressModel) {
        readerDao.saveBookReadingProgress(progress.toEntity())
    }
}

class LocalCommentRepository(
    private val readerDao: ReaderDao
) : CommentRepository {
    override fun observePageComments(
        documentUri: String,
        pageNumber: Int
    ): Flow<List<PageComment>> =
        readerDao.observePageComments(documentUri, pageNumber)
            .map { comments -> comments.map(PageCommentEntity::toDomain) }

    override suspend fun addPageComment(
        documentUri: String,
        pageNumber: Int,
        anchorText: String?,
        content: String
    ) {
        readerDao.addPageComment(
            PageCommentEntity(
                documentUri = documentUri,
                pageNumber = pageNumber,
                anchorText = anchorText,
                content = content
            )
        )
    }

    override suspend fun editPageComment(commentId: Long, content: String, updatedAt: Long) {
        readerDao.editPageComment(commentId, content, updatedAt)
    }

    override suspend fun softDeletePageComment(commentId: Long, deletedAt: Long) {
        readerDao.softDeletePageComment(commentId, deletedAt)
    }
}

class LocalAnnotationRepository(
    private val readerDao: ReaderDao
) : AnnotationRepository {
    override fun observeFreehandStrokes(
        bookId: String,
        pageNumber: Int
    ): Flow<List<FreehandStroke>> =
        readerDao.observeFreehandStrokes(bookId, pageNumber)
            .map { strokes -> strokes.map(FreehandStrokeEntity::toDomain) }

    override suspend fun addFreehandStroke(stroke: FreehandStroke) {
        readerDao.addFreehandStroke(stroke.toEntity())
    }

    override suspend fun eraseFreehandStrokes(strokeIds: List<String>) {
        readerDao.eraseFreehandStrokes(strokeIds)
    }

    override suspend fun undoLastFreehandStroke(bookId: String, pageNumber: Int, undoneAt: Long) {
        readerDao.undoLastFreehandStroke(bookId, pageNumber, undoneAt)
    }

    override suspend fun redoLastFreehandStroke(bookId: String, pageNumber: Int) {
        readerDao.redoLastFreehandStroke(bookId, pageNumber)
    }
}

private fun ReadingSessionEntity.toDomain() = ReadingSession(
    documentUri = documentUri,
    currentPage = currentPage,
    zoom = zoom,
    bookId = bookId
)

private fun ReadingSession.toEntity() = ReadingSessionEntity(
    documentUri = documentUri,
    currentPage = currentPage,
    zoom = zoom,
    bookId = bookId
)

private fun BookReadingProgressEntity.toDomain() = BookReadingProgressModel(
    bookId = bookId,
    currentPage = currentPage,
    zoom = zoom,
    pageCount = pageCount
)

private fun BookReadingProgressModel.toEntity() = BookReadingProgressEntity(
    bookId = bookId,
    currentPage = currentPage,
    zoom = zoom,
    pageCount = pageCount
)

private fun PageCommentEntity.toDomain() = PageComment(
    id = id,
    documentUri = documentUri,
    pageNumber = pageNumber,
    anchorText = anchorText,
    content = content,
    createdAt = createdAt,
    updatedAt = updatedAt,
    deletedAt = deletedAt
)

private fun FreehandStrokeEntity.toDomain() = FreehandStroke(
    id = id,
    bookId = bookId,
    pageNumber = pageNumber,
    points = points,
    strokeColor = strokeColor,
    strokeWidthRatio = strokeWidthRatio,
    createdAt = createdAt,
    undoneAt = undoneAt
)

private fun FreehandStroke.toEntity() = FreehandStrokeEntity(
    id = id,
    bookId = bookId,
    pageNumber = pageNumber,
    points = points,
    strokeColor = strokeColor,
    strokeWidthRatio = strokeWidthRatio,
    createdAt = createdAt,
    undoneAt = undoneAt
)
