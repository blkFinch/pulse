package com.blkfinch.pulse.time

import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PulseClockTest {
    private val chicago = ZoneId.of("America/Chicago")

    @Test
    fun refreshesAtMinuteBoundaryFromSameInstantAndZone() = runTest {
        val clock = MutableClock(Instant.parse("2026-03-10T15:29:59.800Z"), chicago)
        val pulseClock = PulseClock(clock) { chicago }

        val job = launch { pulseClock.runWhileVisible() }
        runCurrent()
        assertEquals(Instant.parse("2026-03-10T15:29:59.800Z"), pulseClock.moment.value.instant)
        assertEquals(ZoneId.of("America/Chicago"), pulseClock.moment.value.zone)
        assertEquals("2026-03-10T10:29:59.800", pulseClock.moment.value.localDateTime.toString())

        clock.advanceBy(Duration.ofMillis(200))
        advanceTimeBy(200)
        runCurrent()
        assertEquals("2026-03-10T10:30", pulseClock.moment.value.localDateTime.toString())

        job.cancel()
        advanceUntilIdle()
    }

    @Test
    fun refreshOnRestartCatchesMidnightWhileNotVisible() = runTest {
        val clock = MutableClock(Instant.parse("2026-03-11T04:59:59Z"), chicago)
        val pulseClock = PulseClock(clock) { chicago }
        val firstRun = launch { pulseClock.runWhileVisible() }
        runCurrent()
        assertEquals("2026-03-10", pulseClock.moment.value.date.toString())
        firstRun.cancel()

        clock.advanceBy(Duration.ofSeconds(2))
        val resumed = launch { pulseClock.runWhileVisible() }
        runCurrent()
        assertEquals("2026-03-11", pulseClock.moment.value.date.toString())
        assertEquals("00:00:01", pulseClock.moment.value.time.toString())
        resumed.cancel()
    }

    @Test
    fun schedulesFromTheDisplayedLocalMomentAndRereadsZoneAtBoundary() = runTest {
        var zone: ZoneId = java.time.ZoneOffset.ofTotalSeconds(30)
        val clock = MutableClock(Instant.parse("2026-03-10T15:29:29.800Z"), zone)
        val pulseClock = PulseClock(clock) { zone }
        val job = backgroundScope.launch { pulseClock.runWhileVisible() }
        runCurrent()
        assertEquals("15:29:59.800", pulseClock.moment.value.time.toString())
        zone = chicago
        clock.advanceBy(Duration.ofMillis(200))
        advanceTimeBy(199)
        runCurrent()
        assertEquals("15:29:59.800", pulseClock.moment.value.time.toString())
        advanceTimeBy(1)
        runCurrent()
        assertEquals("10:29:30", pulseClock.moment.value.time.toString())
        job.cancel()
    }

    private class MutableClock(
        private var current: Instant,
        private val currentZone: ZoneId,
    ) : Clock() {
        override fun getZone(): ZoneId = currentZone

        override fun withZone(zone: ZoneId): Clock = MutableClock(current, zone)

        override fun instant(): Instant = current

        fun advanceBy(duration: Duration) {
            current = current.plus(duration)
        }
    }
}
