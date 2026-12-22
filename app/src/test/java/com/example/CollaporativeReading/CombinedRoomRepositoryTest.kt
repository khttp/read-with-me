package com.example.CollaporativeReading

import com.example.CollaporativeReading.data.remote.CombinedRoomRepository
import com.example.CollaporativeReading.domain.model.BookWithProgress
import com.example.CollaporativeReading.domain.model.ReadingBook
import com.example.CollaporativeReading.domain.model.ReadingRoom
import com.example.CollaporativeReading.domain.repository.CloudLibraryProvider
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class CombinedRoomRepositoryTest {
    @Test
    fun signedInModeShowsOnlyCloudRoomsAndBooks() = runBlocking {
        val localRoom = ReadingRoom("local:1", "", "Local room", 1)
        val cloudRoom = ReadingRoom("cloud:1", "", "Shared room", 2, isShared = true)
        val localBook = book("local:1", "Local book")
        val cloudBook = book("cloud:1", "Shared book")
        val repository = CombinedRoomRepository(
            local = FakeLibrary(listOf(localRoom), listOf(localBook)),
            cloud = FakeLibrary(listOf(cloudRoom), listOf(cloudBook))
        )

        assertEquals(listOf(cloudRoom), repository.observeRooms().first())
        assertEquals(listOf(cloudBook), repository.observeAllBooksWithProgress().first())
    }

    @Test
    fun localModeContinuesShowingDeviceRoomsAndBooks() = runBlocking {
        val localRoom = ReadingRoom("local:1", "", "Local room", 1)
        val localBook = book("local:1", "Local book")
        val repository = CombinedRoomRepository(
            local = FakeLibrary(listOf(localRoom), listOf(localBook)),
            cloud = null
        )

        assertEquals(listOf(localRoom), repository.observeRooms().first())
        assertEquals(listOf(localBook), repository.observeAllBooksWithProgress().first())
    }

    @Test
    fun signedInRefreshDoesNotRefreshHiddenLocalData() = runBlocking {
        val local = FakeLibrary(emptyList(), emptyList())
        val cloud = FakeLibrary(emptyList(), emptyList())
        val repository = CombinedRoomRepository(local, cloud)

        repository.refresh()

        assertEquals(0, local.refreshCalls)
        assertEquals(1, cloud.refreshCalls)
    }

    private fun book(id: String, title: String) = BookWithProgress(
        bookId = id,
        bookTitle = title,
        documentUri = "$id.pdf",
        roomName = "",
        currentPage = null,
        pageCount = null,
        addedAt = 1
    )

    private class FakeLibrary(
        private val rooms: List<ReadingRoom>,
        private val books: List<BookWithProgress>
    ) : CloudLibraryProvider {
        var refreshCalls = 0

        override suspend fun refresh() {
            refreshCalls++
        }

        override fun observeRooms(): Flow<List<ReadingRoom>> = flowOf(rooms)
        override suspend fun createRoom(name: String): ReadingRoom = error("Unused in test")
        override suspend fun joinRoomByCode(code: String): ReadingRoom = error("Unused in test")
        override suspend fun renameRoom(roomId: String, newName: String) = Unit
        override suspend fun deleteRoom(roomId: String) = Unit
        override fun observeBooks(roomId: String): Flow<List<ReadingBook>> = flowOf(emptyList())
        override suspend fun addBook(
            roomId: String,
            title: String,
            documentUri: String
        ): ReadingBook = error("Unused in test")
        override suspend fun removeBook(bookId: String) = Unit
        override fun observeAllBooksWithProgress(): Flow<List<BookWithProgress>> = flowOf(books)
    }
}
