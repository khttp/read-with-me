package com.example.musamer.data.remote

import com.example.musamer.domain.model.BookWithProgress
import com.example.musamer.domain.model.ReadingBook
import com.example.musamer.domain.model.ReadingRoom
import com.example.musamer.domain.model.RoomCodeJoinResult
import com.example.musamer.domain.model.PendingRoomInvitations
import com.example.musamer.domain.model.RoomMember
import com.example.musamer.domain.repository.CloudLibraryProvider
import com.example.musamer.domain.repository.RoomRepository
import kotlinx.coroutines.flow.Flow

/**
 * Shows device-only data in local mode and cloud data while the cloud provider is active.
 * The cloud implementation is injected so replacing providers does not change UI code.
 */
class CombinedRoomRepository(
    private val local: RoomRepository,
    private val cloud: CloudLibraryProvider?
) : RoomRepository {
    override suspend fun refresh() {
        if (cloud == null) local.refresh() else cloud.refresh()
    }

    override fun observeRooms(): Flow<List<ReadingRoom>> =
        cloud?.observeRooms() ?: local.observeRooms()

    override suspend fun createRoom(name: String): ReadingRoom =
        cloud?.createRoom(name) ?: local.createRoom(name)

    override suspend fun joinRoomByCode(code: String): RoomCodeJoinResult =
        if (cloud != null) cloud.joinRoomByCode(code) else local.joinRoomByCode(code)

    override suspend fun renameRoom(roomId: String, newName: String) {
        if (roomId.isSharedId()) {
            requireNotNull(cloud) { "Shared rooms are unavailable." }.renameRoom(roomId, newName)
        } else {
            local.renameRoom(roomId, newName)
        }
    }

    override suspend fun deleteRoom(roomId: String) {
        if (roomId.isSharedId()) {
            requireNotNull(cloud) { "Shared rooms are unavailable." }.deleteRoom(roomId)
        } else {
            local.deleteRoom(roomId)
        }
    }

    override fun observeBooks(roomId: String): Flow<List<ReadingBook>> =
        if (roomId.isSharedId()) {
            requireNotNull(cloud) { "Shared rooms are unavailable." }.observeBooks(roomId)
        } else {
            local.observeBooks(roomId)
        }

    override suspend fun addBook(roomId: String, title: String, documentUri: String): ReadingBook =
        if (roomId.isSharedId()) {
            requireNotNull(cloud) { "Shared rooms are unavailable." }
                .addBook(roomId, title, documentUri)
        } else {
            local.addBook(roomId, title, documentUri)
        }

    override suspend fun removeBook(bookId: String) {
        if (bookId.isSharedId()) {
            requireNotNull(cloud) { "Shared rooms are unavailable." }.removeBook(bookId)
        } else {
            local.removeBook(bookId)
        }
    }

    override suspend fun inviteRoomUser(roomId: String, username: String) {
        requireNotNull(cloud) { "Room invitations are unavailable." }
            .inviteRoomUser(roomId, username)
    }

    override suspend fun listRoomMembers(roomId: String): List<RoomMember> =
        requireNotNull(cloud) { "Shared room members are unavailable." }
            .listRoomMembers(roomId)

    override suspend fun listPendingRoomInvitations(): PendingRoomInvitations =
        cloud?.listPendingRoomInvitations() ?: PendingRoomInvitations()

    override suspend fun respondToRoomInvitation(invitationId: String, accept: Boolean) {
        requireNotNull(cloud) { "Room invitations are unavailable." }
            .respondToRoomInvitation(invitationId, accept)
    }

    override suspend fun setRoomMemberOwner(roomId: String, userId: String, isOwner: Boolean) {
        requireNotNull(cloud) { "Room role management is unavailable." }
            .setRoomMemberOwner(roomId, userId, isOwner)
    }

    override suspend fun removeRoomMember(roomId: String, userId: String) {
        requireNotNull(cloud) { "Room member management is unavailable." }
            .removeRoomMember(roomId, userId)
    }

    override suspend fun resolveDocumentUri(documentUri: String): String =
        if (documentUri.startsWith(SHARED_DOCUMENT_PREFIX)) {
            requireNotNull(cloud) { "Shared PDF storage is unavailable." }
                .resolveDocumentUri(documentUri)
        } else {
            documentUri
        }

    override fun observeAllBooksWithProgress(): Flow<List<BookWithProgress>> =
        cloud?.observeAllBooksWithProgress() ?: local.observeAllBooksWithProgress()

    private fun String.isSharedId(): Boolean = startsWith(SHARED_ID_PREFIX)

    companion object {
        const val SHARED_ID_PREFIX = "cloud:"
        const val SHARED_DOCUMENT_PREFIX = "shared://"
    }
}
