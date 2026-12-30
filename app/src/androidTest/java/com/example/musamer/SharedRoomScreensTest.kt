package com.example.musamer

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.musamer.domain.model.BookWithProgress
import com.example.musamer.domain.model.PendingRoomInvitations
import com.example.musamer.domain.model.ReadingBook
import com.example.musamer.domain.model.ReadingRoom
import com.example.musamer.domain.model.RoomCodeJoinResult
import com.example.musamer.domain.model.RoomInvitation
import com.example.musamer.domain.model.RoomMember
import com.example.musamer.domain.model.UserProfile
import com.example.musamer.domain.repository.RoomRepository
import com.example.musamer.ui.rooms.HomeScreen
import com.example.musamer.ui.theme.AppearanceState
import com.example.musamer.ui.theme.MusamerTheme
import com.example.musamer.ui.theme.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Runs the signed-in home screens against an in-memory backend. */
@RunWith(AndroidJUnit4::class)
class SharedRoomScreensTest {
    @get:Rule
    val compose = createComposeRule()

    private val preferences = InstrumentationRegistry.getInstrumentation().targetContext
        .getSharedPreferences("shared_room_screens_test", Context.MODE_PRIVATE)
    private val repository = FakeCloud()

    @Before
    fun clearPreferences() {
        preferences.edit().clear().commit()
    }

    private fun showHome() {
        compose.setContent {
            var roomId by remember { mutableStateOf<String?>(null) }
            MusamerTheme(remember { AppearanceState(preferences) }) {
                HomeScreen(
                    repository = repository,
                    lastOpenedBookId = "b1",
                    lastOpenedDocumentUri = null,
                    profile = UserProfile("u1", "yara@example.com", "Yara", username = "yara"),
                    sharedRoomsEnabled = true,
                    onSignOut = {},
                    onDeleteAccount = {},
                    onOpenBook = {},
                    selectedRoomId = roomId,
                    onSelectedRoomIdChange = { roomId = it }
                )
            }
        }
        compose.waitForIdle()
    }

    @Test
    fun roomsTabShowsCountsProgressAndInvitations() {
        showHome()
        compose.onNodeWithText("Shared · 2 books").assertIsDisplayed()
        compose.onNodeWithText("Page 65 of 412").assertIsDisplayed()
        compose.onNodeWithText("@omar invited you to Book club").assertIsDisplayed()

        compose.onNodeWithText("Accept").performClick()
        compose.waitForIdle()
        assertEquals(listOf("i1" to true), repository.responses)
    }

    @Test
    fun newRoomOffersCreateAndJoin() {
        showHome()
        compose.onNodeWithContentDescription("New room").performClick()
        compose.onNodeWithText("Create a room").assertIsDisplayed()
        compose.onNodeWithText("Join with a code").performClick()
        compose.onNodeWithText("Join a shared room").assertIsDisplayed()
    }

    @Test
    fun creatorManagesMembersFromTheRoom() {
        showHome()
        compose.onNodeWithText("Sunday readers").performClick()
        compose.onNodeWithText("Books · 2 of 3").assertIsDisplayed()
        compose.onNodeWithText("3 members").performClick()
        compose.onNodeWithText("@yara · Creator").assertIsDisplayed()
        compose.onNodeWithContentDescription("Remove Amal").performClick()
        compose.waitForIdle()
        assertEquals(listOf("u2"), repository.removed)
    }

    @Test
    fun oldDarkThemeChoiceIsKept() {
        preferences.edit().putBoolean("dark_theme", true).commit()
        assertEquals(ThemeMode.DARK, AppearanceState(preferences).themeMode)
        AppearanceState(preferences).selectThemeMode(ThemeMode.SYSTEM)
        assertEquals(ThemeMode.SYSTEM, AppearanceState(preferences).themeMode)
    }

    private class FakeCloud : RoomRepository {
        val responses = mutableListOf<Pair<String, Boolean>>()
        val removed = mutableListOf<String>()
        private val room = ReadingRoom(
            "r1", "K7MP-4W9Q", "Sunday readers", 1, isShared = true, isCreator = true
        )
        private val books = listOf("b1" to "Pride and Prejudice", "b2" to "Walden")

        override fun observeRooms(): Flow<List<ReadingRoom>> = MutableStateFlow(listOf(room))
        override fun observeBooks(roomId: String): Flow<List<ReadingBook>> = MutableStateFlow(
            books.map { (id, title) -> ReadingBook(id, "r1", title, "shared://$id", 1, true) }
        )
        override fun observeAllBooksWithProgress(): Flow<List<BookWithProgress>> = MutableStateFlow(
            books.map { (id, title) ->
                BookWithProgress(
                    bookId = id,
                    bookTitle = title,
                    documentUri = "shared://$id",
                    roomName = "Sunday readers",
                    currentPage = if (id == "b1") 64 else null,
                    pageCount = if (id == "b1") 412 else null,
                    addedAt = 1,
                    roomId = "r1"
                )
            }
        )
        override suspend fun listRoomMembers(roomId: String) = listOf(
            RoomMember("u1", "yara", "Yara", "owner", isCreator = true),
            RoomMember("u2", "amal", "Amal", "member", isCreator = false),
            RoomMember("u3", "omar", "Omar", "member", isCreator = false)
        )
        override suspend fun listPendingRoomInvitations() = PendingRoomInvitations(
            incoming = listOf(RoomInvitation("i1", "r2", "Book club", "username_invite", "omar"))
        )
        override suspend fun respondToRoomInvitation(invitationId: String, accept: Boolean) {
            responses += invitationId to accept
        }
        override suspend fun removeRoomMember(roomId: String, userId: String) {
            removed += userId
        }
        override suspend fun createRoom(name: String): ReadingRoom = error("Unused in test")
        override suspend fun joinRoomByCode(code: String): RoomCodeJoinResult = error("Unused in test")
        override suspend fun renameRoom(roomId: String, newName: String) = Unit
        override suspend fun deleteRoom(roomId: String) = Unit
        override suspend fun addBook(
            roomId: String,
            title: String,
            documentUri: String,
            onProgress: (Float) -> Unit
        ): ReadingBook = error("Unused in test")
        override suspend fun removeBook(bookId: String) = Unit
    }
}
