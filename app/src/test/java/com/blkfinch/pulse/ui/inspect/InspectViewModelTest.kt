package com.blkfinch.pulse.ui.inspect

import com.blkfinch.pulse.data.CheckInEntity
import com.blkfinch.pulse.data.EventEntity
import com.blkfinch.pulse.data.EventTypeEntity
import com.blkfinch.pulse.data.RecordedObservation
import com.blkfinch.pulse.domain.DefaultMetricCatalog
import com.blkfinch.pulse.domain.MetricDefinition
import com.blkfinch.pulse.domain.ObservationTime
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class InspectViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val zone = ZoneId.of("America/Chicago")
    private val march10 = LocalDate.of(2028, 3, 10)
    private val march11 = march10.plusDays(1)
    private val lbrpId = "00000000-0000-4000-8000-000000000001"

    @Before fun setUp() = Dispatchers.setMain(dispatcher)
    @After fun tearDown() = Dispatchers.resetMain()

    @Test
    fun movingSampleRefreshesSourceAndDestinationDailyMeans() = runTest(dispatcher) {
        val source = FakeInspectDataSource()
        val stays = source.addCheckIn("2028-03-10T14:00:00Z", mood = 2)
        val moves = source.addCheckIn("2028-03-10T16:00:00Z", mood = 4)
        source.addCheckIn("2028-03-11T15:00:00Z", mood = 1)
        val vm = observe(source)

        assertEquals(3.0, vm.uiState.value.aggregation.mood.mean!!, 0.0)
        vm.editCheckIn(
            moves.id, moves.mood, moves.energy, moves.libido,
            LocalDateTime.of(2028, 3, 11, 12, 0), null,
        )
        advanceUntilIdle()

        assertEquals(listOf(stays.id), vm.uiState.value.checkIns.map { it.id })
        assertEquals(2.0, vm.uiState.value.aggregation.mood.mean!!, 0.0)
        assertEquals(1, vm.uiState.value.aggregation.mood.count)

        vm.nextDay()
        advanceUntilIdle()
        assertEquals(march11, vm.uiState.value.date)
        assertEquals(2.5, vm.uiState.value.aggregation.mood.mean!!, 0.0)
        assertEquals(2, vm.uiState.value.aggregation.mood.count)
        assertTrue(vm.uiState.value.checkIns.any { it.id == moves.id })
        assertEquals(zone.id, vm.uiState.value.checkIns.single { it.id == moves.id }.observation.zoneId)
    }

    @Test
    fun deletingSampleImmediatelyRefreshesMeansCountsAndEntries() = runTest(dispatcher) {
        val source = FakeInspectDataSource()
        val stays = source.addCheckIn("2028-03-10T14:00:00Z", mood = 3)
        val removed = source.addCheckIn("2028-03-10T16:00:00Z", mood = 5, energy = 2)
        val vm = observe(source)

        vm.deleteCheckIn(removed.id)
        advanceUntilIdle()

        assertEquals(listOf(stays.id), vm.uiState.value.checkIns.map { it.id })
        assertEquals(3.0, vm.uiState.value.aggregation.mood.mean!!, 0.0)
        assertEquals(1, vm.uiState.value.aggregation.mood.count)
        assertEquals(0, vm.uiState.value.aggregation.energy.count)
        assertNull(vm.uiState.value.aggregation.energy.mean)
        assertEquals(1, vm.uiState.value.ratingSamples.size)
    }

    @Test
    fun eventOnlyDayKeepsBlankRatingsAndCoincidentEntriesIndependent() = runTest(dispatcher) {
        val source = FakeInspectDataSource()
        source.eventTypes.value = listOf(eventType("LBRP", archived = true))
        val first = source.addEvent("2028-03-10T14:00:00Z")
        val second = source.addEvent("2028-03-10T14:00:00Z")
        val checkIn = source.addCheckIn("2028-03-10T14:00:00Z")
        val vm = observe(source)

        val state = vm.uiState.value
        assertNull(state.aggregation.mood.mean)
        assertEquals(0, state.aggregation.mood.count)
        assertEquals(2, state.selectedEventCount)
        assertEquals(listOf("08:00:00.000", "08:00:00.000"), state.selectedEventTimes)
        assertEquals(3, state.entriesOldestFirst.size)
        assertEquals(listOf(checkIn.id, first.id, second.id), state.entriesOldestFirst.map { it.id })
        assertEquals("LBRP", state.selectedEventTypeName)
        assertTrue(state.selectedEventType!!.archived)
    }

    @Test
    fun renamedMetricUsesCurrentNameAndDescriptorForHistoricalSample() = runTest(dispatcher) {
        val source = FakeInspectDataSource()
        source.addCheckIn("2028-03-10T14:00:00Z", libido = 4)
        val vm = observe(source)
        source.definitions.value = DefaultMetricCatalog.definitions.map { definition ->
            if (definition.metric == com.blkfinch.pulse.domain.Metric.LIBIDO) {
                MetricDefinition(definition.metric, "Pain", listOf("None", "Mild", "Moderate", "Severe", "Extreme"))
            } else definition
        }
        advanceUntilIdle()

        val state = vm.uiState.value
        assertEquals("Pain", state.metricDefinitions.single { it.metric == com.blkfinch.pulse.domain.Metric.LIBIDO }.name)
        assertEquals("Severe", state.ratingSamples.single().descriptor)
        assertEquals(4, state.ratingSamples.single().score)
    }

    @Test
    fun emptyDayAndDaySteppingAcrossYearBoundary() = runTest(dispatcher) {
        val source = FakeInspectDataSource()
        val vm = observe(source, initialDate = LocalDate.of(2028, 12, 31))

        assertEquals(LocalDate.of(2028, 12, 31), vm.uiState.value.date)
        assertTrue(vm.uiState.value.entriesOldestFirst.isEmpty())
        assertNull(vm.uiState.value.aggregation.mood.mean)

        vm.nextDay()
        advanceUntilIdle()
        assertEquals(LocalDate.of(2029, 1, 1), vm.uiState.value.date)

        vm.previousDay()
        advanceUntilIdle()
        assertEquals(LocalDate.of(2028, 12, 31), vm.uiState.value.date)
    }

    @Test
    fun ratingOnlyEditPreservesRecordedDateZoneOffsetAndInstant() = runTest(dispatcher) {
        val source = FakeInspectDataSource()
        val row = source.addCheckIn("2028-03-10T14:00:00Z", mood = 2, energy = null, libido = 4)
        val vm = observe(source)
        val original = row.observation

        vm.editCheckIn(row.id, mood = 2, energy = null, libido = 5, local = null, offset = null)
        advanceUntilIdle()

        val updated = vm.uiState.value.checkIns.single()
        assertEquals(original, updated.observation)
        assertEquals(2, updated.mood)
        assertNull(updated.energy)
        assertEquals(5, updated.libido)
    }

    @Test
    fun eventTimestampCorrectionMovesDatesAndRejectsGapOrAmbiguousOverlap() = runTest(dispatcher) {
        val source = FakeInspectDataSource()
        val event = source.addEvent("2028-03-10T14:00:00Z")
        val vm = observe(source)

        vm.editEventTime(event.id, LocalDateTime.of(2028, 3, 11, 9, 0), null)
        advanceUntilIdle()
        assertTrue(vm.uiState.value.eventsOldestFirst.isEmpty())

        vm.nextDay()
        advanceUntilIdle()
        val moved = vm.uiState.value.eventsOldestFirst.single()
        assertEquals(LocalDate.of(2028, 3, 11), moved.observation.localDate)
        assertEquals(9, moved.observation.localTime.hour)

        assertThrows(IllegalArgumentException::class.java) {
            runBlocking { vm.editEventTime(event.id, LocalDateTime.of(2028, 3, 12, 2, 30), null) }
        }
        val repeated = LocalDateTime.of(2028, 11, 5, 1, 30)
        assertThrows(IllegalArgumentException::class.java) {
            runBlocking { vm.editEventTime(event.id, repeated, null) }
        }
        vm.editEventTime(event.id, repeated, ZoneOffset.ofHours(-5))
        advanceUntilIdle()
        assertEquals(repeated.toLocalTime(), source.events.value.single().observation.localTime)
    }

    private fun TestScope.observe(
        source: FakeInspectDataSource,
        initialDate: LocalDate = march10,
    ): InspectViewModel {
        val vm = InspectViewModel(source, initialDate, lbrpId)
        backgroundScope.launch { vm.uiState.collect {} }
        advanceUntilIdle()
        return vm
    }
    private class FakeInspectDataSource : InspectDataSource {
        val checkIns = MutableStateFlow<List<CheckInEntity>>(emptyList())
        val events = MutableStateFlow<List<EventEntity>>(emptyList())
        val eventTypes = MutableStateFlow<List<EventTypeEntity>>(emptyList())
        val definitions = MutableStateFlow(DefaultMetricCatalog.definitions)

        fun addCheckIn(utc: String, mood: Int? = null, energy: Int? = null, libido: Int? = null): CheckInEntity {
            val time = ObservationTime.at(Instant.parse(utc), ZoneId.of("America/Chicago"))
            val row = CheckInEntity(
                id = "checkin-${checkIns.value.size}", observation = RecordedObservation(time),
                mood = mood, energy = energy, libido = libido,
                createdAt = time.instant, updatedAt = time.instant,
            )
            checkIns.value += row
            return row
        }

        fun addEvent(utc: String): EventEntity {
            val time = ObservationTime.at(Instant.parse(utc), ZoneId.of("America/Chicago"))
            val row = EventEntity(
                id = "event-${events.value.size}", observation = RecordedObservation(time),
                eventTypeId = "00000000-0000-4000-8000-000000000001", metadataJson = null,
                createdAt = time.instant, updatedAt = time.instant,
            )
            events.value += row
            return row
        }

        override fun observeCheckIns(day: LocalDate): Flow<List<CheckInEntity>> =
            checkIns.map { rows -> rows.filter { it.observation.localDate == day } }
        override fun observeEvents(day: LocalDate): Flow<List<EventEntity>> =
            events.map { rows -> rows.filter { it.observation.localDate == day } }
        override fun observeEventTypes(): Flow<List<EventTypeEntity>> = eventTypes
        override fun observeMetricDefinitions(): Flow<List<MetricDefinition>> = definitions

        override suspend fun editCheckIn(
            id: String, mood: Int?, energy: Int?, libido: Int?,
            local: LocalDateTime?, offset: ZoneOffset?,
        ) {
            checkIns.value = checkIns.value.map { row ->
                if (row.id != id) row else row.copy(
                    mood = mood, energy = energy, libido = libido,
                    observation = if (local == null) row.observation else RecordedObservation(
                        ObservationTime.resolveEdit(local, ZoneId.of(row.observation.zoneId), offset),
                    ),
                )
            }
        }
        override suspend fun editEventTime(id: String, local: LocalDateTime, offset: ZoneOffset?) {
            events.value = events.value.map { row ->
                if (row.id != id) row else row.copy(observation = RecordedObservation(
                    ObservationTime.resolveEdit(local, ZoneId.of(row.observation.zoneId), offset),
                ))
            }
        }
        override suspend fun deleteCheckIn(id: String) { checkIns.value = checkIns.value.filterNot { it.id == id } }
        override suspend fun deleteEvent(id: String) { events.value = events.value.filterNot { it.id == id } }
    }

    private fun eventType(name: String, archived: Boolean = false) = EventTypeEntity(
        id = lbrpId, displayName = name, sortOrder = 0, archived = archived,
        activeNameKey = if (archived) null else name.lowercase(),
        createdAt = Instant.EPOCH, updatedAt = Instant.EPOCH,
    )
}
