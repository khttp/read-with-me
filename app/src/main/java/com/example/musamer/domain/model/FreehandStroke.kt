package com.example.musamer.domain.model

data class FreehandStroke(
    val id: String,
    val bookId: String,
    val pageNumber: Int,
    val points: String,
    val strokeColor: Int,
    val strokeWidthRatio: Float = 0.005f,
    val createdAt: Long = System.currentTimeMillis(),
    val undoneAt: Long? = null,
    val isShared: Boolean = false,
    val canEdit: Boolean = true
)
