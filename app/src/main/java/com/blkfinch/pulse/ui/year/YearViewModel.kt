package com.blkfinch.pulse.ui.year

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.blkfinch.pulse.data.CheckInEntity
import com.blkfinch.pulse.data.EventEntity
import com.blkfinch.pulse.data.EventTypeEntity
import com.blkfinch.pulse.data.PulseRepository
import com.blkfinch.pulse.domain.DefaultMetricCatalog
import com.blkfinch.pulse.domain.EventYearSummary
import com.blkfinch.pulse.domain.Metric
import com.blkfinch.pulse.domain.MetricDefinition
import com.blkfinch.pulse.domain.MetricYearSummary
import com.blkfinch.pulse.domain.YearSummary
import com.blkfinch.pulse.domain.definitionFor
import com.blkfinch.pulse.time.PulseClock
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

enum class YearMode { METRICS, EVENTS }

enum class YearLayout { MONTHS, COMPACT }

enum class YearDayStatus { INVALID, FUTURE, MISSING, RECORDED }

/**
 * Raw data sources for the Year view. Kept as an interface so JVM tests can drive the
 * ViewModel without Room.
 */
interface YearDataSource {
    fun observeCheckInsInRange(start: LocalDate, end: LocalDate): Flow<List<CheckInEntity>>

    fun observeEventsInRange(start: LocalDate, end: LocalDate): Flow<List<EventEntity>>

    fun observeMetricDefinitions(): Flow<List<MetricDefinition>>

    fun observeEventTypes(): Flow<List<EventTypeEntity>>

    companion object {
        fun from(repository: PulseRepository): YearDataSource = object : YearDataSource {
            override fun observeCheckInsInRange(start: LocalDate, end: LocalDate) =
                repository.observeCheckInsInRange(start, end)

            override fun observeEventsInRange(start: LocalDate, end: LocalDate) =
                repository.observeEventsInRange(start, end)

            override fun observeMetricDefinitions() = repository.observeMetricDefinitions()

            override fun observeEventTypes() = repository.observeEventTypes()
        }
    }
}

data class YearUiState(
    val year: Int,
    val today: LocalDate,
    val mode: YearMode = YearMode.METRICS,
    val layout: YearLayout = YearLayout.COMPACT,
    val selectedMetric: Metric = Metric.MOOD,
    val selectedEventTypeId: String? = null,
    val metricDefinitions: List<MetricDefinition> = DefaultMetricCatalog.definitions,
    val eventTypes: List<EventTypeEntity> = emptyList(),
    val summary: YearSummary = YearSummary.from(year, emptyList(), emptyList()),
    val selectedDate: LocalDate = if (today.year == year) today else LocalDate.of(year, 1, 1),
) {
    val selectedMetricDefinition: MetricDefinition
        get() = metricDefinitions.definitionFor(selectedMetric)
            ?: DefaultMetricCatalog.forMetric(selectedMetric)

    val selectedEventType: EventTypeEntity?
        get() = eventTypes.firstOrNull { it.id == selectedEventTypeId }

    val selectedEventTypeName: String
        get() = selectedEventType?.displayName ?: eventTypes.firstOrNull()?.displayName ?: "Events"

    val selectedMetricSummary: MetricYearSummary
        get() = summary.metric(selectedMetric)

    val selectedEventSummary: EventYearSummary
        get() = summary.events(selectedEventTypeId ?: "")

    val annualMeanText: String
        get() = selectedMetricSummary.annualMean
            ?.let { String.format(Locale.ROOT, "%.1f", it) }
            ?: "—"

    val dayCount: Int
        get() = LocalDate.of(year, 12, 31).dayOfYear

    val selectionName: String
        get() = when (mode) {
            YearMode.METRICS -> selectedMetricDefinition.name
            YearMode.EVENTS -> selectedEventTypeName
        }

    fun pixelCategoryFor(date: LocalDate): Int? = when (mode) {
        YearMode.METRICS -> selectedMetricSummary.pixelCategory(date)
        YearMode.EVENTS -> selectedEventSummary.pixelCategory(date)
    }

    /** Classifies a calendar date in the selected year; invalid dates cannot be LocalDate values. */
    fun statusFor(date: LocalDate): YearDayStatus {
        if (date.year != year) return YearDayStatus.INVALID
        // Recorded observations stay recorded even if today's local date moves backward
        // (for example after travel or a time-zone change).
        if (pixelCategoryFor(date) != null) return YearDayStatus.RECORDED
        return if (date.isAfter(today)) YearDayStatus.FUTURE else YearDayStatus.MISSING
    }

    /** Classifies a month/day coordinate, reporting impossible dates such as February 30 as invalid. */
    fun statusFor(month: Int, day: Int): YearDayStatus {
        val length = YearMonth.of(year, month).lengthOfMonth()
        if (day !in 1..length) return YearDayStatus.INVALID
        return statusFor(LocalDate.of(year, month, day))
    }

    /** Accessible cell text resolved by the selected metric slot or event type ID. */
    fun dayDescription(date: LocalDate): String {
        val dateLabel = date.format(DAY_LABEL_FORMAT)
        val name = selectionName
        return when (statusFor(date)) {
            YearDayStatus.INVALID -> "$dateLabel. $name. Invalid."
            YearDayStatus.FUTURE -> "$dateLabel. $name. Future."
            YearDayStatus.MISSING -> "$dateLabel. $name. No data."
            YearDayStatus.RECORDED -> when (mode) {
                YearMode.METRICS -> {
                    val daily = selectedMetricSummary.dailySummary(date)
                    val mean = daily.mean?.let { String.format(Locale.ROOT, "%.1f", it) } ?: "—"
                    val sampleWord = if (daily.count == 1) "sample" else "samples"
                    "$dateLabel. $name. Average $mean from ${daily.count} $sampleWord."
                }

                YearMode.EVENTS -> {
                    val count = selectedEventSummary.occurrenceCount(date)
                    val occurrenceWord = if (count == 1) "occurrence" else "occurrences"
                    "$dateLabel. $name. $count $occurrenceWord."
                }
            }
        }
    }

    companion object {
        private val DAY_LABEL_FORMAT: DateTimeFormatter =
            DateTimeFormatter.ofPattern("MMMM d, yyyy", Locale.US)
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class YearViewModel(
    private val dataSource: YearDataSource,
    todayFlow: Flow<LocalDate>,
    initialToday: LocalDate,
) : ViewModel() {
    private val selectedYear = MutableStateFlow(initialToday.year)
    private val mode = MutableStateFlow(YearMode.METRICS)
    private val layout = MutableStateFlow(YearLayout.COMPACT)
    private val selectedMetric = MutableStateFlow(Metric.MOOD)
    private val selectedEventTypeId = MutableStateFlow<String?>(null)
    private val focusedDate = MutableStateFlow<LocalDate?>(null)

    private val summaryFlow: Flow<YearSummary> = selectedYear.flatMapLatest { year ->
        val start = LocalDate.of(year, 1, 1)
        val end = LocalDate.of(year, 12, 31)
        combine(
            dataSource.observeCheckInsInRange(start, end),
            dataSource.observeEventsInRange(start, end),
        ) { checkIns, events -> YearSummary.from(year, checkIns, events) }
    }

    private val selectionFlow = combine(
        mode,
        layout,
        selectedMetric,
        selectedEventTypeId,
        focusedDate,
    ) { mode, layout, metric, eventTypeId, focusedDate ->
        YearSelection(mode, layout, metric, eventTypeId, focusedDate)
    }

    val uiState: StateFlow<YearUiState> = combine(
        summaryFlow,
        todayFlow,
        dataSource.observeMetricDefinitions(),
        dataSource.observeEventTypes(),
        selectionFlow,
    ) { summary, today, definitions, eventTypes, selection ->
        val resolvedDefinitions = definitions.ifEmpty { DefaultMetricCatalog.definitions }
        val effectiveEventTypeId = selection.eventTypeId
            ?.takeIf { id -> eventTypes.any { it.id == id } }
            ?: eventTypes.firstOrNull()?.id
        val defaultDate = if (today.year == summary.year) today else LocalDate.of(summary.year, 1, 1)
        YearUiState(
            year = summary.year,
            today = today,
            mode = selection.mode,
            layout = selection.layout,
            selectedMetric = selection.metric,
            selectedEventTypeId = effectiveEventTypeId,
            metricDefinitions = resolvedDefinitions,
            eventTypes = eventTypes,
            summary = summary,
            selectedDate = selection.focusedDate
                ?.takeIf { it.year == summary.year }
                ?: defaultDate,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(stopTimeoutMillis = 5_000),
        initialValue = initialYearUiState(initialToday),
    )

    fun previousYear() {
        changeYear(selectedYear.value - 1)
    }

    fun nextYear() {
        changeYear(selectedYear.value + 1)
    }

    fun selectYear(year: Int) {
        changeYear(year)
    }

    private fun changeYear(year: Int) {
        if (year == selectedYear.value) return
        selectedYear.value = year
        focusedDate.value = null
    }

    fun selectMode(mode: YearMode) {
        this.mode.value = mode
    }

    fun selectMetric(metric: Metric) {
        selectedMetric.value = metric
    }

    fun selectEventType(eventTypeId: String) {
        selectedEventTypeId.value = eventTypeId
    }

    fun selectLayout(layout: YearLayout) {
        this.layout.value = layout
    }

    fun selectDate(date: LocalDate) {
        if (date.year == selectedYear.value) {
            focusedDate.value = date
        }
    }

    fun previousDay() {
        val previous = uiState.value.selectedDate.minusDays(1)
        if (previous.year == selectedYear.value) {
            focusedDate.value = previous
        }
    }

    fun nextDay() {
        val next = uiState.value.selectedDate.plusDays(1)
        if (next.year == selectedYear.value) {
            focusedDate.value = next
        }
    }

    private data class YearSelection(
        val mode: YearMode,
        val layout: YearLayout,
        val metric: Metric,
        val eventTypeId: String?,
        val focusedDate: LocalDate?,
    )

    companion object {
        private fun initialYearUiState(today: LocalDate): YearUiState = YearUiState(
            year = today.year,
            today = today,
            summary = YearSummary.from(today.year, emptyList(), emptyList()),
            selectedDate = today,
        )

        fun factory(
            dataSource: YearDataSource,
            todayFlow: Flow<LocalDate>,
            initialToday: LocalDate,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                require(modelClass.isAssignableFrom(YearViewModel::class.java)) {
                    "Unsupported ViewModel class: ${modelClass.name}"
                }
                return YearViewModel(dataSource, todayFlow, initialToday) as T
            }
        }

        fun factory(repository: PulseRepository, pulseClock: PulseClock): ViewModelProvider.Factory =
            factory(
                dataSource = YearDataSource.from(repository),
                todayFlow = pulseClock.moment.map { it.date }.distinctUntilChanged(),
                initialToday = pulseClock.moment.value.date,
            )
    }
}
