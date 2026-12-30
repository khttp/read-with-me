package com.example.musamer.ui.reader

import java.text.DateFormat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private const val MINUTE_MS = 60_000L
private const val HOUR_MS = 60 * MINUTE_MS

/** When a comment was added, such as "5 min ago", "Yesterday, 7:14 AM" or "30 Dec, 7:14 AM". */
internal fun commentDate(
    createdAt: Long,
    now: Long,
    timeFormat: DateFormat,
    locale: Locale = Locale.getDefault()
): String {
    val age = now - createdAt
    // The server clock can be slightly ahead of the phone.
    if (age < MINUTE_MS && age > -HOUR_MS) return "Just now"
    if (age in MINUTE_MS until HOUR_MS) return "${age / MINUTE_MS} min ago"

    val created = Calendar.getInstance().apply { timeInMillis = createdAt }
    val day = Calendar.getInstance().apply { timeInMillis = now }
    val time = timeFormat.format(Date(createdAt))
    if (created.isSameDayAs(day)) return "Today, $time"
    val thisYear = day.get(Calendar.YEAR)
    day.add(Calendar.DAY_OF_YEAR, -1)
    if (created.isSameDayAs(day)) return "Yesterday, $time"
    if (created.get(Calendar.YEAR) == thisYear) {
        return "${SimpleDateFormat("d MMM", locale).format(Date(createdAt))}, $time"
    }
    return SimpleDateFormat("d MMM yyyy", locale).format(Date(createdAt))
}

private fun Calendar.isSameDayAs(other: Calendar): Boolean =
    get(Calendar.YEAR) == other.get(Calendar.YEAR) &&
        get(Calendar.DAY_OF_YEAR) == other.get(Calendar.DAY_OF_YEAR)
