package com.example.CollaporativeReading.data.local

import com.example.CollaporativeReading.domain.model.ReadingRoom
import com.example.CollaporativeReading.domain.model.ReadingBook
import com.example.CollaporativeReading.domain.repository.RoomRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.UUID

class LocalRoomRepository(private val readerDao: ReaderDao) : RoomRepository {
    override fun observeRooms(): Flow<List<ReadingRoom>> =
        readerDao.observeReadingRooms().map { rooms -> rooms.map(ReadingRoomEntity::toDomain) }

    override suspend fun createRoom(name: String): ReadingRoom {
        val room = ReadingRoomEntity(
            id = UUID.randomUUID().toString(),
            name = name.trim()
        )
        readerDao.insertReadingRoom(room)
        return room.toDomain()
    }

    override suspend fun renameRoom(roomId: String, newName: String) {
        readerDao.renameReadingRoom(roomId, newName.trim())
    }

    override suspend fun deleteRoom(roomId: String) {
        readerDao.deleteReadingRoom(roomId)
    }

    override fun observeBooks(roomId: String): Flow<List<ReadingBook>> =
        readerDao.observeRoomBooks(roomId).map { books -> books.map(RoomBookEntity::toDomain) }

    override suspend fun addBook(
        roomId: String,
        title: String,
        documentUri: String
    ): ReadingBook {
        val book = RoomBookEntity(
            id = UUID.randomUUID().toString(),
            roomId = roomId,
            title = title.trim(),
            documentUri = documentUri
        )
        readerDao.insertRoomBook(book)
        return book.toDomain()
    }

    override suspend fun removeBook(bookId: String) {
        readerDao.deleteRoomBook(bookId)
    }
}

private fun ReadingRoomEntity.toDomain() = ReadingRoom(
    id = id,
    name = name,
    createdAt = createdAt
)

private fun RoomBookEntity.toDomain() = ReadingBook(
    id = id,
    roomId = roomId,
    title = title,
    documentUri = documentUri,
    addedAt = addedAt
)
