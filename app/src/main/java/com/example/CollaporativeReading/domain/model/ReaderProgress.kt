package com.example.CollaporativeReading.domain.model

data class ReadingSession(
    val documentUri: String,
    val currentPage: Int,
    val zoom: Int,
    val bookId: String?
)

data class BookReadingProgress(
    val bookId: String,
    val currentPage: Int,
    val zoom: Int,
    val pageCount: Int
)
