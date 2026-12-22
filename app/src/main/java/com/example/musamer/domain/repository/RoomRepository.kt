package com.example.musamer.domain.repository

import com.example.musamer.domain.model.BookWithProgress
import com.example.musamer.domain.model.ReadingRoom
import com.example.musamer.domain.model.ReadingBook
import kotlinx.coroutines.flow.Flow
import com.example.musamer.domain.model.PendingRoomInvitations
import com.example.musamer.domain.model.RoomCodeJoinResult
import com.example.musamer.domain.model.RoomMember

interface RoomRepository {
    suspend fun refresh() = Unit

    fun observeRooms(): Flow<List<ReadingRoom>>
    suspend fun createRoom(name: String): ReadingRoom
    suspend fun joinRoomByCode(code: String): RoomCodeJoinResult
    suspend fun renameRoom(roomId: String, newName: String)
    suspend fun deleteRoom(roomId: String)
    fun observeBooks(roomId: String): Flow<List<ReadingBook>>
    suspend fun addBook(roomId: String, title: String, documentUri: String): ReadingBook
    suspend fun removeBook(bookId: String)
    suspend fun inviteRoomUser(roomId: String, username: String) {
        error("Room invitations are unavailable.")
    }
    suspend fun listRoomMembers(roomId: String): List<RoomMember> = emptyList()
    suspend fun listPendingRoomInvitations(): PendingRoomInvitations = PendingRoomInvitations()
    suspend fun respondToRoomInvitation(invitationId: String, accept: Boolean) {
        error("Room invitations are unavailable.")
    }
    suspend fun setRoomMemberOwner(roomId: String, userId: String, isOwner: Boolean) {
        error("Room role management is unavailable.")
    }
    suspend fun removeRoomMember(roomId: String, userId: String) {
        error("Room member management is unavailable.")
    }
    suspend fun resolveDocumentUri(documentUri: String): String = documentUri
    /** All books across all rooms with their reading progress, ordered newest-added first. */
    fun observeAllBooksWithProgress(): Flow<List<BookWithProgress>>
}

/** Cloud implementation selected by the app's provider factory. */
interface CloudLibraryProvider : RoomRepository {
    val sharedAnnotations: SharedRoomAnnotationsRepository?
        get() = null
}
