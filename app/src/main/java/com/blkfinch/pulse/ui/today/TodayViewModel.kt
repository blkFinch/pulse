package com.blkfinch.pulse.ui.today

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.blkfinch.pulse.data.CheckInEntity
import com.blkfinch.pulse.data.EventEntity
import com.blkfinch.pulse.data.EventTypeEntity
import com.blkfinch.pulse.data.PulseRepository
import com.blkfinch.pulse.domain.DailyAggregation
import com.blkfinch.pulse.domain.MetricDefinition
import com.blkfinch.pulse.time.PulseClock
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update

sealed interface TodayHistoryEntry {
    val id: String
    val instant: Instant
    val localTime: LocalTime
    val offsetMinutes: Int
    val showOffset: Boolean

    data class CheckIn(
        override val id: String,
        override val instant: Instant,
        override val localTime: LocalTime,
        override val offsetMinutes: Int,
        override val showOffset: Boolean,
        val mood: Int?,
        val energy: Int?,
        val libido: Int?,
    ) : TodayHistoryEntry

    data class Event(
        override val id: String,
        override val instant: Instant,
        override val localTime: LocalTime,
        override val offsetMinutes: Int,
        override val showOffset: Boolean,
        val eventTypeName: String,
    ) : TodayHistoryEntry
}

data class TodayUiState(
    val date: LocalDate,
    val currentTime: LocalTime,
    val aggregation: DailyAggregation,
    val checkInsOldestFirst: List<CheckInEntity> = emptyList(),
    val historyOldestFirst: List<TodayHistoryEntry> = emptyList(),
    val isHistoryExpanded: Boolean = false,
    val metricDefinitions: List<MetricDefinition>? = null,
) {
    val latestCheckInTime: LocalTime?
        get() = checkInsOldestFirst.lastOrNull()?.observation?.localTime

    val hasHistory: Boolean
        get() = historyOldestFirst.isNotEmpty()
}

@OptIn(ExperimentalCoroutinesApi::class)
class TodayViewModel(
    private val repository: PulseRepository,
    private val pulseClock: PulseClock,
) : ViewModel() {
    private val historyExpanded = MutableStateFlow(false)

    val uiState: StateFlow<TodayUiState> = pulseClock.moment
        .map { it.date }
        .distinctUntilChanged()
        .flatMapLatest { date ->
            val metadata = combine(
                repository.observeEventTypes(),
                repository.observeMetricDefinitions(),
            ) { eventTypes, definitions -> eventTypes to definitions }
            combine(
                repository.observeCheckIns(date),
                repository.observeEvents(date),
                metadata,
                historyExpanded,
                pulseClock.moment.filter { it.date == date },
            ) { checkIns, events, metadata, expanded, moment ->
                buildTodayUiState(
                    date = date,
                    currentTime = moment.time,
                    checkIns = checkIns,
                    events = events,
                    eventTypes = metadata.first,
                    expanded = expanded,
                    metricDefinitions = metadata.second,
                )
            }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(stopTimeoutMillis = 5_000),
            initialValue = initialTodayUiState(),
        )

    fun toggleHistory() {
        historyExpanded.update { !it }
    }

    private fun initialTodayUiState(): TodayUiState {
        val moment = pulseClock.moment.value
        return TodayUiState(
            date = moment.date,
            currentTime = moment.time,
            aggregation = DailyAggregation.fromCheckIns(moment.date, emptyList()),
        )
    }

    companion object {
        private val TIME_LABEL_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

        internal fun buildTodayUiState(
            date: LocalDate,
            currentTime: LocalTime,
            checkIns: List<CheckInEntity>,
            events: List<EventEntity>,
            eventTypes: List<EventTypeEntity>,
            expanded: Boolean,
            metricDefinitions: List<MetricDefinition>? = null,
        ): TodayUiState {
            val orderedCheckIns = checkIns.sortedWith(
                compareBy<CheckInEntity>({ it.observation.instant }, { it.id }),
            )
            val orderedEvents = events.sortedWith(
                compareBy<EventEntity>({ it.observation.instant }, { it.id }),
            )
            val eventTypeNames = eventTypes.associateBy({ it.id }, { it.displayName })

            val offsetsByMinute = mutableMapOf<String, MutableSet<Int>>()
            orderedCheckIns.forEach { entry ->
                val label = entry.observation.localTime.format(TIME_LABEL_FORMAT)
                offsetsByMinute.getOrPut(label) { mutableSetOf() }.add(entry.observation.offsetMinutes)
            }
            orderedEvents.forEach { entry ->
                val label = entry.observation.localTime.format(TIME_LABEL_FORMAT)
                offsetsByMinute.getOrPut(label) { mutableSetOf() }.add(entry.observation.offsetMinutes)
            }

            fun needsOffset(time: LocalTime): Boolean =
                (offsetsByMinute[time.format(TIME_LABEL_FORMAT)]?.size ?: 0) > 1

            val history = buildList<TodayHistoryEntry> {
                orderedCheckIns.forEach { checkIn ->
                    add(
                        TodayHistoryEntry.CheckIn(
                            id = checkIn.id,
                            instant = checkIn.observation.instant,
                            localTime = checkIn.observation.localTime,
                            offsetMinutes = checkIn.observation.offsetMinutes,
                            showOffset = needsOffset(checkIn.observation.localTime),
                            mood = checkIn.mood,
                            energy = checkIn.energy,
                            libido = checkIn.libido,
                        ),
                    )
                }
                orderedEvents.forEach { event ->
                    add(
                        TodayHistoryEntry.Event(
                            id = event.id,
                            instant = event.observation.instant,
                            localTime = event.observation.localTime,
                            offsetMinutes = event.observation.offsetMinutes,
                            showOffset = needsOffset(event.observation.localTime),
                            eventTypeName = eventTypeNames[event.eventTypeId] ?: "Event",
                        ),
                    )
                }
            }.sortedWith(compareBy<TodayHistoryEntry>({ it.instant }, { it.id }))

            return TodayUiState(
                date = date,
                currentTime = currentTime,
                aggregation = DailyAggregation.fromCheckIns(date, orderedCheckIns),
                checkInsOldestFirst = orderedCheckIns,
                historyOldestFirst = history,
                isHistoryExpanded = expanded,
                metricDefinitions = metricDefinitions,
            )
        }

        fun factory(
            repository: PulseRepository,
            pulseClock: PulseClock,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                require(modelClass.isAssignableFrom(TodayViewModel::class.java)) {
                    "Unsupported ViewModel class: ${modelClass.name}"
                }
                return TodayViewModel(repository, pulseClock) as T
            }
        }
    }
}
