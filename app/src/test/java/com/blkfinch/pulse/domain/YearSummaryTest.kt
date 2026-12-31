package com.blkfinch.pulse.domain

import com.blkfinch.pulse.data.CheckInEntity
import com.blkfinch.pulse.data.EventEntity
import com.blkfinch.pulse.data.RecordedObservation
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class YearSummaryTest {
    private val chicago = ZoneId.of("America/Chicago")
    private val year = 2028
    private val firstDate = LocalDate.of(year, 3, 10)
    private val secondDate = LocalDate.of(year, 3, 11)
    private val leapDay = LocalDate.of(year, 2, 29)
    private val eventTypeId = "00000000-0000-4000-8000-000000000001"

    @Test
    fun annualMoodMeanUsesEqualWeightDailyMeansAndLeavesMissingLibidoNull() {
        // M1.3 fixture: Mood 1 and 5 on one day, Libido skipped on both check-ins.
        val summary = YearSummary.from(
            year = year,
            checkIns = listOf(
                checkIn("2028-03-10T14:00:00Z", mood = 1, energy = 2, libido = null),
                checkIn("2028-03-10T23:00:00Z", mood = 5, energy = null, libido = null),
                // A different recorded local year must not leak into this summary.
                checkIn("2027-12-31T18:00:00Z", mood = 5, energy = 5, libido = 5),
            ),
            events = emptyList(),
        )

        val mood = summary.metric(Metric.MOOD)
        assertEquals(1, mood.includedDays)
        assertEquals(3.0, mood.annualMean!!, 1e-9)
        assertEquals(2, mood.dailySummary(firstDate).count)
        assertEquals(3.0, mood.dailySummary(firstDate).mean!!, 1e-9)

        val libido = summary.metric(Metric.LIBIDO)
        assertEquals(0, libido.includedDays)
        assertNull(libido.annualMean)
        assertEquals(0, libido.dailySummary(firstDate).count)
        assertNull(libido.dailySummary(firstDate).mean)
    }

    @Test
    fun secondDayWithMoodFiveRaisesAnnualMeanToFour() {
        val summary = YearSummary.from(
            year = year,
            checkIns = moodFixture() + checkIn("2028-03-11T15:00:00Z", mood = 5, energy = null, libido = null),
            events = emptyList(),
        )

        val mood = summary.metric(Metric.MOOD)
        assertEquals(2, mood.includedDays)
        assertEquals(listOf(3.0, 5.0), listOf(firstDate, secondDate).map { mood.dailySummary(it).mean!! })
        assertEquals(4.0, mood.annualMean!!, 1e-9)
    }

    @Test
    fun eventOnlyLeapDayLeavesAnnualMeanUnchanged() {
        val checkIns = moodFixture() + checkIn("2028-03-11T15:00:00Z", mood = 5, energy = null, libido = null)
        val withoutLeapEvent = YearSummary.from(year, checkIns, emptyList())
        val withLeapEvent = YearSummary.from(
            year,
            checkIns,
            listOf(event("2028-02-29T18:00:00Z", eventTypeId)),
        )

        assertEquals(4.0, withoutLeapEvent.metric(Metric.MOOD).annualMean!!, 1e-9)
        assertEquals(4.0, withLeapEvent.metric(Metric.MOOD).annualMean!!, 1e-9)
        assertEquals(2, withLeapEvent.metric(Metric.MOOD).includedDays)
        assertEquals(leapDay, LocalDate.of(year, 2, 29))
        assertEquals(1, withLeapEvent.events(eventTypeId).occurrenceCount(leapDay))
        assertNull(withLeapEvent.events(eventTypeId).pixelCategory(firstDate))
    }

    @Test
    fun dailyMeanHalfRoundsUpForPixelOnly() {
        // Mood 2 and 3 average 2.5: pixel category 3, annual mean stays 2.5.
        val summary = YearSummary.from(
            year = year,
            checkIns = listOf(
                checkIn("2028-03-10T14:00:00Z", mood = 2, energy = null, libido = null),
                checkIn("2028-03-10T16:00:00Z", mood = 3, energy = null, libido = null),
            ),
            events = emptyList(),
        )

        val mood = summary.metric(Metric.MOOD)
        assertEquals(2.5, mood.dailySummary(firstDate).mean!!, 1e-9)
        assertEquals(2.5, mood.annualMean!!, 1e-9)
        assertEquals(3, mood.pixelCategory(firstDate))
        assertNull(mood.pixelCategory(secondDate))
        assertEquals(2, YearSummary.pixelCategory(2.4))
        assertEquals(4, YearSummary.pixelCategory(3.5))
    }

    @Test
    fun countsEventsDirectlyByTypeAndRecordedLocalDate() {
        val otherTypeId = "00000000-0000-4000-8000-000000000002"
        val summary = YearSummary.from(
            year = year,
            checkIns = listOf(
                checkIn("2028-03-10T14:00:00Z", mood = 4, energy = null, libido = null),
                checkIn("2028-03-10T16:00:00Z", mood = 4, energy = null, libido = null),
            ),
            events = listOf(
                event("2028-03-10T15:00:00Z", eventTypeId),
                event("2028-03-11T03:30:00Z", eventTypeId), // 2028-03-10 21:30 in Chicago
                event("2028-02-29T18:00:00Z", eventTypeId),
                event("2028-03-10T17:00:00Z", otherTypeId),
                event("2027-03-10T17:00:00Z", eventTypeId),
            ),
        )

        val events = summary.events(eventTypeId)
        assertEquals(2, events.recordedDays)
        assertEquals(3, events.totalOccurrences)
        assertEquals(2, events.occurrenceCount(firstDate))
        assertEquals(1, events.occurrenceCount(leapDay))
        assertEquals(0, events.occurrenceCount(secondDate))
        assertEquals(2, events.pixelCategory(firstDate))
        assertNull(events.pixelCategory(secondDate))
        assertEquals(1, summary.events(otherTypeId).totalOccurrences)
        assertEquals(0, summary.events("missing-type").totalOccurrences)
        assertEquals(5, YearSummary.eventPixelCategory(6))
    }

    private fun moodFixture(): List<CheckInEntity> = listOf(
        checkIn("2028-03-10T14:00:00Z", mood = 1, energy = 2, libido = null),
        checkIn("2028-03-10T23:00:00Z", mood = 5, energy = null, libido = null),
    )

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

    private fun event(utc: String, eventTypeId: String): EventEntity {
        val time = ObservationTime.at(Instant.parse(utc), chicago)
        return EventEntity(
            id = UUID.randomUUID().toString(),
            observation = RecordedObservation(time),
            eventTypeId = eventTypeId,
            metadataJson = null,
            createdAt = time.instant,
            updatedAt = time.instant,
        )
    }
}
