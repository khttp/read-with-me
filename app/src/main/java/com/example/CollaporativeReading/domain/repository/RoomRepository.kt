package com.example.CollaporativeReading.domain.repository

import com.example.CollaporativeReading.domain.model.BookWithProgress
import com.example.CollaporativeReading.domain.model.ReadingRoom
import com.example.CollaporativeReading.domain.model.ReadingBook
import kotlinx.coroutines.flow.Flow

interface RoomRepository {
    fun observeRooms(): Flow<List<ReadingRoom>>
    suspend fun createRoom(name: String): ReadingRoom
    suspend fun renameRoom(roomId: String, newName: String)
    suspend fun deleteRoom(roomId: String)
    fun observeBooks(roomId: String): Flow<List<ReadingBook>>
    suspend fun addBook(roomId: String, title: String, documentUri: String): ReadingBook
    suspend fun removeBook(bookId: String)
    /** All books across all rooms with their reading progress, ordered newest-added first. */
    fun observeAllBooksWithProgress(): Flow<List<BookWithProgress>>
}
