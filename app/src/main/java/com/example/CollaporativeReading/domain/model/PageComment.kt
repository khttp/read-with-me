package com.example.CollaporativeReading.domain.model

data class PageComment(
    val id: Long,
    val documentUri: String,
    val pageNumber: Int,
    val anchorText: String?,
    val content: String,
    val createdAt: Long,
    val updatedAt: Long,
    val deletedAt: Long?
)
