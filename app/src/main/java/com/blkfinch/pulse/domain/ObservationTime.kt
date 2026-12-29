package com.blkfinch.pulse.domain

import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit

@ConsistentCopyVisibility
data class ObservationTime private constructor(
    val instant: Instant,
    val local: LocalDateTime,
    val zone: ZoneId,
    val offset: ZoneOffset,
) {
    companion object {
        fun at(instant: Instant, zone: ZoneId): ObservationTime {
            val storedInstant = instant.truncatedTo(ChronoUnit.MILLIS)
            val local = storedInstant.atZone(zone)
            require(local.offset.totalSeconds % 60 == 0) {
                "Choose a time with an offset expressible in whole minutes."
            }
            return ObservationTime(storedInstant, local.toLocalDateTime(), zone, local.offset)
        }

        fun resolveEdit(
            local: LocalDateTime,
            zone: ZoneId,
            selectedOffset: ZoneOffset? = null,
        ): ObservationTime {
            val offsets = zone.rules.getValidOffsets(local)
            require(offsets.isNotEmpty()) {
                val transition = checkNotNull(zone.rules.getTransition(local))
                "This time does not exist in $zone. Try ${transition.dateTimeAfter} or later."
            }
            val offset = selectedOffset ?: requireNotNull(offsets.singleOrNull()) {
                "This local time occurs twice. Choose ${offsets.joinToString(" or ")}."
            }
            require(offset in offsets) { "The selected offset is invalid for this time in $zone." }
            return at(local.toInstant(offset), zone)
        }
    }
}
