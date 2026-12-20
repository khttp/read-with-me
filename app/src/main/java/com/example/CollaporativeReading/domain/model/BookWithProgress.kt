package com.example.CollaporativeReading.domain.model

/**
 * A book and its reading progress, joined with the room it belongs to.
 * Used by the Library screen to display all books across all rooms.
 */
data class BookWithProgress(
    val bookId: String,
    val bookTitle: String,
    val documentUri: String,
    val roomName: String,
    /** Last page read (0-indexed). Null means never opened. */
    val currentPage: Int?,
    /** Total pages in the PDF. 0 or null means not yet known. */
    val pageCount: Int?,
    val addedAt: Long
) {
    /** Progress as a fraction 0.0–1.0, or 0.0 if page count is unknown. */
    val progressFraction: Float
        get() {
            val total = pageCount?.takeIf { it > 0 } ?: return 0f
            val current = currentPage ?: return 0f
            return ((current + 1).toFloat() / total).coerceIn(0f, 1f)
        }

    /** Progress as an integer percentage 0–100. */
    val progressPercent: Int get() = (progressFraction * 100).toInt()
}
