package com.example.musamer.data.local

import com.example.musamer.domain.model.BookWithProgress
import com.example.musamer.domain.model.ReadingRoom
import com.example.musamer.domain.model.ReadingBook
import com.example.musamer.domain.model.RoomCodeJoinResult
import com.example.musamer.domain.repository.RoomRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.security.SecureRandom
import java.util.UUID

class LocalRoomRepository(private val readerDao: ReaderDao) : RoomRepository {
    private val random = SecureRandom()

    override fun observeRooms(): Flow<List<ReadingRoom>> =
        readerDao.observeReadingRooms().map { rooms -> rooms.map(ReadingRoomEntity::toDomain) }

    override suspend fun createRoom(name: String): ReadingRoom {
        val room = ReadingRoomEntity(
            id = UUID.randomUUID().toString(),
            code = generateUniqueRoomCode(),
            name = name.trim()
        )
        readerDao.insertReadingRoom(room)
        return room.toDomain()
    }

    override suspend fun joinRoomByCode(code: String): RoomCodeJoinResult {
        val room = readerDao.getReadingRoomByCode(code.trim().uppercase())
            ?: error("No room with that code exists on this device.")
        return RoomCodeJoinResult.Joined(room.toDomain())
    }

    private suspend fun generateUniqueRoomCode(): String {
        while (true) {
            val candidate = buildString(9) {
                repeat(4) { append(CODE_ALPHABET[random.nextInt(CODE_ALPHABET.length)]) }
                append('-')
                repeat(4) { append(CODE_ALPHABET[random.nextInt(CODE_ALPHABET.length)]) }
            }
            if (!readerDao.roomCodeExists(candidate)) return candidate
        }
    }

    private companion object {
        // Excludes visually ambiguous characters (0/O, 1/I/L) for easy sharing.
        const val CODE_ALPHABET = "ABCDEFGHJKMNPQRSTUVWXYZ23456789"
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
        documentUri: String,
        onProgress: (Float) -> Unit
    ): ReadingBook {
        val book = RoomBookEntity(
            id = UUID.randomUUID().toString(),
            roomId = roomId,
            title = title.trim(),
            documentUri = documentUri
        )
        // Local rooms are stored on the device, so no PDF limit applies.
        readerDao.insertRoomBook(book)
        return book.toDomain()
    }

    override suspend fun removeBook(bookId: String) {
        readerDao.deleteRoomBook(bookId)
    }

    override fun observeAllBooksWithProgress(): Flow<List<BookWithProgress>> =
        readerDao.observeAllBooksWithProgress().map { rows ->
            rows.map { row ->
                BookWithProgress(
                    bookId = row.bookId,
                    bookTitle = row.bookTitle,
                    documentUri = row.documentUri,
                    roomName = row.roomName,
                    currentPage = row.currentPage,
                    pageCount = row.pageCount,
                    addedAt = row.addedAt,
                    roomId = row.roomId
                )
            }
        }
}

private fun ReadingRoomEntity.toDomain() = ReadingRoom(
    id = id,
    code = code,
    name = name,
    createdAt = createdAt,
    isShared = false
)

private fun RoomBookEntity.toDomain() = ReadingBook(
    id = id,
    roomId = roomId,
    title = title,
    documentUri = documentUri,
    addedAt = addedAt,
    isShared = false
)
