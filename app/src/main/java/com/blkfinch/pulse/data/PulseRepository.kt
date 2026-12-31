package com.blkfinch.pulse.data

import androidx.room.withTransaction
import com.blkfinch.pulse.domain.ObservationTime
import com.blkfinch.pulse.data.export.SnapshotV1
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit
import java.util.UUID
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class PulseRepository internal constructor(
    private val database: PulseDatabase,
    private val clock: Clock = Clock.systemUTC(),
    private val currentZone: () -> ZoneId = ZoneId::systemDefault,
) {
    private val dao = database.pulseDao()

    private fun updatedAt() = clock.instant().truncatedTo(ChronoUnit.MILLIS)

    fun observeCheckIns(day: LocalDate) = dao.observeCheckIns(day)

    fun observeEvents(day: LocalDate) = dao.observeEvents(day)

    /** Observable check-ins whose recorded local date falls within [start]..[end], inclusive. */
    fun observeCheckInsInRange(start: LocalDate, end: LocalDate): Flow<List<CheckInEntity>> {
        require(!start.isAfter(end)) { "Range start must not be after range end." }
        return dao.observeCheckInsInRange(start, end)
    }

    /** Observable events whose recorded local date falls within [start]..[end], inclusive. */
    fun observeEventsInRange(start: LocalDate, end: LocalDate): Flow<List<EventEntity>> {
        require(!start.isAfter(end)) { "Range start must not be after range end." }
        return dao.observeEventsInRange(start, end)
    }

    fun observeEventTypes() = dao.observeEventTypes()

    fun observeReminderSettings() = dao.observeSettings().map(SettingsEntity::toReminderSettings)

    /**
     * One transactional read of every record, event type and setting.
     *
     * All rows are read inside a single Room transaction so the exported archive is a consistent
     * point in time: a concurrent write either lands fully before or fully after this snapshot.
     *
     * [onBetweenReads] is a test seam invoked inside the transaction between the check-ins read and
     * the events read. It is null in production and never changes the transaction's isolation; it
     * lets a test prove the individual table reads share one transaction.
     */
    suspend fun snapshot(
        exportedAt: Instant = clock.instant(),
        onBetweenReads: (suspend () -> Unit)? = null,
    ): SnapshotV1 = database.withTransaction {
        val checkIns = dao.allCheckIns()
        onBetweenReads?.invoke()
        val events = dao.allEvents()
        val eventTypes = dao.allEventTypes()
        val settings = dao.settings().toReminderSettings()
        SnapshotV1(
            exportedAtUtc = exportedAt.truncatedTo(ChronoUnit.MILLIS),
            checkIns = checkIns,
            events = events,
            eventTypes = eventTypes,
            settings = settings,
        )
    }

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

    suspend fun createEventType(name: String): EventTypeEntity {
        val key = eventTypeNameKey(name)
        return database.withTransaction {
            ensureAvailableName(key)
            val types = dao.eventTypes()
            val now = updatedAt()
            val eventType = EventTypeEntity(
                id = UUID.randomUUID().toString(),
                displayName = name.trim(),
                sortOrder = (types.maxOfOrNull(EventTypeEntity::sortOrder) ?: -1) + 1,
                archived = false,
                activeNameKey = key,
                createdAt = now,
                updatedAt = now,
            )
            dao.insertEventType(eventType)
            eventType
        }
    }

    suspend fun renameEventType(id: String, name: String): EventTypeEntity {
        val key = eventTypeNameKey(name)
        return database.withTransaction {
            val current = requireNotNull(dao.eventType(id)) { "Event type no longer exists." }
            if (!current.archived) ensureAvailableName(key, excludingId = id)
            val updated = current.copy(
                displayName = name.trim(),
                activeNameKey = if (current.archived) null else key,
                updatedAt = updatedAt(),
            )
            dao.updateEventType(updated)
            updated
        }
    }

    suspend fun setEventTypeArchived(id: String, archived: Boolean): EventTypeEntity = database.withTransaction {
        val current = requireNotNull(dao.eventType(id)) { "Event type no longer exists." }
        if (current.archived == archived) return@withTransaction current
        val key = if (archived) null else eventTypeNameKey(current.displayName)
        if (key != null) ensureAvailableName(key, excludingId = id)
        val updated = current.copy(archived = archived, activeNameKey = key, updatedAt = updatedAt())
        dao.updateEventType(updated)
        updated
    }

    suspend fun moveEventType(id: String, direction: Int) {
        require(direction == -1 || direction == 1) { "Direction must be -1 or 1." }
        database.withTransaction {
            val active = dao.activeEventTypes()
            val index = active.indexOfFirst { it.id == id }
            require(index >= 0) { "Active event type no longer exists." }
            val neighborIndex = index + direction
            if (neighborIndex !in active.indices) return@withTransaction

            val current = active[index]
            val neighbor = active[neighborIndex]
            val now = updatedAt()
            dao.updateEventType(neighbor.copy(sortOrder = current.sortOrder, updatedAt = now))
            dao.updateEventType(current.copy(sortOrder = neighbor.sortOrder, updatedAt = now))
        }
    }

    suspend fun deleteEvent(id: String) {
        dao.deleteEvent(id)
    }

    suspend fun deleteCheckIn(id: String) {
        dao.deleteCheckIn(id)
    }

    suspend fun editCheckIn(
        id: String,
        mood: Int?,
        energy: Int?,
        libido: Int?,
        local: LocalDateTime? = null,
        offset: ZoneOffset? = null,
    ) {
        val ratings = listOfNotNull(mood, energy, libido)
        require(ratings.isNotEmpty() && ratings.all { it in 1..5 }) {
            "Select at least one rating from 1 to 5."
        }
        require(local != null || offset == null) { "An offset requires an edited local time." }
        database.withTransaction {
            val record = requireNotNull(dao.checkIn(id)) { "Check-in no longer exists." }
            val observation = if (local == null) {
                record.observation
            } else {
                RecordedObservation(
                    ObservationTime.resolveEdit(local, ZoneId.of(record.observation.zoneId), offset),
                )
            }
            dao.updateCheckIn(
                record.copy(
                    observation = observation,
                    mood = mood,
                    energy = energy,
                    libido = libido,
                    updatedAt = updatedAt(),
                ),
            )
        }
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

    private suspend fun ensureAvailableName(key: String, excludingId: String? = null) {
        val existing = dao.activeEventType(key)
        if (existing != null && existing.id != excludingId) throw EventTypeNameException.Duplicate()
    }

    private fun eventTypeNameKey(name: String): String = try {
        activeEventTypeKey(name)
    } catch (_: IllegalArgumentException) {
        throw EventTypeNameException.Blank()
    }
}

open class EventTypeNameException private constructor(message: String) : IllegalArgumentException(message) {
    class Blank : EventTypeNameException("Enter an event type name.")
    class Duplicate : EventTypeNameException("An active event type already uses that name.")
}
