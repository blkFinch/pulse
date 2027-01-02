package com.blkfinch.pulse.ui.inspect

import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.blkfinch.pulse.data.CheckInEntity
import com.blkfinch.pulse.data.EventEntity
import com.blkfinch.pulse.data.EventTypeEntity
import com.blkfinch.pulse.data.RecordedObservation
import com.blkfinch.pulse.domain.DefaultMetricCatalog
import com.blkfinch.pulse.domain.MetricDefinition
import com.blkfinch.pulse.domain.ObservationTime
import com.blkfinch.pulse.ui.theme.PulseTheme
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class InspectScreenTest {
    @get:Rule val compose = createComposeRule()

    private val zone = ZoneId.of("America/Chicago")
    private val date = LocalDate.of(2028, 3, 10)
    private val typeId = "00000000-0000-4000-8000-000000000099"
    private val source = FakeInspectDataSource()
    private val mutations = mutableListOf<String>()

    @Test
    fun cancellingEditAndDeleteKeepsRowAndStoredRecord() {
        val checkIn = addCheckIn("2028-03-10T14:00:00Z", mood = 2)
        launch()
        waitForTag("inspect-checkin-${checkIn.id}")

        compose.onNodeWithTag("inspect-checkin-${checkIn.id}-edit").performScrollTo().performClick()
        waitForTag("inspect-edit-date")
        compose.onNodeWithText("Cancel").performClick()
        waitForTag("inspect-checkin-${checkIn.id}")
        assertEquals(2, source.checkIns.value.single().mood)

        compose.onNodeWithTag("inspect-checkin-${checkIn.id}-delete").performScrollTo().performClick()
        waitForTag("inspect-confirm-delete")
        compose.onNodeWithText("Cancel").performClick()
        waitForTag("inspect-checkin-${checkIn.id}")
        assertEquals(1, source.checkIns.value.size)
        assertTrue(mutations.isEmpty())
    }

    @Test
    fun failedEditAndDeleteShowErrorsAndKeepDraft() {
        val checkIn = addCheckIn("2028-03-10T14:00:00Z", mood = 2)
        source.failEditCheckIn = true
        source.failDeleteCheckIn = true
        launch()
        waitForTag("inspect-checkin-${checkIn.id}")

        compose.onNodeWithTag("inspect-checkin-${checkIn.id}-edit").performScrollTo().performClick()
        waitForTag("inspect-edit-date")
        compose.onNodeWithTag("inspect-mood-5").performScrollTo().performClick()
        compose.onNodeWithTag("inspect-save-edit").performClick()
        waitForText("Could not update record. Your edits are kept. Try again.")
        compose.onNodeWithTag("inspect-mood-5").assertIsSelected()
        compose.onNodeWithText("Cancel").performClick()
        waitForTag("inspect-checkin-${checkIn.id}")
        assertEquals(2, source.checkIns.value.single().mood)

        compose.onNodeWithTag("inspect-checkin-${checkIn.id}-delete").performScrollTo().performClick()
        compose.onNodeWithTag("inspect-confirm-delete").performClick()
        waitForTag("inspect-delete-error")
        compose.onNodeWithText("Could not delete record. Try again.").assertExists()
        assertEquals(1, source.checkIns.value.size)
        compose.onNodeWithText("Cancel").performClick()
    }

    @Test
    fun confirmedDeleteRemovesRowAndEventMutationCallbackOnlyRunsForEvents() {
        val checkIn = addCheckIn("2028-03-10T14:00:00Z", mood = 2)
        val event = addEvent("2028-03-10T15:00:00Z")
        source.eventTypes.value = listOf(eventType())
        launch()
        waitForTag("inspect-checkin-${checkIn.id}")

        compose.onNodeWithTag("inspect-checkin-${checkIn.id}-edit").performScrollTo().performClick()
        waitForTag("inspect-edit-date")
        compose.onNodeWithTag("inspect-mood-5").performScrollTo().performClick()
        compose.onNodeWithTag("inspect-save-edit").performClick()
        compose.waitUntil(timeoutMillis = 5_000) { source.checkIns.value.single().mood == 5 }
        assertTrue(mutations.isEmpty())

        compose.onNodeWithTag("inspect-event-${event.id}-edit").performScrollTo().performClick()
        waitForTag("inspect-edit-date")
        compose.onNodeWithTag("inspect-edit-time").performTextReplacement("10:00:00.000")
        compose.onNodeWithTag("inspect-save-edit").performClick()
        compose.waitUntil(timeoutMillis = 5_000) { source.events.value.single().observation.localTime.hour == 10 }
        assertEquals(listOf(event.id), mutations)

        compose.onNodeWithTag("inspect-event-${event.id}-delete").performScrollTo().performClick()
        compose.onNodeWithTag("inspect-confirm-delete").performClick()
        compose.waitUntil(timeoutMillis = 5_000) { source.events.value.isEmpty() }
        assertEquals(listOf(event.id, event.id), mutations)
        compose.onAllNodesWithTag("inspect-event-${event.id}").fetchSemanticsNodes().let { assertTrue(it.isEmpty()) }
    }

    @Test
    fun failedEventEditDoesNotInvokeMutationCallback() {
        val event = addEvent("2028-03-10T15:00:00Z")
        source.eventTypes.value = listOf(eventType())
        source.failEditEvent = true
        launch()
        waitForTag("inspect-event-${event.id}")

        compose.onNodeWithTag("inspect-event-${event.id}-edit").performScrollTo().performClick()
        waitForTag("inspect-edit-date")
        compose.onNodeWithTag("inspect-edit-time").performTextReplacement("10:00:00.000")
        compose.onNodeWithTag("inspect-save-edit").performClick()
        waitForText("Could not update record. Your edits are kept. Try again.")
        assertTrue(mutations.isEmpty())
        // 15:00Z on 10 March 2028 is 09:00 in Chicago (CST, UTC-6); the failed edit must not change it.
        assertEquals(event, source.events.value.single())
        assertEquals(9, source.events.value.single().observation.localTime.hour)
    }

    private fun launch(): InspectViewModel {
        val model = InspectViewModel(source, date, typeId)
        compose.setContent {
            PulseTheme {
                InspectScreen(
                    viewModel = model,
                    onBack = {},
                    onEventMutationSucceeded = mutations::add,
                )
            }
        }
        waitForTag("inspect-screen")
        return model
    }

    private fun addCheckIn(
        utc: String,
        mood: Int? = null,
        energy: Int? = null,
        libido: Int? = null,
    ): CheckInEntity {
        val time = ObservationTime.at(Instant.parse(utc), zone)
        val row = CheckInEntity(
            id = "checkin-${source.checkIns.value.size}",
            observation = RecordedObservation(time),
            mood = mood,
            energy = energy,
            libido = libido,
            createdAt = time.instant,
            updatedAt = time.instant,
        )
        source.checkIns.value += row
        return row
    }

    private fun addEvent(utc: String): EventEntity {
        val time = ObservationTime.at(Instant.parse(utc), zone)
        val row = EventEntity(
            id = "event-${source.events.value.size}",
            observation = RecordedObservation(time),
            eventTypeId = typeId,
            metadataJson = null,
            createdAt = time.instant,
            updatedAt = time.instant,
        )
        source.events.value += row
        return row
    }

    private fun eventType() = EventTypeEntity(
        id = typeId,
        displayName = "LBRP",
        sortOrder = 0,
        archived = false,
        activeNameKey = "lbrp",
        createdAt = Instant.EPOCH,
        updatedAt = Instant.EPOCH,
    )

    private fun waitForTag(tag: String) {
        compose.waitUntil(timeoutMillis = 5_000) {
            compose.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun waitForText(text: String) {
        compose.waitUntil(timeoutMillis = 5_000) {
            runCatching {
                compose.onNodeWithText(text).fetchSemanticsNode()
            }.isSuccess
        }
    }

    private class FakeInspectDataSource : InspectDataSource {
        val checkIns = MutableStateFlow<List<CheckInEntity>>(emptyList())
        val events = MutableStateFlow<List<EventEntity>>(emptyList())
        val eventTypes = MutableStateFlow<List<EventTypeEntity>>(emptyList())
        val definitions = MutableStateFlow(DefaultMetricCatalog.definitions)
        var failEditCheckIn = false
        var failDeleteCheckIn = false
        var failEditEvent = false
        var failDeleteEvent = false

        override fun observeCheckIns(day: LocalDate): Flow<List<CheckInEntity>> =
            checkIns.map { rows -> rows.filter { it.observation.localDate == day } }

        override fun observeEvents(day: LocalDate): Flow<List<EventEntity>> =
            events.map { rows -> rows.filter { it.observation.localDate == day } }

        override fun observeEventTypes(): Flow<List<EventTypeEntity>> = eventTypes
        override fun observeMetricDefinitions(): Flow<List<MetricDefinition>> = definitions

        override suspend fun editCheckIn(
            id: String,
            mood: Int?,
            energy: Int?,
            libido: Int?,
            local: LocalDateTime?,
            offset: ZoneOffset?,
        ) {
            if (failEditCheckIn) error("Simulated edit failure")
            checkIns.value = checkIns.value.map { row ->
                if (row.id != id) row else row.copy(
                    mood = mood,
                    energy = energy,
                    libido = libido,
                    observation = if (local == null) row.observation else RecordedObservation(
                        ObservationTime.resolveEdit(local, ZoneId.of(row.observation.zoneId), offset),
                    ),
                )
            }
        }

        override suspend fun editEventTime(id: String, local: LocalDateTime, offset: ZoneOffset?) {
            if (failEditEvent) error("Simulated edit failure")
            events.value = events.value.map { row ->
                if (row.id != id) row else row.copy(
                    observation = RecordedObservation(
                        ObservationTime.resolveEdit(local, ZoneId.of(row.observation.zoneId), offset),
                    ),
                )
            }
        }

        override suspend fun deleteCheckIn(id: String) {
            if (failDeleteCheckIn) error("Simulated delete failure")
            checkIns.value = checkIns.value.filterNot { it.id == id }
        }

        override suspend fun deleteEvent(id: String) {
            if (failDeleteEvent) error("Simulated delete failure")
            events.value = events.value.filterNot { it.id == id }
        }
    }
}
