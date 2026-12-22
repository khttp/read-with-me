package com.example.musamer.domain.model

data class ReadingRoom(
    val id: String,
    val code: String,
    val name: String,
    val createdAt: Long,
    val isShared: Boolean = false,
    val canManage: Boolean = true,
    val isCreator: Boolean = false
)
