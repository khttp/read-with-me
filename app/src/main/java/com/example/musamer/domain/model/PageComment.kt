package com.example.musamer.domain.model

data class PageComment(
    val id: Long,
    val documentUri: String,
    val pageNumber: Int,
    val anchorText: String?,
    val content: String,
    val createdAt: Long,
    val updatedAt: Long,
    val deletedAt: Long?,
    val isShared: Boolean = false,
    val canEdit: Boolean = true,
    val authorDisplayName: String = "",
    val authorUsername: String = ""
)
