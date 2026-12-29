package com.blkfinch.pulse.time

import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class LocalMoment(
    val instant: Instant,
    val zone: ZoneId,
    val localDateTime: LocalDateTime,
) {
    val date: LocalDate get() = localDateTime.toLocalDate()
    val time: LocalTime get() = localDateTime.toLocalTime()
}

class PulseClock(
    private val clock: Clock = Clock.systemUTC(),
    private val currentZone: () -> ZoneId = ZoneId::systemDefault,
) {
    private val _moment = MutableStateFlow(readMoment())
    val moment: StateFlow<LocalMoment> = _moment.asStateFlow()

    suspend fun runWhileVisible() {
        while (currentCoroutineContext().isActive) {
            val now = readMoment()
            _moment.value = now
            // Schedule from the same local sample, rounding up to avoid an early tick.
            val elapsedMillis = now.time.second * 1_000L + now.time.nano / 1_000_000
            delay(60_000L - elapsedMillis)
        }
    }

    private fun readMoment(): LocalMoment {
        val instant = clock.instant()
        val zone = currentZone()
        return LocalMoment(instant, zone, LocalDateTime.ofInstant(instant, zone))
    }
}
