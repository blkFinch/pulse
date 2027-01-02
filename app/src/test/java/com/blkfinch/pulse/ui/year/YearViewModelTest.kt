package com.blkfinch.pulse.ui.year

import com.blkfinch.pulse.data.CheckInEntity
import com.blkfinch.pulse.data.EventEntity
import com.blkfinch.pulse.data.EventTypeEntity
import com.blkfinch.pulse.data.RecordedObservation
import com.blkfinch.pulse.domain.DefaultMetricCatalog
import com.blkfinch.pulse.domain.Metric
import com.blkfinch.pulse.domain.MetricDefinition
import com.blkfinch.pulse.domain.ObservationTime
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class YearViewModelTest {
    private val testDispatcher = StandardTestDispatcher()
    private val chicago = ZoneId.of("America/Chicago")
    private val today = LocalDate.of(2028, 3, 10)
    private val firstTypeId = "00000000-0000-4000-8000-000000000001"
    private val secondTypeId = "00000000-0000-4000-8000-000000000002"
    private val fixedInstant = Instant.parse("2028-01-01T00:00:00Z")

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun selectionChangesMetricModeEventTypeAndYear() = runTest(testDispatcher) {
        val source = FakeYearDataSource().apply {
            eventTypes.value = listOf(
                eventType(firstTypeId, "LBRP", sortOrder = 0),
                eventType(secondTypeId, "Caffeine", sortOrder = 1, archived = true),
            )
        }
        val vm = observeYear(source)

        assertEquals(Metric.MOOD, vm.uiState.value.selectedMetric)
        assertEquals(YearMode.METRICS, vm.uiState.value.mode)
        assertEquals(2028, vm.uiState.value.year)

        vm.selectMetric(Metric.ENERGY)
        advanceUntilIdle()
        assertEquals(Metric.ENERGY, vm.uiState.value.selectedMetric)

        vm.selectMode(YearMode.EVENTS)
        advanceUntilIdle()
        assertEquals(YearMode.EVENTS, vm.uiState.value.mode)
        assertEquals(firstTypeId, vm.uiState.value.selectedEventTypeId)
        assertEquals(listOf(firstTypeId, secondTypeId), vm.uiState.value.eventTypes.map { it.id })

        // Archived event types stay selectable by ID.
        vm.selectEventType(secondTypeId)
        advanceUntilIdle()
        assertEquals(secondTypeId, vm.uiState.value.selectedEventTypeId)
        assertEquals("Caffeine", vm.uiState.value.selectionName)
        assertTrue(vm.uiState.value.selectedEventType!!.archived)

        vm.selectYear(2027)
        advanceUntilIdle()
        assertEquals(2027, vm.uiState.value.year)
        assertEquals(2027, vm.uiState.value.summary.year)
        assertEquals(LocalDate.of(2027, 1, 1), vm.uiState.value.selectedDate)
        assertEquals(Metric.ENERGY, vm.uiState.value.selectedMetric)
        assertEquals(YearMode.EVENTS, vm.uiState.value.mode)
        assertEquals(secondTypeId, vm.uiState.value.selectedEventTypeId)
    }

    @Test
    fun metricTotalsShowIncludedDaysAndAnnualMeanToOneDecimal() = runTest(testDispatcher) {
        val source = FakeYearDataSource().apply {
            checkIns.value = listOf(
                checkIn("2028-03-10T14:00:00Z", mood = 1, energy = null, libido = null),
                checkIn("2028-03-10T23:00:00Z", mood = 5, energy = null, libido = null),
                checkIn("2028-03-11T15:00:00Z", mood = 5, energy = null, libido = null),
                checkIn("2028-03-12T15:00:00Z", mood = 3, energy = null, libido = null),
            )
        }
        val vm = observeYear(source)
        val state = vm.uiState.value
        val march10 = LocalDate.of(2028, 3, 10)

        assertEquals(3, state.selectedMetricSummary.includedDays)
        assertEquals(11.0 / 3.0, state.selectedMetricSummary.annualMean!!, 1e-9)
        assertEquals("3.7", state.annualMeanText)
        assertEquals(2, state.selectedMetricSummary.dailySummary(march10).count)
        assertEquals(3.0, state.selectedMetricSummary.dailySummary(march10).mean!!, 1e-9)
        assertEquals(3, state.pixelCategoryFor(march10))
        assertEquals(
            "March 10, 2028. Mood. Average 3.0 from 2 samples.",
            state.dayDescription(march10),
        )
    }

    @Test
    fun eventTotalsShowDistinctDaysAndExactOccurrences() = runTest(testDispatcher) {
        val source = FakeYearDataSource().apply {
            events.value = listOf(
                event("2028-03-10T15:00:00Z", firstTypeId),
                event("2028-03-10T18:00:00Z", firstTypeId),
                event("2028-03-11T15:00:00Z", firstTypeId),
                event("2028-02-29T18:00:00Z", firstTypeId),
                event("2028-03-12T12:00:00Z", firstTypeId),
                event("2028-03-12T13:00:00Z", firstTypeId),
                event("2028-03-12T14:00:00Z", firstTypeId),
                event("2028-03-12T15:00:00Z", firstTypeId),
                event("2028-03-12T16:00:00Z", firstTypeId),
                event("2028-03-12T17:00:00Z", firstTypeId),
                // A different event type must not affect these totals.
                event("2028-03-10T19:00:00Z", secondTypeId),
            )
            eventTypes.value = listOf(
                eventType(firstTypeId, "LBRP", sortOrder = 0),
                eventType(secondTypeId, "Caffeine", sortOrder = 1),
            )
        }
        val vm = observeYear(source, todayDate = LocalDate.of(2028, 12, 31))
        vm.selectMode(YearMode.EVENTS)
        advanceUntilIdle()
        val state = vm.uiState.value
        val march10 = LocalDate.of(2028, 3, 10)
        val march12 = LocalDate.of(2028, 3, 12)
        val events = state.selectedEventSummary

        assertEquals(4, events.recordedDays)
        assertEquals(10, events.totalOccurrences)
        assertEquals(2, events.occurrenceCount(march10))
        assertEquals(6, events.occurrenceCount(march12))
        assertEquals(2, events.pixelCategory(march10))
        assertEquals(5, events.pixelCategory(march12))
        assertEquals("March 10, 2028. LBRP. 2 occurrences.", state.dayDescription(march10))
        assertEquals("March 12, 2028. LBRP. 6 occurrences.", state.dayDescription(march12))
        assertEquals("March 11, 2028. LBRP. 1 occurrence.", state.dayDescription(LocalDate.of(2028, 3, 11)))
    }

    @Test
    fun leapDayFixtureHandlesLeapAndNonLeapYears() = runTest(testDispatcher) {
        val source = FakeYearDataSource()
        val vm = observeYear(source)
        val leapDay = LocalDate.of(2028, 2, 29)

        assertEquals(366, vm.uiState.value.dayCount)
        assertEquals(YearDayStatus.MISSING, vm.uiState.value.statusFor(leapDay))
        assertEquals(YearDayStatus.INVALID, vm.uiState.value.statusFor(2, 30))

        source.checkIns.value = listOf(
            checkIn("2028-02-29T18:00:00Z", mood = 4, energy = null, libido = null),
        )
        advanceUntilIdle()
        assertEquals(YearDayStatus.RECORDED, vm.uiState.value.statusFor(leapDay))
        assertEquals(4, vm.uiState.value.pixelCategoryFor(leapDay))
        assertEquals(
            "February 29, 2028. Mood. Average 4.0 from 1 sample.",
            vm.uiState.value.dayDescription(leapDay),
        )

        vm.selectYear(2027)
        advanceUntilIdle()
        assertEquals(365, vm.uiState.value.dayCount)
        assertEquals(YearDayStatus.INVALID, vm.uiState.value.statusFor(2, 29))
        assertEquals(YearDayStatus.INVALID, vm.uiState.value.statusFor(2, 30))
        assertEquals(YearDayStatus.INVALID, vm.uiState.value.statusFor(4, 31))
    }

    @Test
    fun missingFutureInvalidAndRatingOneAreDistinctStates() = runTest(testDispatcher) {
        val source = FakeYearDataSource().apply {
            checkIns.value = listOf(
                checkIn("2028-03-08T15:00:00Z", mood = 1, energy = null, libido = null),
            )
        }
        val vm = observeYear(source)
        val state = vm.uiState.value
        val ratingOneDay = LocalDate.of(2028, 3, 8)
        val missingDay = LocalDate.of(2028, 3, 9)
        val futureDay = LocalDate.of(2028, 3, 11)

        assertEquals(YearDayStatus.RECORDED, state.statusFor(ratingOneDay))
        assertEquals(1, state.pixelCategoryFor(ratingOneDay))
        assertEquals(
            "March 8, 2028. Mood. Average 1.0 from 1 sample.",
            state.dayDescription(ratingOneDay),
        )

        assertEquals(YearDayStatus.MISSING, state.statusFor(missingDay))
        assertNull(state.pixelCategoryFor(missingDay))
        assertEquals("March 9, 2028. Mood. No data.", state.dayDescription(missingDay))

        assertEquals(YearDayStatus.FUTURE, state.statusFor(futureDay))
        assertNull(state.pixelCategoryFor(futureDay))
        assertEquals("March 11, 2028. Mood. Future.", state.dayDescription(futureDay))

        assertEquals(YearDayStatus.INVALID, state.statusFor(2, 30))
    }

    @Test
    fun movingTodayBackwardKeepsRecordedDaysRecordedInMetricsAndEvents() = runTest(testDispatcher) {
        val source = FakeYearDataSource().apply {
            checkIns.value = listOf(
                checkIn("2028-03-10T15:00:00Z", mood = 1, energy = null, libido = null),
                checkIn("2028-03-11T15:00:00Z", mood = 5, energy = null, libido = null),
            )
            events.value = listOf(
                event("2028-03-10T15:00:00Z", firstTypeId),
                event("2028-03-10T18:00:00Z", firstTypeId),
                event("2028-03-11T15:00:00Z", firstTypeId),
            )
            eventTypes.value = listOf(eventType(firstTypeId, "LBRP", sortOrder = 0))
        }
        val todayFlow = MutableStateFlow(LocalDate.of(2028, 3, 12))
        val vm = observeYear(source, todayDate = todayFlow.value, todayFlow = todayFlow)
        val march10 = LocalDate.of(2028, 3, 10)
        val march11 = LocalDate.of(2028, 3, 11)
        val march12 = LocalDate.of(2028, 3, 12)

        val before = vm.uiState.value
        assertEquals(YearDayStatus.RECORDED, before.statusFor(march10))
        assertEquals(YearDayStatus.RECORDED, before.statusFor(march11))
        assertEquals(YearDayStatus.MISSING, before.statusFor(march12))
        val beforeIncludedDays = before.selectedMetricSummary.includedDays
        val beforeAnnualMean = before.selectedMetricSummary.annualMean
        val beforeCategory10 = before.pixelCategoryFor(march10)
        val beforeCategory11 = before.pixelCategoryFor(march11)
        val beforeDescription10 = before.dayDescription(march10)

        // Travel west across the date line: today's local date moves backward while
        // stored observations keep their recorded local dates.
        todayFlow.value = LocalDate.of(2028, 3, 9)
        advanceUntilIdle()
        val after = vm.uiState.value
        assertEquals(LocalDate.of(2028, 3, 9), after.today)
        assertEquals(YearDayStatus.RECORDED, after.statusFor(march10))
        assertEquals(YearDayStatus.RECORDED, after.statusFor(march11))
        assertEquals(beforeCategory10, after.pixelCategoryFor(march10))
        assertEquals(beforeCategory11, after.pixelCategoryFor(march11))
        assertEquals(beforeDescription10, after.dayDescription(march10))
        assertEquals(
            "March 11, 2028. Mood. Average 5.0 from 1 sample.",
            after.dayDescription(march11),
        )
        assertEquals(beforeIncludedDays, after.selectedMetricSummary.includedDays)
        assertEquals(beforeAnnualMean!!, after.selectedMetricSummary.annualMean!!, 0.0)
        assertEquals("3.0", after.annualMeanText)

        // Truly empty dates after today are still future.
        assertEquals(YearDayStatus.FUTURE, after.statusFor(march12))
        assertNull(after.pixelCategoryFor(march12))
        assertEquals("March 12, 2028. Mood. Future.", after.dayDescription(march12))

        vm.selectMode(YearMode.EVENTS)
        advanceUntilIdle()
        val events = vm.uiState.value
        assertEquals(YearDayStatus.RECORDED, events.statusFor(march10))
        assertEquals(YearDayStatus.RECORDED, events.statusFor(march11))
        assertEquals(2, events.selectedEventSummary.occurrenceCount(march10))
        assertEquals(3, events.selectedEventSummary.totalOccurrences)
        assertEquals(2, events.pixelCategoryFor(march10))
        assertEquals(
            "March 10, 2028. LBRP. 2 occurrences.",
            events.dayDescription(march10),
        )
        assertEquals(
            "March 11, 2028. LBRP. 1 occurrence.",
            events.dayDescription(march11),
        )
        assertEquals(YearDayStatus.FUTURE, events.statusFor(march12))
        assertEquals("March 12, 2028. LBRP. Future.", events.dayDescription(march12))
    }

    @Test
    fun layoutDefaultsToCompactForInitialAndLoadedState() = runTest(testDispatcher) {
        val source = FakeYearDataSource()
        val vm = YearViewModel(source, MutableStateFlow(today), today)

        assertEquals(YearLayout.COMPACT, vm.uiState.value.layout)

        backgroundScope.launch { vm.uiState.collect {} }
        advanceUntilIdle()
        assertEquals(YearLayout.COMPACT, vm.uiState.value.layout)
    }

    @Test
    fun layoutTogglePreservesYearSelectionAndFocusedDate() = runTest(testDispatcher) {
        val source = FakeYearDataSource().apply {
            eventTypes.value = listOf(
                eventType(firstTypeId, "LBRP", sortOrder = 0),
                eventType(secondTypeId, "Caffeine", sortOrder = 1),
            )
        }
        val vm = observeYear(source)
        assertEquals(YearLayout.COMPACT, vm.uiState.value.layout)
        vm.selectYear(2027)
        vm.selectMode(YearMode.EVENTS)
        vm.selectEventType(secondTypeId)
        vm.selectMetric(Metric.ENERGY)
        vm.selectDate(LocalDate.of(2027, 6, 15))
        advanceUntilIdle()
        assertEquals(LocalDate.of(2027, 6, 15), vm.uiState.value.selectedDate)

        // Explicitly change layout before asserting a transition.
        vm.selectLayout(YearLayout.MONTHS)
        advanceUntilIdle()
        val months = vm.uiState.value
        assertEquals(YearLayout.MONTHS, months.layout)
        assertEquals(2027, months.year)
        assertEquals(YearMode.EVENTS, months.mode)
        assertEquals(Metric.ENERGY, months.selectedMetric)
        assertEquals(secondTypeId, months.selectedEventTypeId)
        assertEquals(LocalDate.of(2027, 6, 15), months.selectedDate)

        vm.selectLayout(YearLayout.COMPACT)
        advanceUntilIdle()
        val compact = vm.uiState.value
        assertEquals(YearLayout.COMPACT, compact.layout)
        assertEquals(2027, compact.year)
        assertEquals(YearMode.EVENTS, compact.mode)
        assertEquals(Metric.ENERGY, compact.selectedMetric)
        assertEquals(secondTypeId, compact.selectedEventTypeId)
        assertEquals(LocalDate.of(2027, 6, 15), compact.selectedDate)
    }

    @Test
    fun switchingMoodToMissingLibidoChangesMeanCountAndPixelState() = runTest(testDispatcher) {
        val source = FakeYearDataSource().apply {
            checkIns.value = listOf(
                checkIn("2028-03-10T14:00:00Z", mood = 1, energy = 2, libido = null),
                checkIn("2028-03-10T23:00:00Z", mood = 5, energy = null, libido = null),
            )
        }
        val vm = observeYear(source)
        val march10 = LocalDate.of(2028, 3, 10)
        val mood = vm.uiState.value
        assertEquals(1, mood.selectedMetricSummary.includedDays)
        assertEquals("3.0", mood.annualMeanText)
        assertEquals(3, mood.pixelCategoryFor(march10))
        assertEquals(YearDayStatus.RECORDED, mood.statusFor(march10))

        vm.selectMetric(Metric.LIBIDO)
        advanceUntilIdle()
        val libido = vm.uiState.value
        assertEquals(Metric.LIBIDO, libido.selectedMetric)
        assertEquals(0, libido.selectedMetricSummary.includedDays)
        assertNull(libido.selectedMetricSummary.annualMean)
        assertEquals("—", libido.annualMeanText)
        assertNull(libido.pixelCategoryFor(march10))
        assertEquals(YearDayStatus.MISSING, libido.statusFor(march10))
        assertEquals("March 10, 2028. Libido. No data.", libido.dayDescription(march10))
    }

    @Test
    fun painRenameResolvesLegendAndCellTextBySlotWithIdenticalCountsAndCategories() = runTest(testDispatcher) {
        val source = FakeYearDataSource().apply {
            checkIns.value = listOf(
                checkIn("2028-03-10T14:00:00Z", mood = null, energy = null, libido = 2),
                checkIn("2028-03-10T16:00:00Z", mood = null, energy = null, libido = 3),
                checkIn("2028-03-11T15:00:00Z", mood = null, energy = null, libido = 4),
            )
            eventTypes.value = listOf(eventType(firstTypeId, "LBRP", sortOrder = 0))
        }
        val vm = observeYear(source)
        vm.selectMetric(Metric.LIBIDO)
        advanceUntilIdle()
        val march10 = LocalDate.of(2028, 3, 10)
        val march11 = LocalDate.of(2028, 3, 11)
        val before = vm.uiState.value
        val beforeCategory10 = before.pixelCategoryFor(march10)
        val beforeCategory11 = before.pixelCategoryFor(march11)
        val beforeCounts = before.selectedMetricSummary.loggedDays.mapValues { it.value.count }
        assertEquals(3, beforeCategory10)
        assertEquals(4, beforeCategory11)
        assertEquals("Libido", before.selectionName)
        assertTrue(before.dayDescription(march10).contains("Libido"))

        source.definitions.value = DefaultMetricCatalog.definitions.map { definition ->
            if (definition.metric == Metric.LIBIDO) {
                MetricDefinition(
                    metric = Metric.LIBIDO,
                    name = "Pain",
                    descriptors = listOf("None", "Mild", "Moderate", "Severe", "Extreme"),
                )
            } else {
                definition
            }
        }
        advanceUntilIdle()
        val after = vm.uiState.value
        assertEquals("Pain", after.selectionName)
        assertEquals("Pain", after.selectedMetricDefinition.name)
        assertEquals("Severe", after.selectedMetricDefinition.descriptorFor(4))
        assertEquals(beforeCategory10, after.pixelCategoryFor(march10))
        assertEquals(beforeCategory11, after.pixelCategoryFor(march11))
        assertEquals(beforeCounts, after.selectedMetricSummary.loggedDays.mapValues { it.value.count })
        assertEquals(before.selectedMetricSummary.includedDays, after.selectedMetricSummary.includedDays)
        assertEquals(before.selectedMetricSummary.annualMean!!, after.selectedMetricSummary.annualMean!!, 0.0)
        assertEquals(
            "March 10, 2028. Pain. Average 2.5 from 2 samples.",
            after.dayDescription(march10),
        )

        // Event selector and cell text also resolve by event type ID after a rename.
        source.eventTypes.value = listOf(eventType(firstTypeId, "Practice", sortOrder = 0))
        source.events.value = listOf(event("2028-03-10T15:00:00Z", firstTypeId))
        vm.selectMode(YearMode.EVENTS)
        advanceUntilIdle()
        val events = vm.uiState.value
        assertEquals(firstTypeId, events.selectedEventTypeId)
        assertEquals("Practice", events.selectionName)
        assertEquals("March 10, 2028. Practice. 1 occurrence.", events.dayDescription(march10))
    }

    @Test
    fun eventOnlyLeapDayChangesNoMetricMean() = runTest(testDispatcher) {
        val source = FakeYearDataSource().apply {
            checkIns.value = listOf(
                checkIn("2028-03-10T14:00:00Z", mood = 1, energy = null, libido = null),
                checkIn("2028-03-10T23:00:00Z", mood = 5, energy = null, libido = null),
                checkIn("2028-03-11T15:00:00Z", mood = 5, energy = null, libido = null),
            )
            eventTypes.value = listOf(eventType(firstTypeId, "LBRP", sortOrder = 0))
            events.value = listOf(event("2028-02-29T18:00:00Z", firstTypeId))
        }
        val vm = observeYear(source)
        val state = vm.uiState.value
        val leapDay = LocalDate.of(2028, 2, 29)

        assertEquals(2, state.selectedMetricSummary.includedDays)
        assertEquals(4.0, state.selectedMetricSummary.annualMean!!, 1e-9)
        assertEquals("4.0", state.annualMeanText)
        assertEquals(YearDayStatus.MISSING, state.statusFor(leapDay))
        assertEquals(1, state.selectedEventSummary.occurrenceCount(leapDay))
    }

    private fun TestScope.observeYear(
        source: FakeYearDataSource,
        todayDate: LocalDate = today,
        todayFlow: MutableStateFlow<LocalDate> = MutableStateFlow(todayDate),
    ): YearViewModel {
        val vm = YearViewModel(source, todayFlow, todayDate)
        backgroundScope.launch { vm.uiState.collect {} }
        advanceUntilIdle()
        return vm
    }

    private class FakeYearDataSource : YearDataSource {
        val checkIns = MutableStateFlow<List<CheckInEntity>>(emptyList())
        val events = MutableStateFlow<List<EventEntity>>(emptyList())
        val definitions = MutableStateFlow(DefaultMetricCatalog.definitions)
        val eventTypes = MutableStateFlow<List<EventTypeEntity>>(emptyList())

        override fun observeCheckInsInRange(start: LocalDate, end: LocalDate): Flow<List<CheckInEntity>> =
            checkIns.map { rows -> rows.filter { it.observation.localDate in start..end } }

        override fun observeEventsInRange(start: LocalDate, end: LocalDate): Flow<List<EventEntity>> =
            events.map { rows -> rows.filter { it.observation.localDate in start..end } }

        override fun observeMetricDefinitions(): Flow<List<MetricDefinition>> = definitions

        override fun observeEventTypes(): Flow<List<EventTypeEntity>> = eventTypes
    }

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

    private fun eventType(
        id: String,
        name: String,
        sortOrder: Int,
        archived: Boolean = false,
    ): EventTypeEntity = EventTypeEntity(
        id = id,
        displayName = name,
        sortOrder = sortOrder,
        archived = archived,
        activeNameKey = if (archived) null else name.lowercase(),
        createdAt = fixedInstant,
        updatedAt = fixedInstant,
    )
}
