package com.example.CollaporativeReading.domain.repository

import com.example.CollaporativeReading.domain.model.BookReadingProgress
import com.example.CollaporativeReading.domain.model.ReadingSession

interface ReadingProgressRepository {
    suspend fun getReadingSession(): ReadingSession?
    suspend fun saveReadingSession(session: ReadingSession)
    suspend fun getBookReadingProgress(bookId: String): BookReadingProgress?
    suspend fun saveBookReadingProgress(progress: BookReadingProgress)
}
