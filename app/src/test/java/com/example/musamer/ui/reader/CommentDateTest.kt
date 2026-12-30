package com.example.musamer.ui.reader

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Test

class CommentDateTest {
    private val now = at(2026, Calendar.JANUARY, 1, 9, 30)

    private fun at(year: Int, month: Int, day: Int, hour: Int, minute: Int): Long =
        Calendar.getInstance().apply {
            clear()
            set(year, month, day, hour, minute)
        }.timeInMillis

    private fun format(createdAt: Long) =
        commentDate(createdAt, now, SimpleDateFormat("HH:mm", Locale.US), Locale.US)

    @Test
    fun recentCommentsUseRelativeTime() {
        assertEquals("Just now", format(now - 20_000))
        assertEquals("Just now", format(now + 5_000))
        assertEquals("1 min ago", format(now - 60_000))
        assertEquals("59 min ago", format(now - 59 * 60_000))
    }

    @Test
    fun olderCommentsUseTheDate() {
        assertEquals("Today, 08:30", format(at(2026, Calendar.JANUARY, 1, 8, 30)))
        // Yesterday was in the previous year.
        assertEquals("Yesterday, 23:10", format(at(2025, Calendar.DECEMBER, 31, 23, 10)))
        assertEquals("30 Dec 2025", format(at(2025, Calendar.DECEMBER, 30, 7, 14)))
    }

    @Test
    fun commentsFromThisYearLeaveOutTheYear() {
        val june = at(2026, Calendar.JUNE, 20, 12, 0)
        assertEquals(
            "3 Feb, 07:14",
            commentDate(
                at(2026, Calendar.FEBRUARY, 3, 7, 14), june,
                SimpleDateFormat("HH:mm", Locale.US), Locale.US
            )
        )
    }
}
