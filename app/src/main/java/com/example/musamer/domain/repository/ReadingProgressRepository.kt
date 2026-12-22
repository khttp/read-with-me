package com.example.musamer.domain.repository

import com.example.musamer.domain.model.BookReadingProgress
import com.example.musamer.domain.model.ReadingSession

interface ReadingProgressRepository {
    suspend fun getReadingSession(): ReadingSession?
    suspend fun saveReadingSession(session: ReadingSession)
    suspend fun getBookReadingProgress(bookId: String): BookReadingProgress?
    suspend fun saveBookReadingProgress(progress: BookReadingProgress)
}
