package dev.sergi.loteria.ui.decimos

import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Test

class DecimosTimestampFormatTest {
    @Test
    fun `winter instant formats in central european time`() {
        assertEquals(
            "22/12/2026 10:05",
            formatDrawTimestamp(Instant.parse("2026-12-22T09:05:00Z").toEpochMilli()),
        )
    }

    @Test
    fun `summer instant formats in central european summer time`() {
        assertEquals(
            "01/07/2026 12:00",
            formatDrawTimestamp(Instant.parse("2026-07-01T10:00:00Z").toEpochMilli()),
        )
    }

    @Test
    fun `epoch zero formats in madrid time`() {
        assertEquals("01/01/1970 01:00", formatDrawTimestamp(0L))
    }
}
