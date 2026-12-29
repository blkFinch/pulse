package com.blkfinch.pulse.domain

import com.blkfinch.pulse.data.CheckInEntity
import com.blkfinch.pulse.data.RecordedObservation
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class DailyAggregationTest {
    private val chicago = ZoneId.of("America/Chicago")
    private val targetDate = LocalDate.of(2026, 3, 10)
    private val otherDate = LocalDate.of(2026, 3, 11)

    @Test
    fun aggregatesMoodAndLeavesSkippedLibidoNull() {
        val checkIns = listOf(
            checkIn("2026-03-10T14:00:00Z", mood = 1, energy = 2, libido = null),
            checkIn("2026-03-10T23:00:00Z", mood = 5, energy = null, libido = null),
            // Different local date must not leak into targetDate.
            checkIn("2026-03-11T15:00:00Z", mood = 4, energy = 5, libido = 5),
        )

        val summary = DailyAggregation.fromCheckIns(targetDate, checkIns)

        assertEquals(targetDate, summary.localDate)
        assertEquals(2, summary.checkInCount)
        assertEquals(2, summary.mood.count)
        assertEquals(3.0, summary.mood.mean!!, 1e-9)
        assertEquals(1, summary.energy.count)
        assertEquals(2.0, summary.energy.mean!!, 1e-9)
        assertEquals(0, summary.libido.count)
        assertNull(summary.libido.mean)
    }

    @Test
    fun emptyDayReturnsZeroCountsAndNullMeans() {
        val summary = DailyAggregation.fromCheckIns(targetDate, emptyList())

        assertEquals(0, summary.checkInCount)
        Metric.entries.forEach { metric ->
            assertEquals(0, summary.summaryFor(metric).count)
            assertNull(summary.summaryFor(metric).mean)
        }
    }

    @Test
    fun keepsMeansUnroundedAndGroupsByRecordedLocalDate() {
        val checkIns = listOf(
            checkIn("2026-03-10T15:00:00Z", mood = 2, energy = 1, libido = 5),
            checkIn("2026-03-10T19:00:00Z", mood = 3, energy = 5, libido = 5),
            checkIn("2026-03-11T15:00:00Z", mood = 1, energy = 5, libido = 5),
            checkIn("2026-03-11T17:00:00Z", mood = 5, energy = null, libido = null),
            checkIn("2026-03-11T21:00:00Z", mood = 5, energy = null, libido = null),
        )

        val byDate = DailyAggregation.byLocalDate(checkIns)

        assertEquals(setOf(targetDate, otherDate), byDate.keys)
        assertEquals(2.5, byDate.getValue(targetDate).mood.mean!!, 1e-9)
        assertEquals(11.0 / 3.0, byDate.getValue(otherDate).mood.mean!!, 1e-9)
        assertEquals(3, byDate.getValue(otherDate).mood.count)
        assertEquals(1, byDate.getValue(otherDate).energy.count)
        assertEquals(5.0, byDate.getValue(otherDate).energy.mean!!, 1e-9)
    }

    @Test
    fun rejectsOutOfRangeRatings() {
        val invalid = checkIn("2026-03-10T14:00:00Z", mood = 6, energy = null, libido = null)

        assertThrows(IllegalArgumentException::class.java) {
            DailyAggregation.fromCheckIns(targetDate, listOf(invalid))
        }
    }

    private fun checkIn(
        utc: String,
        mood: Int?,
        energy: Int?,
        libido: Int?,
    ): CheckInEntity {
        val time = ObservationTime.at(Instant.parse(utc), chicago)
        return CheckInEntity(
            id = UUID.randomUUID().toString(),
            observation = RecordedObservation(time),
            mood = mood,
            energy = energy,
            libido = libido,
            createdAt = time.instant,
            updatedAt = time.instant,
        )
    }
}
