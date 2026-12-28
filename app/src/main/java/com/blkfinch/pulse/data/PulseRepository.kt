package com.blkfinch.pulse.data

import androidx.room.withTransaction
import com.blkfinch.pulse.domain.ObservationTime
import java.time.Clock
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit
import java.util.UUID
import kotlinx.coroutines.flow.map

class PulseRepository internal constructor(
    private val database: PulseDatabase,
    private val clock: Clock = Clock.systemUTC(),
    private val currentZone: () -> ZoneId = ZoneId::systemDefault,
) {
    private val dao = database.pulseDao()

    fun observeCheckIns(day: LocalDate) = dao.observeCheckIns(day)

    fun observeEvents(day: LocalDate) = dao.observeEvents(day)

    fun observeEventTypes() = dao.observeEventTypes()

    fun observeReminderSettings() = dao.observeSettings().map(SettingsEntity::toReminderSettings)

    suspend fun saveCheckIn(mood: Int?, energy: Int?, libido: Int?): CheckInEntity {
        val ratings = listOfNotNull(mood, energy, libido)
        require(ratings.isNotEmpty() && ratings.all { it in 1..5 }) {
            "Select at least one rating from 1 to 5."
        }
        val time = ObservationTime.at(clock.instant(), currentZone())
        val checkIn = CheckInEntity(
            UUID.randomUUID().toString(), RecordedObservation(time), mood, energy, libido,
            createdAt = time.instant, updatedAt = time.instant,
        )
        dao.insertCheckIn(checkIn)
        return checkIn
    }

    suspend fun logEvent(eventTypeId: String): EventEntity {
        val time = ObservationTime.at(clock.instant(), currentZone())
        val event = EventEntity(
            UUID.randomUUID().toString(), RecordedObservation(time), eventTypeId, metadataJson = null,
            createdAt = time.instant, updatedAt = time.instant,
        )
        database.withTransaction {
            val eventType = dao.eventType(eventTypeId)
            check(eventType == null || !eventType.archived) {
                "Cannot log an archived event type."
            }
            dao.insertEvent(event)
        }
        return event
    }

    suspend fun editCheckInTime(
        id: String,
        local: LocalDateTime,
        offset: ZoneOffset? = null,
        zone: ZoneId? = null,
    ) {
        database.withTransaction {
            val record = requireNotNull(dao.checkIn(id)) { "Check-in no longer exists." }
            val time = ObservationTime.resolveEdit(local, zone ?: ZoneId.of(record.observation.zoneId), offset)
            dao.updateCheckIn(
                record.copy(
                    observation = RecordedObservation(time),
                    updatedAt = clock.instant().truncatedTo(ChronoUnit.MILLIS),
                ),
            )
        }
    }

    suspend fun editEventTime(
        id: String,
        local: LocalDateTime,
        offset: ZoneOffset? = null,
        zone: ZoneId? = null,
    ) {
        database.withTransaction {
            val record = requireNotNull(dao.event(id)) { "Event no longer exists." }
            val time = ObservationTime.resolveEdit(local, zone ?: ZoneId.of(record.observation.zoneId), offset)
            dao.updateEvent(
                record.copy(
                    observation = RecordedObservation(time),
                    updatedAt = clock.instant().truncatedTo(ChronoUnit.MILLIS),
                ),
            )
        }
    }

    suspend fun saveReminderSettings(settings: ReminderSettings) {
        check(dao.updateSettings(SettingsEntity(settings)) == 1) { "Reminder settings are missing." }
    }
}
