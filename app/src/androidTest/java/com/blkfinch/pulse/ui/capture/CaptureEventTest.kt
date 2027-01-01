package com.blkfinch.pulse.ui.capture

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.blkfinch.pulse.DedicatedCapture
import com.blkfinch.pulse.data.DefaultEventTypes
import com.blkfinch.pulse.data.PulseDatabase
import com.blkfinch.pulse.data.PulseRepository
import com.blkfinch.pulse.time.PulseClock
import com.blkfinch.pulse.ui.PulseNav
import com.blkfinch.pulse.ui.theme.PulseTheme
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CaptureEventTest {
    @get:Rule
    val compose = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val databaseName = "test-events-${UUID.randomUUID()}.db"
    @Volatile private var now = Instant.parse("2026-03-10T11:42:00Z")
    private val clock = object : Clock() {
        override fun getZone(): ZoneId = ZoneOffset.UTC
        override fun withZone(zone: ZoneId): Clock = Clock.fixed(now, zone)
        override fun instant(): Instant = now
    }
    private val today = LocalDate.of(2026, 3, 10)
    private val mealId = DefaultEventTypes.definitions.first().first
    private val mealKey = "capture-event-$mealId"
    private lateinit var database: PulseDatabase
    private lateinit var repository: PulseRepository

    @Before
    fun openDatabase() {
        database = PulseDatabase.open(context, databaseName, clock)
        repository = PulseRepository(database, clock) { ZoneOffset.UTC }
    }

    @After
    fun closeDatabase() {
        database.close()
        context.deleteDatabase(databaseName)
    }

    @Test
    fun twoTapsAllowExactUndoAndKeepPartialRatingDraft() {
        launchToday()
        waitForTag(mealKey)
        waitForContentDescription("Mood, 4 of 5, Good")
        compose.onNodeWithTag("capture-save").assertIsNotEnabled()
        compose.onNodeWithContentDescription("Mood, 4 of 5, Good").performScrollTo().performClick()

        clickTag(mealKey)
        waitForTag("undo-event")
        val first = runBlocking { repository.observeEvents(today).first().single() }
        now = now.plusSeconds(60)
        clickTag(mealKey)
        waitForText("Meal logged · 11:43")
        assertEquals(2, runBlocking { repository.observeEvents(today).first().size })
        clickTag("undo-event")
        compose.waitUntil(timeoutMillis = 5_000) {
            compose.onAllNodesWithTag("undo-event").fetchSemanticsNodes().isEmpty()
        }
        assertEquals(listOf(first), runBlocking { repository.observeEvents(today).first() })

        compose.onNodeWithContentDescription("Mood, 4 of 5, Good, selected").assertIsSelected()
        compose.onNodeWithTag("capture-save").performScrollTo().assertIsEnabled().performClick()
        waitForText("1 check-in")
        val saved = runBlocking { repository.observeCheckIns(today).first().single() }
        assertEquals(4, saved.mood)
        assertNull(saved.energy)
        assertNull(saved.libido)
    }

    @Test
    fun eventOnlyDaySupportsCorrectionAndConfirmedDelete() {
        launchToday()
        waitForTag(mealKey)
        compose.onNodeWithTag("capture-save").assertIsNotEnabled()
        clickTag(mealKey)
        waitForTag("undo-event")
        compose.onNodeWithTag("capture-save").assertIsNotEnabled()
        val event = runBlocking { repository.observeEvents(today).first().single() }

        compose.onNodeWithText("Daily records").performScrollTo().performClick()
        val row = "event-${event.id}"
        waitForTag(row)
        clickTag("$row-edit")
        compose.onNodeWithTag("records-edit-date").performTextReplacement(today.plusDays(1).toString())
        compose.onNodeWithTag("records-save-edit").performClick()
        waitForTag("records-empty")
        clickTag("records-next-day")
        waitForTag(row)
        clickTag("$row-delete")
        compose.onNodeWithText("Cancel").performClick()
        waitForTag(row)
        clickTag("$row-delete")
        compose.onNodeWithTag("records-confirm-delete").performClick()
        waitForTag("records-empty")

        runBlocking {
            assertTrue(repository.observeEvents(today).first().isEmpty())
            assertTrue(repository.observeEvents(today.plusDays(1)).first().isEmpty())
            assertTrue(repository.observeCheckIns(today).first().isEmpty())
        }
    }

    @Test
    fun dailyEventEditsReconcileOnlyMatchingFeedbackAndKeepRatingDraft() {
        launchToday()
        waitForTag(mealKey)
        waitForContentDescription("Mood, 4 of 5, Good")
        clickTag(mealKey)
        waitForText("Meal logged · 11:42")
        val first = runBlocking { repository.observeEvents(today).first().single() }

        now = now.plusSeconds(60)
        clickTag(mealKey)
        waitForText("Meal logged · 11:43")
        val second = runBlocking { repository.observeEvents(today).first().maxBy { it.observation.instant } }
        compose.onNodeWithContentDescription("Mood, 4 of 5, Good").performScrollTo().performClick()

        compose.onNodeWithText("Daily records").performScrollTo().performClick()
        val firstRow = "event-${first.id}"
        waitForTag(firstRow)
        clickTag("$firstRow-edit")
        compose.onNodeWithTag("records-edit-time").performTextReplacement("10:42:00.000")
        compose.onNodeWithTag("records-save-edit").performClick()
        waitForTag("records-feedback")
        clickTag("records-back")

        waitForText("Meal logged · 11:43")
        compose.onNodeWithContentDescription("Mood, 4 of 5, Good, selected").assertIsSelected()
        runBlocking {
            assertEquals(10, repository.observeEvents(today).first().single { it.id == first.id }.observation.localTime.hour)
        }

        compose.onNodeWithText("Daily records").performScrollTo().performClick()
        val secondRow = "event-${second.id}"
        waitForTag(secondRow)
        clickTag("$secondRow-edit")
        compose.onNodeWithTag("records-edit-date").performTextReplacement(today.plusDays(1).toString())
        compose.onNodeWithTag("records-save-edit").performClick()
        waitForTag("records-feedback")
        clickTag("records-back")

        compose.onAllNodesWithText("Meal logged · 11:43").assertCountEquals(0)
        compose.onAllNodesWithTag("undo-event").assertCountEquals(0)
        compose.onNodeWithContentDescription("Mood, 4 of 5, Good, selected").assertIsSelected()
        runBlocking {
            assertEquals(first.id, repository.observeEvents(today).first().single().id)
            assertEquals(second.id, repository.observeEvents(today.plusDays(1)).first().single().id)
        }
    }

    @Test
    fun dailyEventDeleteClearsMatchingTodayFeedback() {
        launchToday()
        waitForTag(mealKey)
        clickTag(mealKey)
        waitForText("Meal logged · 11:42")
        val event = runBlocking { repository.observeEvents(today).first().single() }

        compose.onNodeWithText("Daily records").performScrollTo().performClick()
        val row = "event-${event.id}"
        waitForTag(row)
        clickTag("$row-delete")
        compose.onNodeWithTag("records-confirm-delete").performClick()
        waitForTag("records-empty")
        clickTag("records-back")

        compose.onNodeWithText("Meal logged · 11:42").assertDoesNotExist()
        compose.onNodeWithTag("undo-event").assertDoesNotExist()
        assertTrue(runBlocking { repository.observeEvents(today).first().isEmpty() })
    }

    @Test
    fun manageRemainsAvailableWithEveryDefaultArchived() {
        runBlocking {
            for ((id, _) in DefaultEventTypes.definitions) repository.setEventTypeArchived(id, true)
        }
        launchToday()
        waitForText("Add event type")
        compose.onNodeWithText("Manage").performScrollTo().performClick()
        waitForText("No active event types")
        compose.onNodeWithText("Add event type").performScrollTo().performClick()
        compose.onNodeWithTag("event-type-name").performTextInput("LBRP")
        compose.onNodeWithText("Save name").performClick()
        waitForText("LBRP")
        compose.onNodeWithText("Back").performScrollTo().performClick()
        val added = runBlocking { repository.observeEventTypes().first().single { !it.archived } }
        val key = "capture-event-${added.id}"
        waitForTag(key)
        clickTag(key)
        waitForTag("undo-event")
        assertEquals(added.id, runBlocking { repository.observeEvents(today).first().single().eventTypeId })
    }

    @Test
    fun dedicatedCaptureLogsEventAndStaysOpenUntilCheckInIsSaved() {
        val pulseClock = PulseClock(clock) { ZoneOffset.UTC }
        val model = CaptureViewModel(
            saver = CheckInSaver(repository::saveCheckIn),
            closeOnSave = true,
            repository = repository,
        )
        val completion = java.util.concurrent.atomic.AtomicReference<Boolean>()
        compose.setContent { DedicatedCapture(pulseClock, model, repository, completion::set) }

        waitForTag(mealKey)
        waitForContentDescription("Mood, 4 of 5, Good")
        clickTag(mealKey)
        waitForTag("undo-event")
        assertNull(completion.get())
        compose.onNodeWithTag("capture-save").assertIsNotEnabled()
        compose.onNodeWithText("Daily records").assertDoesNotExist()
        compose.onNodeWithContentDescription("Mood, 4 of 5, Good").performScrollTo().performClick()
        clickTag("capture-save")
        compose.waitUntil(timeoutMillis = 5_000) { completion.get() == true }
        assertEquals(mealId, runBlocking { repository.observeEvents(today).first().single().eventTypeId })
    }

    @Test
    fun repeatedRetryWhileLogIsInFlightSchedulesAndCommitsOneEvent() {
        val meal = runBlocking { repository.observeEventTypes().first().single { it.id == mealId } }
        val writeAttempts = AtomicInteger()
        val finishRetry = CompletableDeferred<Unit>()
        val model = CaptureViewModel(
            saver = CheckInSaver(repository::saveCheckIn),
            repository = repository,
            eventWriter = { id ->
                if (writeAttempts.incrementAndGet() == 1) error("First event write failed")
                finishRetry.await()
                repository.logEvent(id)
            },
        )
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        try {
            instrumentation.runOnMainSync { model.logEvent(meal) }
            compose.waitUntil(timeoutMillis = 5_000) { model.uiState.value.eventFailure is EventFailure.Log }
            val failure = checkNotNull(model.uiState.value.eventFailure)

            instrumentation.runOnMainSync {
                model.retryEventFailure(failure)
                model.retryEventFailure(failure)
            }
            assertEquals(1, model.uiState.value.pendingEventWrites)
            assertTrue(runBlocking { repository.observeEvents(today).first().isEmpty() })

            finishRetry.complete(Unit)
            compose.waitUntil(timeoutMillis = 5_000) { model.uiState.value.pendingEventWrites == 0 }
            assertEquals(2, writeAttempts.get())
            assertNull(model.uiState.value.eventFailure)
            assertEquals(mealId, runBlocking { repository.observeEvents(today).first().single().eventTypeId })
        } finally {
            finishRetry.cancel()
        }
    }

    private fun launchToday() {
        val pulseClock = PulseClock(clock) { ZoneOffset.UTC }
        compose.setContent {
            PulseTheme { PulseNav(repository, pulseClock) }
        }
    }

    private fun clickTag(tag: String) {
        compose.onNodeWithTag(tag).performScrollTo().performClick()
    }

    private fun waitForTag(tag: String) {
        compose.waitUntil(timeoutMillis = 5_000) {
            compose.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun waitForText(text: String) {
        compose.waitUntil(timeoutMillis = 5_000) {
            compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun waitForContentDescription(description: String) {
        compose.waitUntil(timeoutMillis = 5_000) {
            compose.onAllNodesWithContentDescription(description).fetchSemanticsNodes().isNotEmpty()
        }
    }
}
