package com.example.CollaporativeReading

import com.example.CollaporativeReading.data.remote.parseCloudTimestamp
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Test

class CloudflareWorkerLibraryProviderTest {
    @Test
    fun parsesSupabaseTimestampWithOffsetAndMicroseconds() {
        val timestamp = parseCloudTimestamp("2026-12-21T19:40:57.547097+00:00")

        assertEquals(Instant.parse("2026-12-21T19:40:57.547Z").toEpochMilli(), timestamp)
    }
}
