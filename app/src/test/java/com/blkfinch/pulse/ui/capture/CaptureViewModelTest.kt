package com.blkfinch.pulse.ui.capture

import com.blkfinch.pulse.data.CheckInEntity
import com.blkfinch.pulse.data.EventEntity
import com.blkfinch.pulse.data.EventTypeEntity
import com.blkfinch.pulse.data.RecordedObservation
import com.blkfinch.pulse.domain.Metric
import com.blkfinch.pulse.domain.ObservationTime
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.util.UUID
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class CaptureViewModelTest {
    private val testDispatcher = StandardTestDispatcher()
    private val chicago = ZoneId.of("America/Chicago")

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun emptyDraftDisablesSaveAndWritesNothing() = runTest(testDispatcher) {
        var calls = 0
        val vm = CaptureViewModel(
            saver = CheckInSaver { mood, energy, libido ->
                calls++
                savedCheckIn(mood, energy, libido)
            },
        )

        assertFalse(vm.uiState.value.canSave)
        vm.save()
        advanceUntilIdle()

        assertEquals(0, calls)
        assertFalse(vm.uiState.value.isSaving)
        assertEquals(0, vm.uiState.value.savedCount)
    }

    @Test
    fun partialDraftPersistsOnlySelectedValuesAndClearsAfterManualSave() = runTest(testDispatcher) {
        val captured = mutableListOf<Triple<Int?, Int?, Int?>>()
        val vm = CaptureViewModel(
            saver = CheckInSaver { mood, energy, libido ->
                captured.add(Triple(mood, energy, libido))
                savedCheckIn(mood, energy, libido)
            },
            closeOnSave = false,
        )

        vm.toggleRating(Metric.MOOD, 4)
        assertTrue(vm.uiState.value.canSave)
        vm.toggleRating(Metric.MOOD, 4)
        assertFalse(vm.uiState.value.canSave)
        assertNull(vm.uiState.value.draft.mood)

        vm.toggleRating(Metric.MOOD, 4)
        vm.save()
        advanceUntilIdle()

        assertEquals(listOf(Triple(4, null, null)), captured)
        assertEquals(CaptureDraft(), vm.uiState.value.draft)
        assertEquals(1, vm.uiState.value.savedCount)
        assertEquals(LocalTime.of(10, 15), vm.uiState.value.lastSavedAt)
        assertFalse(vm.uiState.value.shouldClose)
        assertFalse(vm.uiState.value.canSave)
    }

    @Test
    fun fullDraftRequestsCloseWhenCloseOnSaveEnabled() = runTest(testDispatcher) {
        val captured = mutableListOf<Triple<Int?, Int?, Int?>>()
        val vm = CaptureViewModel(
            saver = CheckInSaver { mood, energy, libido ->
                captured.add(Triple(mood, energy, libido))
                savedCheckIn(mood, energy, libido)
            },
            closeOnSave = true,
        )

        vm.toggleRating(Metric.MOOD, 4)
        vm.toggleRating(Metric.ENERGY, 2)
        vm.toggleRating(Metric.LIBIDO, 3)
        vm.save()
        advanceUntilIdle()

        assertEquals(listOf(Triple(4, 2, 3)), captured)
        assertEquals(CaptureDraft(), vm.uiState.value.draft)
        assertTrue(vm.uiState.value.shouldClose)

        vm.toggleRating(Metric.MOOD, 5)
        vm.save()
        advanceUntilIdle()
        assertEquals(CaptureDraft(), vm.uiState.value.draft)
        assertEquals(listOf(Triple(4, 2, 3)), captured)

        vm.onCloseHandled()
        assertFalse(vm.uiState.value.shouldClose)
    }

    @Test
    fun repeatedSaveWhileInFlightWritesOnlyOnceAndIgnoresEdits() = runTest(testDispatcher) {
        val pending = CompletableDeferred<CheckInEntity>()
        var calls = 0
        val vm = CaptureViewModel(
            saver = CheckInSaver { mood, energy, libido ->
                calls++
                pending.await()
            },
        )

        vm.toggleRating(Metric.MOOD, 5)
        vm.save()
        runCurrent()

        assertEquals(1, calls)
        assertTrue(vm.uiState.value.isSaving)
        assertFalse(vm.uiState.value.canSave)

        // Second tap and rating changes during in-flight save are ignored.
        vm.save()
        vm.toggleRating(Metric.ENERGY, 3)
        runCurrent()

        assertEquals(1, calls)
        assertNull(vm.uiState.value.draft.energy)

        pending.complete(savedCheckIn(5, null, null))
        advanceUntilIdle()

        assertFalse(vm.uiState.value.isSaving)
        assertEquals(CaptureDraft(), vm.uiState.value.draft)
        assertEquals(1, vm.uiState.value.savedCount)
    }

    @Test
    fun failedWriteRetainsDraftAndAllowsRetry() = runTest(testDispatcher) {
        var attempt = 0
        val vm = CaptureViewModel(
            saver = CheckInSaver { mood, energy, libido ->
                attempt++
                if (attempt == 1) {
                    throw IllegalStateException("disk full")
                }
                savedCheckIn(mood, energy, libido)
            },
            closeOnSave = true,
        )

        vm.toggleRating(Metric.MOOD, 2)
        vm.toggleRating(Metric.LIBIDO, 4)
        vm.save()
        advanceUntilIdle()

        assertFalse(vm.uiState.value.isSaving)
        assertEquals(CaptureDraft(mood = 2, energy = null, libido = 4), vm.uiState.value.draft)
        assertNotNull(vm.uiState.value.errorMessage)
        assertFalse(vm.uiState.value.shouldClose)
        assertTrue(vm.uiState.value.canSave)

        vm.save()
        advanceUntilIdle()

        assertEquals(2, attempt)
        assertNull(vm.uiState.value.errorMessage)
        assertEquals(CaptureDraft(), vm.uiState.value.draft)
        assertTrue(vm.uiState.value.shouldClose)
    }

    @Test
    fun clearRatingClearsOnlySpecifiedMetric() {
        val vm = CaptureViewModel(saver = CheckInSaver { m, e, l -> savedCheckIn(m, e, l) })
        vm.toggleRating(Metric.MOOD, 3)
        vm.toggleRating(Metric.ENERGY, 4)

        vm.clearRating(Metric.MOOD)

        assertEquals(CaptureDraft(mood = null, energy = 4, libido = null), vm.uiState.value.draft)
    }

    @Test
    fun timedFeedbackDismissalKeepsEventsAndOlderIdCannotClearNewerFeedback() = runTest(testDispatcher) {
        val persistedEvents = mutableListOf<EventEntity>()
        val type = EventTypeEntity(
            id = "type-1", displayName = "Meal", sortOrder = 0, archived = false, activeNameKey = "meal",
            createdAt = Instant.parse("2026-03-10T15:00:00Z"),
            updatedAt = Instant.parse("2026-03-10T15:00:00Z"),
        )
        val vm = CaptureViewModel(
            saver = CheckInSaver { m, e, l -> savedCheckIn(m, e, l) },
            eventWriter = {
                EventEntity(
                    id = "event-${persistedEvents.size + 1}",
                    observation = RecordedObservation(ObservationTime.at(Instant.parse("2026-03-10T15:15:00Z"), chicago)),
                    eventTypeId = type.id,
                    metadataJson = null,
                    createdAt = Instant.parse("2026-03-10T15:15:00Z"),
                    updatedAt = Instant.parse("2026-03-10T15:15:00Z"),
                ).also(persistedEvents::add)
            },
            eventDeleter = { id -> persistedEvents.removeAll { it.id == id } },
        )

        vm.logEvent(type)
        advanceUntilIdle()
        val firstId = vm.uiState.value.loggedEvent!!.id
        assertEquals(listOf(firstId), persistedEvents.map { it.id })

        vm.logEvent(type)
        advanceUntilIdle()
        val newerId = vm.uiState.value.loggedEvent!!.id
        assertTrue(newerId != firstId)
        assertEquals(listOf(firstId, newerId), persistedEvents.map { it.id })

        vm.dismissEventFeedback(firstId)
        assertEquals(newerId, vm.uiState.value.loggedEvent?.id)
        vm.dismissEventFeedback(newerId)
        assertNull(vm.uiState.value.loggedEvent)
        assertEquals(listOf(firstId, newerId), persistedEvents.map { it.id })
    }

    private fun savedCheckIn(mood: Int?, energy: Int?, libido: Int?): CheckInEntity {
        val time = ObservationTime.at(Instant.parse("2026-03-10T15:15:00Z"), chicago)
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
}
