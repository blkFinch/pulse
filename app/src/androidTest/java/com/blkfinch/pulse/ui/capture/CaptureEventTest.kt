package com.blkfinch.pulse.ui.capture

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.junit4.createAndroidComposeRule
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
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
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
    val compose = createAndroidComposeRule<ComponentActivity>()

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
    fun saveAndEventKeysKeepCompactSpacingAndStableBoundsAcrossFeedback() {
        launchToday()
        waitForTag(mealKey)
        val density = context.resources.displayMetrics.density
        val minTouch = 48f * density
        val save = boundsOf("capture-save")
        compose.onNodeWithTag(mealKey).performScrollTo()
        compose.waitForIdle()
        val key = boundsOf(mealKey)
        assertTrue("Save target height ${save.height}", save.height >= minTouch - 0.5f)
        assertTrue("Event key target height ${key.height}", key.height >= minTouch - 0.5f)
        assertTrue(
            "Save to event key gap should be compact: ${(key.top - save.bottom) / density}dp",
            key.top - save.bottom <= 88f * density,
        )
        val before = boundsOf(mealKey)
        compose.onNodeWithTag(mealKey).performClick()
        waitForTag("undo-event")
        val undo = boundsOf("undo-event")
        assertTrue("Undo target height ${undo.height}", undo.height >= minTouch - 0.5f)
        assertBoundsEqual("Event keys should not move when feedback appears", before, boundsOf(mealKey))
        compose.onNodeWithTag("undo-event").performClick()
        compose.waitUntil(timeoutMillis = 5_000) {
            compose.onAllNodesWithTag("undo-event").fetchSemanticsNodes().isEmpty()
        }
        assertBoundsEqual("Event keys should not move when feedback expires", before, boundsOf(mealKey))
    }

    @Test
    fun narrowLargeTextFeedbackKeepsUndoReadableAndInsideViewport() {
        val pulseClock = PulseClock(clock) { ZoneOffset.UTC }
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(density.density, fontScale = 2f),
            ) {
                Box(modifier = Modifier.width(320.dp)) {
                    PulseTheme { PulseNav(repository, pulseClock) }
                }
            }
        }
        waitForTag(mealKey)
        val density = context.resources.displayMetrics.density
        val minTouch = 48f * density
        compose.onNodeWithTag(mealKey).performScrollTo()
        compose.waitForIdle()
        val before = boundsOf(mealKey)
        compose.onNodeWithTag(mealKey).performClick()
        waitForTag("undo-event")
        val undo = boundsOf("undo-event")
        assertTrue("Undo target height ${undo.height}", undo.height >= minTouch - 0.5f)
        assertTrue("Undo target width ${undo.width}", undo.width >= minTouch - 0.5f)
        assertTrue(
            "Undo should stay inside the 320dp viewport",
            undo.left >= 0f && undo.right <= 320f * density + 1f,
        )
        val key = boundsOf(mealKey)
        assertTrue("Event key target height ${key.height}", key.height >= minTouch - 0.5f)
        assertBoundsEqual(
            "Event keys should not move when wrapped feedback appears",
            before,
            key,
            verticalTolerancePx = 4f * density,
        )
    }

    @Test
    fun twoTapsAllowExactUndoAndKeepPartialRatingDraft() {
        launchToday()
        waitForTag(mealKey)
        compose.onNodeWithText("Manage").assertDoesNotExist()
        compose.onNodeWithText("Add event type").assertDoesNotExist()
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
        assertTrue(runBlocking { repository.observeCheckIns(today).first().isEmpty() })

        compose.onNodeWithText("Daily records").performScrollTo().performClick()
        waitForTag("inspect-screen")
        val row = "inspect-event-${event.id}"
        waitForTag(row)
        clickTag("$row-edit")
        compose.onNodeWithTag("inspect-edit-date").performTextReplacement(today.plusDays(1).toString())
        compose.onNodeWithTag("inspect-save-edit").performClick()
        waitForTag("inspect-empty")
        clickTag("inspect-next-day")
        waitForTag(row)
        clickTag("$row-delete")
        compose.onNodeWithText("Cancel").performClick()
        waitForTag(row)
        clickTag("$row-delete")
        compose.onNodeWithTag("inspect-confirm-delete").performClick()
        waitForTag("inspect-empty")
        clickTag("inspect-back")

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
        waitForTag("inspect-screen")
        val firstRow = "inspect-event-${first.id}"
        waitForTag(firstRow)
        clickTag("$firstRow-edit")
        compose.onNodeWithTag("inspect-edit-time").performTextReplacement("10:42:00.000")
        compose.onNodeWithTag("inspect-save-edit").performClick()
        waitForTag("inspect-feedback")
        clickTag("inspect-back")

        waitForText("Meal logged · 11:43")
        compose.onNodeWithContentDescription("Mood, 4 of 5, Good, selected").assertIsSelected()
        runBlocking {
            assertEquals(10, repository.observeEvents(today).first().single { it.id == first.id }.observation.localTime.hour)
        }

        compose.onNodeWithText("Daily records").performScrollTo().performClick()
        waitForTag("inspect-screen")
        val secondRow = "inspect-event-${second.id}"
        waitForTag(secondRow)
        clickTag("$secondRow-edit")
        compose.onNodeWithTag("inspect-edit-date").performTextReplacement(today.plusDays(1).toString())
        compose.onNodeWithTag("inspect-save-edit").performClick()
        waitForTag("inspect-feedback")
        clickTag("inspect-back")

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
        waitForTag("inspect-screen")
        val row = "inspect-event-${event.id}"
        waitForTag(row)
        clickTag("$row-delete")
        compose.onNodeWithTag("inspect-confirm-delete").performClick()
        waitForTag("inspect-empty")
        clickTag("inspect-back")

        compose.onNodeWithText("Meal logged · 11:42").assertDoesNotExist()
        compose.onNodeWithTag("undo-event").assertDoesNotExist()
        assertTrue(runBlocking { repository.observeEvents(today).first().isEmpty() })
    }

    @Test
    fun matchingEventMutationClearsFailedUndoRetryButUnrelatedEditDoesNot() {
        val meal = runBlocking { repository.observeEventTypes().first().single { it.id == mealId } }
        val model = CaptureViewModel(
            saver = CheckInSaver(repository::saveCheckIn),
            eventDeleter = { error("Simulated failed undo") },
            repository = repository,
        )
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.runOnMainSync { model.logEvent(meal) }
        compose.waitUntil(timeoutMillis = 5_000) { model.uiState.value.loggedEvent != null }
        val logged = checkNotNull(model.uiState.value.loggedEvent)
        instrumentation.runOnMainSync { model.undoEvent(logged) }
        compose.waitUntil(timeoutMillis = 5_000) { model.uiState.value.eventFailure is EventFailure.Undo }
        val failure = model.uiState.value.eventFailure as EventFailure.Undo
        assertEquals(logged.id, failure.event.id)

        instrumentation.runOnMainSync { model.onEventMutationSucceeded("unrelated-event") }
        assertEquals(failure, model.uiState.value.eventFailure)

        instrumentation.runOnMainSync { model.onEventMutationSucceeded(logged.id) }
        assertNull(model.uiState.value.eventFailure)
        assertNull(model.uiState.value.loggedEvent)
    }

    @Test
    fun settingsEventTypesBackPathsReturnToSettingsAndOriginalTabWithDraft() {
        launchToday()
        waitForTag(mealKey)
        waitForContentDescription("Mood, 4 of 5, Good")
        compose.onNodeWithContentDescription("Mood, 4 of 5, Good").performScrollTo().performClick()
        clickTag("year-tab")
        clickTag("settings-action")
        waitForTag("settings-metrics")
        waitForTag("settings-event-types")

        // System Back from management returns to Settings, not the main screen.
        clickTag("settings-event-types")
        waitForText("Event types")
        compose.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        waitForTag("settings-metrics")
        compose.onNodeWithText("Event types").assertDoesNotExist()

        // Visible Back from management returns to Settings, then Back returns to the original tab.
        clickTag("settings-event-types")
        waitForText("Event types")
        compose.onNodeWithText("Back").performScrollTo().performClick()
        waitForTag("settings-metrics")
        compose.onNodeWithText("Back").performScrollTo().performClick()
        waitForTag("year-tab")
        compose.onNodeWithTag("year-tab").assertIsSelected()
        clickTag("today-tab")
        waitForContentDescription("Mood, 4 of 5, Good, selected")
        compose.onNodeWithContentDescription("Mood, 4 of 5, Good, selected").assertIsSelected()
    }

    @Test
    fun manageRemainsAvailableWithEveryDefaultArchived() {
        val meal = DefaultEventTypes.definitions.first()
        val mealId = meal.first
        val originalMealEvent = runBlocking { repository.logEvent(mealId) }
        runBlocking {
            for ((id, _) in DefaultEventTypes.definitions) repository.setEventTypeArchived(id, true)
        }
        launchToday()
        waitForText("No active event types. Manage them in Settings → Event types.")
        compose.onNodeWithText("Manage").assertDoesNotExist()
        compose.onNodeWithText("Add event type").assertDoesNotExist()

        clickTag("settings-action")
        waitForTag("settings-event-types")
        clickTag("settings-event-types")
        waitForText("No active event types")

        compose.onNodeWithText("Add event type").performScrollTo().performClick()
        waitForTag("event-type-name")
        compose.onNodeWithTag("event-type-name").performTextInput("LBRP")
        compose.onNodeWithText("Save name").performClick()
        waitForNoTag("event-type-name")
        waitForText("LBRP")
        val created = runBlocking {
            repository.observeEventTypes().first().single { it.displayName == "LBRP" }
        }

        // Duplicate active names are rejected inline.
        compose.onNodeWithText("Add event type").performScrollTo().performClick()
        waitForTag("event-type-name")
        compose.onNodeWithTag("event-type-name").performTextInput(" lbrp ")
        compose.onNodeWithText("Save name").performClick()
        waitForText("An active event type already uses that name.")
        compose.onNodeWithText("Cancel").performClick()
        waitForNoTag("event-type-name")
        assertEquals("LBRP", runBlocking {
            repository.observeEventTypes().first().single { it.id == created.id }.displayName
        })

        // Rename keeps the ID.
        rowAction(created.id, "Rename").performScrollTo().performClick()
        waitForTag("event-type-name")
        compose.onNodeWithTag("event-type-name").performTextReplacement("LBRP practice")
        compose.onNodeWithText("Save name").performClick()
        waitForNoTag("event-type-name")
        waitForText("LBRP practice")
        val renamed = runBlocking {
            repository.observeEventTypes().first().single { it.id == created.id }
        }
        assertEquals("LBRP practice", renamed.displayName)

        // Return to capture and log the custom type with ratings empty.
        compose.onNodeWithText("Back").performScrollTo().performClick()
        waitForTag("settings-metrics")
        compose.onNodeWithText("Back").performScrollTo().performClick()
        val lbrpKey = "capture-event-${created.id}"
        waitForTag(lbrpKey)
        clickTag(lbrpKey)
        waitForText("LBRP practice logged · 11:42")
        val lbrpEvent = runBlocking {
            repository.observeEvents(today).first().single { it.eventTypeId == created.id }
        }
        assertEquals(created.id, lbrpEvent.eventTypeId)
        assertTrue(runBlocking { repository.observeCheckIns(today).first().isEmpty() })

        // Reactivate an archived default through Settings management.
        clickTag("settings-action")
        waitForTag("settings-event-types")
        clickTag("settings-event-types")
        waitForTag("event-type-${created.id}")
        rowAction(mealId, "Reactivate").performScrollTo().performClick()
        waitForRepo { repository.observeEventTypes().first().single { it.id == mealId }.archived.not() }
        waitForRowAction(created.id, "Move up")
        val reactivated = runBlocking {
            repository.observeEventTypes().first().single { it.id == mealId }
        }
        assertEquals(mealId, reactivated.id)
        assertEquals(meal.second, reactivated.displayName)

        // Reorder active types and verify stable user order.
        rowAction(created.id, "Move up").performScrollTo().performClick()
        waitForRepo {
            repository.observeEventTypes().first()
                .filterNot { it.archived }
                .map { it.id } == listOf(created.id, mealId)
        }
        waitForRowAction(created.id, "Move down")

        compose.onNodeWithText("Back").performScrollTo().performClick()
        waitForTag("settings-metrics")
        compose.onNodeWithText("Back").performScrollTo().performClick()
        waitForTag(mealKey)
        waitForTag(lbrpKey)
        compose.waitUntil(timeoutMillis = 5_000) {
            val lbrpPosition = compose.onNodeWithTag(lbrpKey).fetchSemanticsNode().positionInRoot
            val mealPosition = compose.onNodeWithTag(mealKey).fetchSemanticsNode().positionInRoot
            lbrpPosition.y < mealPosition.y ||
                (lbrpPosition.y == mealPosition.y && lbrpPosition.x < mealPosition.x)
        }

        // Archive the custom type via Settings; its ID and history remain.
        clickTag("settings-action")
        waitForTag("settings-event-types")
        clickTag("settings-event-types")
        waitForTag("event-type-${created.id}")
        rowAction(created.id, "Archive").performScrollTo().performClick()
        waitForRepo { repository.observeEventTypes().first().single { it.id == created.id }.archived }
        val archived = runBlocking {
            repository.observeEventTypes().first().single { it.id == created.id }
        }
        assertTrue(archived.archived)
        assertEquals("LBRP practice", archived.displayName)
        runBlocking {
            val types = repository.observeEventTypes().first()
            assertEquals(listOf(mealId), types.filterNot { it.archived }.map { it.id })
            val events = repository.observeEvents(today).first()
            assertEquals(setOf(originalMealEvent.id, lbrpEvent.id), events.map { it.id }.toSet())
            assertEquals(mealId, events.single { it.id == originalMealEvent.id }.eventTypeId)
            assertEquals(created.id, events.single { it.id == lbrpEvent.id }.eventTypeId)
        }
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
        compose.setContent { DedicatedCapture(pulseClock, model, completion::set) }

        waitForTag(mealKey)
        compose.onNodeWithText("Manage").assertDoesNotExist()
        compose.onNodeWithText("Add event type").assertDoesNotExist()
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

    private fun boundsOf(tag: String): Rect {
        val node = compose.onNodeWithTag(tag).fetchSemanticsNode()
        val x = node.positionInRoot.x
        val y = node.positionInRoot.y
        return Rect(x, y, x + node.size.width, y + node.size.height)
    }

    private fun assertBoundsEqual(
        message: String,
        expected: Rect,
        actual: Rect,
        verticalTolerancePx: Float = 0.5f,
    ) {
        assertEquals("$message: left", expected.left, actual.left, 0.5f)
        assertEquals("$message: top", expected.top, actual.top, verticalTolerancePx)
        assertEquals("$message: right", expected.right, actual.right, 0.5f)
        assertEquals("$message: bottom", expected.bottom, actual.bottom, verticalTolerancePx)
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

    private fun rowAction(id: String, label: String) =
        compose.onNode(hasText(label) and hasAnyAncestor(hasTestTag("event-type-$id")))

    private fun waitForRowAction(id: String, label: String) {
        compose.waitUntil(timeoutMillis = 5_000) {
            compose.onAllNodes(
                hasText(label) and hasAnyAncestor(hasTestTag("event-type-$id")) and isEnabled(),
            ).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun waitForRepo(condition: suspend () -> Boolean) {
        compose.waitUntil(timeoutMillis = 5_000) { runBlocking { condition() } }
    }

    private fun waitForNoTag(tag: String) {
        compose.waitUntil(timeoutMillis = 5_000) {
            compose.onAllNodesWithTag(tag).fetchSemanticsNodes().isEmpty()
        }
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
