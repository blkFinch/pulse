package com.blkfinch.pulse.domain

import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class ObservationTimeTest {
    private val chicago = ZoneId.of("America/Chicago")

    @Test
    fun utcAndRecordedLocalTimeRoundTripAtMillisecondPrecision() {
        val captured = ObservationTime.at(Instant.parse("2026-01-02T05:59:59.123456Z"), chicago)

        assertEquals(LocalDateTime.parse("2026-01-01T23:59:59.123"), captured.local)
        assertEquals(ZoneOffset.ofHours(-6), captured.offset)
        assertEquals(Instant.parse("2026-01-02T05:59:59.123Z"), captured.instant)
        assertEquals(captured, ObservationTime.resolveEdit(captured.local, captured.zone))
    }

    @Test
    fun editAfterTravelCanKeepRecordedZoneOrExplicitlyChangeIt() {
        val recorded = ObservationTime.at(Instant.parse("2026-01-02T05:00:00Z"), chicago)
        val localEdit = LocalDateTime.parse("2026-01-02T00:15:00")
        val newYork = ZoneId.of("America/New_York")

        assertEquals(
            Instant.parse("2026-01-02T06:15:00Z"),
            ObservationTime.resolveEdit(localEdit, recorded.zone).instant,
        )
        assertEquals(
            Instant.parse("2026-01-02T05:15:00Z"),
            ObservationTime.resolveEdit(localEdit, newYork).instant,
        )
    }

    @Test
    fun springGapIsRejectedWithNextValidLocalTime() {
        val exception = assertThrows(IllegalArgumentException::class.java) {
            ObservationTime.resolveEdit(LocalDateTime.parse("2026-03-08T02:30"), chicago)
        }
        assertTrue(exception.message.orEmpty().contains("2026-03-08T03:00"))
    }

    @Test
    fun fallOverlapRequiresOneOfTheTwoValidOffsets() {
        val repeatedHour = LocalDateTime.parse("2026-11-01T01:30")
        val earlier = ZoneOffset.ofHours(-5)
        val later = ZoneOffset.ofHours(-6)

        assertThrows(IllegalArgumentException::class.java) {
            ObservationTime.resolveEdit(repeatedHour, chicago)
        }
        assertThrows(IllegalArgumentException::class.java) {
            ObservationTime.resolveEdit(repeatedHour, chicago, ZoneOffset.UTC)
        }
        val first = ObservationTime.resolveEdit(repeatedHour, chicago, earlier)
        val second = ObservationTime.resolveEdit(repeatedHour, chicago, later)
        assertEquals(repeatedHour, first.local)
        assertEquals(repeatedHour, second.local)
        assertEquals(earlier, first.offset)
        assertEquals(later, second.offset)
        assertEquals(Instant.parse("2026-11-01T06:30:00Z"), first.instant)
        assertEquals(Instant.parse("2026-11-01T07:30:00Z"), second.instant)
    }
}
