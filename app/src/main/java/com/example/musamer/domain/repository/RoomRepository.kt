package com.example.musamer.domain.repository

import com.example.musamer.domain.model.BookWithProgress
import com.example.musamer.domain.model.ReadingRoom
import com.example.musamer.domain.model.ReadingBook
import kotlinx.coroutines.flow.Flow

interface RoomRepository {
    suspend fun refresh() = Unit

    fun observeRooms(): Flow<List<ReadingRoom>>
    suspend fun createRoom(name: String): ReadingRoom
    suspend fun joinRoomByCode(code: String): ReadingRoom
    suspend fun renameRoom(roomId: String, newName: String)
    suspend fun deleteRoom(roomId: String)
    fun observeBooks(roomId: String): Flow<List<ReadingBook>>
    suspend fun addBook(roomId: String, title: String, documentUri: String): ReadingBook
    suspend fun removeBook(bookId: String)
    suspend fun resolveDocumentUri(documentUri: String): String = documentUri
    /** All books across all rooms with their reading progress, ordered newest-added first. */
    fun observeAllBooksWithProgress(): Flow<List<BookWithProgress>>
}

/** Cloud implementation selected by the app's provider factory. */
interface CloudLibraryProvider : RoomRepository {
    val sharedAnnotations: SharedRoomAnnotationsRepository?
        get() = null
}
