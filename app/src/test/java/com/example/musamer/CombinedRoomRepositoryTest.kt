package com.example.musamer

import com.example.musamer.data.remote.CombinedRoomRepository
import com.example.musamer.domain.model.BookReadingProgress
import com.example.musamer.domain.model.BookWithProgress
import com.example.musamer.domain.model.ReadingBook
import com.example.musamer.domain.model.ReadingRoom
import com.example.musamer.domain.model.ReadingSession
import com.example.musamer.domain.model.RoomCodeJoinResult
import com.example.musamer.domain.repository.CloudLibraryProvider
import com.example.musamer.domain.repository.ReadingProgressRepository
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

    @Test
    fun signedInLibraryMergesLocalReadingProgress() = runBlocking {
        val cloudBook = book("cloud:1", "Shared book")
        val progress = BookReadingProgress(
            bookId = "cloud:1",
            currentPage = 4,
            zoom = 100,
            pageCount = 10
        )
        val repository = CombinedRoomRepository(
            local = FakeLibrary(emptyList(), emptyList()),
            cloud = FakeLibrary(emptyList(), listOf(cloudBook)),
            readingProgress = FakeReadingProgress(listOf(progress))
        )

        val result = repository.observeAllBooksWithProgress().first().single()
        assertEquals(4, result.currentPage)
        assertEquals(10, result.pageCount)
        assertEquals(50, result.progressPercent)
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
        override suspend fun joinRoomByCode(code: String): RoomCodeJoinResult = error("Unused in test")
        override suspend fun renameRoom(roomId: String, newName: String) = Unit
        override suspend fun deleteRoom(roomId: String) = Unit
        override fun observeBooks(roomId: String): Flow<List<ReadingBook>> = flowOf(emptyList())
        override suspend fun addBook(
            roomId: String,
            title: String,
            documentUri: String,
            onProgress: (Float) -> Unit
        ): ReadingBook = error("Unused in test")
        override suspend fun removeBook(bookId: String) = Unit
        override fun observeAllBooksWithProgress(): Flow<List<BookWithProgress>> = flowOf(books)
    }

    private class FakeReadingProgress(
        private val progress: List<BookReadingProgress>
    ) : ReadingProgressRepository {
        override suspend fun getReadingSession(): ReadingSession? = null
        override suspend fun saveReadingSession(session: ReadingSession) = Unit
        override suspend fun getBookReadingProgress(bookId: String): BookReadingProgress? =
            progress.firstOrNull { it.bookId == bookId }
        override suspend fun saveBookReadingProgress(progress: BookReadingProgress) = Unit
        override fun observeAllBookReadingProgress(): Flow<List<BookReadingProgress>> =
            flowOf(progress)
    }
}
