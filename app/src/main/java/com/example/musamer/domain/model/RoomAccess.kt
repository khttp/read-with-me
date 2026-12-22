package com.example.musamer.domain.model

data class RoomMember(
    val userId: String,
    val username: String,
    val displayName: String,
    val role: String,
    val isCreator: Boolean
)

data class RoomInvitation(
    val id: String,
    val roomId: String,
    val roomName: String,
    val requestType: String,
    val otherUsername: String
)

data class PendingRoomInvitations(
    val incoming: List<RoomInvitation> = emptyList(),
    val joinRequests: List<RoomInvitation> = emptyList()
)

sealed interface RoomCodeJoinResult {
    data class Joined(val room: ReadingRoom) : RoomCodeJoinResult
    data class ApprovalRequested(val roomName: String) : RoomCodeJoinResult
}
