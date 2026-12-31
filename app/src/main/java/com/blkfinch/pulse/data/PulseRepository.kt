package com.blkfinch.pulse.data

import androidx.room.withTransaction
import com.blkfinch.pulse.domain.DefaultMetricCatalog
import com.blkfinch.pulse.domain.Metric
import com.blkfinch.pulse.domain.MetricDefinition
import com.blkfinch.pulse.domain.MetricDefinitionValidator
import com.blkfinch.pulse.domain.ObservationTime
import com.blkfinch.pulse.data.export.SnapshotV2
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

    /** Ordered flow of the complete current definitions for mood, energy and libido. */
    fun observeMetricDefinitions(): Flow<List<MetricDefinition>> =
        dao.observeMetricDefinitions().map(::orderedDefinitions)

    /**
     * Updates one slot inside a single transaction.
     *
     * Validation, uniqueness, stale-editor detection and the observation check all run against
     * the committed state. A change to a slot with any recorded rating returns
     * [MetricDefinitionUpdateResult.ConfirmationRequired] without writing until the caller
     * supplies the exact [MetricDefinitionConfirmation] that was reviewed.
     */
    suspend fun updateMetricDefinition(
        metric: Metric,
        expectedCurrent: MetricDefinition,
        name: String,
        descriptors: List<String>,
        confirmation: MetricDefinitionConfirmation? = null,
    ): MetricDefinitionUpdateResult = database.withTransaction {
        val proposed = MetricDefinitionValidator.validate(metric, name, descriptors)
        val current = currentDefinition(metric)
        if (proposed == current) {
            return@withTransaction MetricDefinitionUpdateResult.Unchanged(current)
        }
        if (expectedCurrent != current) {
            throw MetricDefinitionUpdateException.Stale(current)
        }
        val conflict = orderedDefinitions(dao.metricDefinitions())
            .firstOrNull { it.metric != metric && it.nameKey == proposed.nameKey }
        if (conflict != null) {
            throw MetricDefinitionUpdateException.DuplicateName(conflict.metric)
        }
        val reviewed = MetricDefinitionConfirmation(metric, current, proposed)
        if (confirmation != null && confirmation != reviewed) {
            throw MetricDefinitionUpdateException.StaleConfirmation()
        }
        if (hasObservation(metric) && confirmation == null) {
            return@withTransaction MetricDefinitionUpdateResult.ConfirmationRequired(reviewed)
        }
        val updated = dao.updateMetricDefinition(
            metricId = metric.wireKey,
            displayName = proposed.name,
            nameKey = proposed.nameKey,
            score1 = proposed.descriptors[0],
            score2 = proposed.descriptors[1],
            score3 = proposed.descriptors[2],
            score4 = proposed.descriptors[3],
            score5 = proposed.descriptors[4],
        )
        check(updated == 1) { "Metric definition '${metric.wireKey}' is missing." }
        MetricDefinitionUpdateResult.Updated(proposed)
    }

    /** Resets one slot to its immutable factory catalog entry through the same update path. */
    suspend fun resetMetricDefinition(
        metric: Metric,
        expectedCurrent: MetricDefinition,
        confirmation: MetricDefinitionConfirmation? = null,
    ): MetricDefinitionUpdateResult {
        val default = DefaultMetricCatalog.forMetric(metric)
        return updateMetricDefinition(
            metric = metric,
            expectedCurrent = expectedCurrent,
            name = default.name,
            descriptors = default.descriptors,
            confirmation = confirmation,
        )
    }

    private suspend fun currentDefinition(metric: Metric): MetricDefinition {
        val row = requireNotNull(dao.metricDefinition(metric.wireKey)) {
            "Metric definition '${metric.wireKey}' is missing."
        }
        return row.toDefinition(metric)
    }

    private fun orderedDefinitions(rows: List<MetricDefinitionEntity>): List<MetricDefinition> {
        val byMetric = rows.associate { row ->
            val metric = Metric.fromWireKey(row.metricId)
                ?: error("Unknown metric slot '${row.metricId}'.")
            metric to row.toDefinition(metric)
        }
        return Metric.entries.map { metric ->
            requireNotNull(byMetric[metric]) { "Metric definition '${metric.wireKey}' is missing." }
        }
    }

    private suspend fun hasObservation(metric: Metric): Boolean = when (metric) {
        Metric.MOOD -> dao.hasMoodObservation()
        Metric.ENERGY -> dao.hasEnergyObservation()
        Metric.LIBIDO -> dao.hasLibidoObservation()
    }

    /**
     * One transactional read of every record, event type, metric definition and setting.
     *
     * All rows are read inside a single Room transaction so the exported archive is a consistent
     * point in time: a concurrent write either lands fully before or fully after this snapshot.
     * Definitions are ordered by fixed slot (mood, energy, libido) and always include all three
     * slots, even on an empty install.
     *
     * [onBetweenReads] is a test seam invoked inside the transaction after the check-ins read and
     * before the events and definitions reads. It is null in production and never changes the
     * transaction's isolation; it lets a test prove the individual table reads share one transaction.
     */
    suspend fun snapshot(
        exportedAt: Instant = clock.instant(),
        onBetweenReads: (suspend () -> Unit)? = null,
    ): SnapshotV2 = database.withTransaction {
        val checkIns = dao.allCheckIns()
        onBetweenReads?.invoke()
        val events = dao.allEvents()
        val eventTypes = dao.allEventTypes()
        val metricDefinitions = orderedDefinitions(dao.metricDefinitions())
        val settings = dao.settings().toReminderSettings()
        SnapshotV2(
            exportedAtUtc = exportedAt.truncatedTo(ChronoUnit.MILLIS),
            checkIns = checkIns,
            events = events,
            eventTypes = eventTypes,
            metricDefinitions = metricDefinitions,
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

data class MetricDefinitionConfirmation(
    val metric: Metric,
    val current: MetricDefinition,
    val proposed: MetricDefinition,
)

sealed interface MetricDefinitionUpdateResult {
    data class Updated(val definition: MetricDefinition) : MetricDefinitionUpdateResult
    data class Unchanged(val definition: MetricDefinition) : MetricDefinitionUpdateResult
    data class ConfirmationRequired(
        val confirmation: MetricDefinitionConfirmation,
    ) : MetricDefinitionUpdateResult {
        val metric: Metric get() = confirmation.metric
        val current: MetricDefinition get() = confirmation.current
        val proposed: MetricDefinition get() = confirmation.proposed
    }
}

open class MetricDefinitionUpdateException private constructor(message: String) : IllegalArgumentException(message) {
    class DuplicateName(val conflictingMetric: Metric) :
        MetricDefinitionUpdateException("Another metric slot already uses that name.")

    class Stale(val current: MetricDefinition) :
        MetricDefinitionUpdateException("The metric definition changed. Reload before saving.")

    class StaleConfirmation :
        MetricDefinitionUpdateException("The confirmation does not match the reviewed definition.")
}
