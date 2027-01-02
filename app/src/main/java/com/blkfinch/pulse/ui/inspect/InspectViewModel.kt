package com.blkfinch.pulse.ui.inspect

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.blkfinch.pulse.data.CheckInEntity
import com.blkfinch.pulse.data.EventEntity
import com.blkfinch.pulse.data.EventTypeEntity
import com.blkfinch.pulse.data.PulseRepository
import com.blkfinch.pulse.domain.DailyAggregation
import com.blkfinch.pulse.domain.DefaultMetricCatalog
import com.blkfinch.pulse.domain.Metric
import com.blkfinch.pulse.domain.MetricDefinition
import com.blkfinch.pulse.domain.definitionFor
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn

interface InspectDataSource {
    fun observeCheckIns(day: LocalDate): Flow<List<CheckInEntity>>
    fun observeEvents(day: LocalDate): Flow<List<EventEntity>>
    fun observeMetricDefinitions(): Flow<List<MetricDefinition>>
    fun observeEventTypes(): Flow<List<EventTypeEntity>>
    suspend fun editCheckIn(id: String, mood: Int?, energy: Int?, libido: Int?, local: LocalDateTime?, offset: ZoneOffset?)
    suspend fun editEventTime(id: String, local: LocalDateTime, offset: ZoneOffset?)
    suspend fun deleteCheckIn(id: String)
    suspend fun deleteEvent(id: String)

    companion object {
        fun from(repository: PulseRepository): InspectDataSource = object : InspectDataSource {
            override fun observeCheckIns(day: LocalDate) = repository.observeCheckIns(day)
            override fun observeEvents(day: LocalDate) = repository.observeEvents(day)
            override fun observeMetricDefinitions() = repository.observeMetricDefinitions()
            override fun observeEventTypes() = repository.observeEventTypes()
            override suspend fun editCheckIn(id: String, mood: Int?, energy: Int?, libido: Int?, local: LocalDateTime?, offset: ZoneOffset?) =
                repository.editCheckIn(id, mood, energy, libido, local, offset)
            override suspend fun editEventTime(id: String, local: LocalDateTime, offset: ZoneOffset?) =
                repository.editEventTime(id, local, offset)
            override suspend fun deleteCheckIn(id: String) = repository.deleteCheckIn(id)
            override suspend fun deleteEvent(id: String) = repository.deleteEvent(id)
        }
    }
}

data class RatingSample(
    val checkInId: String,
    val metric: Metric,
    val score: Int,
    val instant: Instant,
    val localTime: LocalTime,
    val descriptor: String,
)

sealed interface InspectEntry {
    val id: String
    val instant: Instant
    val localTime: LocalTime
    val offsetMinutes: Int

    data class CheckIn(val record: CheckInEntity) : InspectEntry {
        override val id get() = record.id
        override val instant get() = record.observation.instant
        override val localTime get() = record.observation.localTime
        override val offsetMinutes get() = record.observation.offsetMinutes
    }

    data class Event(val record: EventEntity) : InspectEntry {
        override val id get() = record.id
        override val instant get() = record.observation.instant
        override val localTime get() = record.observation.localTime
        override val offsetMinutes get() = record.observation.offsetMinutes
    }
}

data class InspectUiState(
    val date: LocalDate,
    val selectedEventTypeId: String? = null,
    val aggregation: DailyAggregation = DailyAggregation.fromCheckIns(date, emptyList()),
    val checkIns: List<CheckInEntity> = emptyList(),
    val metricDefinitions: List<MetricDefinition> = DefaultMetricCatalog.definitions,
    val eventTypes: List<EventTypeEntity> = emptyList(),
    val ratingSamples: List<RatingSample> = emptyList(),
    val entriesOldestFirst: List<InspectEntry> = emptyList(),
) {
    val eventsOldestFirst: List<EventEntity>
        get() = entriesOldestFirst.mapNotNull { (it as? InspectEntry.Event)?.record }
    val selectedEventType: EventTypeEntity?
        get() = eventTypes.firstOrNull { it.id == selectedEventTypeId }
    val selectedEventTypeName: String?
        get() = selectedEventType?.displayName
    val selectedEvents: List<EventEntity>
        get() = eventsOldestFirst.filter { it.eventTypeId == selectedEventTypeId }
    val selectedEventCount: Int get() = selectedEvents.size
    val selectedEventTimes: List<String>
        get() = selectedEvents.map { it.observation.localTime.format(TIME_FORMAT) }

    companion object {
        private val TIME_FORMAT = DateTimeFormatter.ofPattern("HH:mm:ss.SSS")
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class InspectViewModel(
    private val dataSource: InspectDataSource,
    initialDate: LocalDate,
    private val selectedEventTypeId: String?,
) : ViewModel() {
    private val selectedDate = MutableStateFlow(initialDate)

    val uiState: StateFlow<InspectUiState> = selectedDate.flatMapLatest { date ->
        combine(
            dataSource.observeCheckIns(date),
            dataSource.observeEvents(date),
            dataSource.observeMetricDefinitions(),
            dataSource.observeEventTypes(),
        ) { checkIns, events, definitions, eventTypes ->
            buildInspectUiState(date, selectedEventTypeId, checkIns, events, definitions, eventTypes)
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(stopTimeoutMillis = 5_000),
        initialValue = InspectUiState(initialDate, selectedEventTypeId),
    )

    fun resetDate(date: LocalDate) { selectedDate.value = date }
    fun previousDay() { selectedDate.value = selectedDate.value.minusDays(1) }
    fun nextDay() { selectedDate.value = selectedDate.value.plusDays(1) }

    suspend fun editCheckIn(id: String, mood: Int?, energy: Int?, libido: Int?, local: LocalDateTime?, offset: ZoneOffset?) =
        dataSource.editCheckIn(id, mood, energy, libido, local, offset)
    suspend fun editEventTime(id: String, local: LocalDateTime, offset: ZoneOffset?) =
        dataSource.editEventTime(id, local, offset)
    suspend fun deleteCheckIn(id: String) = dataSource.deleteCheckIn(id)
    suspend fun deleteEvent(id: String) = dataSource.deleteEvent(id)

    companion object {
        internal fun buildInspectUiState(
            date: LocalDate,
            selectedEventTypeId: String?,
            checkIns: List<CheckInEntity>,
            events: List<EventEntity>,
            definitions: List<MetricDefinition>,
            eventTypes: List<EventTypeEntity>,
        ): InspectUiState {
            val resolvedDefinitions = definitions.ifEmpty { DefaultMetricCatalog.definitions }
            val orderedCheckIns = checkIns.sortedWith(compareBy({ it.observation.instant }, { it.id }))
            val orderedEvents = events.sortedWith(compareBy({ it.observation.instant }, { it.id }))
            val samples = orderedCheckIns.flatMap { checkIn ->
                Metric.entries.mapNotNull { metric ->
                    val score = checkIn.ratingFor(metric) ?: return@mapNotNull null
                    val definition = resolvedDefinitions.definitionFor(metric)
                        ?: DefaultMetricCatalog.forMetric(metric)
                    RatingSample(checkIn.id, metric, score, checkIn.observation.instant,
                        checkIn.observation.localTime, definition.descriptorFor(score))
                }
            }
            val entries = buildList {
                orderedCheckIns.forEach { add(InspectEntry.CheckIn(it)) }
                orderedEvents.forEach { add(InspectEntry.Event(it)) }
            }.sortedWith(compareBy({ it.instant }, { it.id }))
            return InspectUiState(
                date = date,
                selectedEventTypeId = selectedEventTypeId,
                aggregation = DailyAggregation.fromCheckIns(date, orderedCheckIns),
                checkIns = orderedCheckIns,
                metricDefinitions = resolvedDefinitions,
                eventTypes = eventTypes,
                ratingSamples = samples,
                entriesOldestFirst = entries,
            )
        }

        private fun CheckInEntity.ratingFor(metric: Metric): Int? = when (metric) {
            Metric.MOOD -> mood
            Metric.ENERGY -> energy
            Metric.LIBIDO -> libido
        }

        fun factory(repository: PulseRepository, date: LocalDate, selectedEventTypeId: String?): ViewModelProvider.Factory =
            factory(InspectDataSource.from(repository), date, selectedEventTypeId)

        fun factory(dataSource: InspectDataSource, date: LocalDate, selectedEventTypeId: String?): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    require(modelClass.isAssignableFrom(InspectViewModel::class.java))
                    return InspectViewModel(dataSource, date, selectedEventTypeId) as T
                }
            }
    }
}
