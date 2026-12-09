package com.example.CollaporativeReading.domain.model

data class ReadingBook(
    val id: String,
    val roomId: String,
    val title: String,
    val documentUri: String,
    val addedAt: Long
)
