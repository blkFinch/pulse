package com.blkfinch.pulse.ui.capture

import android.app.Activity
import android.content.Intent
import androidx.activity.compose.setContent
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.blkfinch.pulse.CaptureActivity
import com.blkfinch.pulse.DedicatedCapture
import com.blkfinch.pulse.PulseApplication
import com.blkfinch.pulse.R
import com.blkfinch.pulse.data.DefaultEventTypes
import com.blkfinch.pulse.data.PulseDatabase
import com.blkfinch.pulse.data.PulseRepository
import com.blkfinch.pulse.time.PulseClock
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CaptureActivityEntryTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    private fun waitForContentDescription(description: String) {
        compose.waitUntil(timeoutMillis = 5_000) {
            compose.onAllNodesWithContentDescription(description).fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test
    fun dedicatedCaptureWaitsForFailedEventRetryAfterSavingCheckIn() {
        val app = ApplicationProvider.getApplicationContext<PulseApplication>()
        val clock = Clock.fixed(Instant.parse("2026-03-10T11:42:00Z"), ZoneOffset.UTC)
        val today = LocalDate.of(2026, 3, 10)
        val databaseName = "test-dedicated-capture-${UUID.randomUUID()}.db"
        val database = PulseDatabase.open(app, databaseName, clock)
        val repository = PulseRepository(database, clock) { ZoneOffset.UTC }
        val failFirstWrite = CompletableDeferred<Unit>()
        val retryStarted = CompletableDeferred<Unit>()
        val finishRetry = CompletableDeferred<Unit>()
        val retryCommitted = CompletableDeferred<Unit>()
        val committedAtClose = AtomicBoolean()
        var firstWrite = true
        val model = CaptureViewModel(
            saver = CheckInSaver(repository::saveCheckIn),
            closeOnSave = true,
            repository = repository,
            eventWriter = { id ->
                if (firstWrite) {
                    firstWrite = false
                    failFirstWrite.await()
                    error("First event write failed")
                }
                retryStarted.complete(Unit)
                finishRetry.await()
                repository.logEvent(id).also { retryCommitted.complete(Unit) }
            },
        )
        val clockState = PulseClock(clock) { ZoneOffset.UTC }
        val mealId = DefaultEventTypes.definitions.first().first
        val mealKey = "capture-event-$mealId"
        try {
            val intent = Intent(app, CaptureActivity::class.java)
            ActivityScenario.launchActivityForResult<CaptureActivity>(intent).use { scenario ->
                scenario.onActivity { activity ->
                    activity.setContent {
                        DedicatedCapture(clockState, model, repository) { saved ->
                            committedAtClose.set(retryCommitted.isCompleted)
                            activity.setResult(if (saved) Activity.RESULT_OK else Activity.RESULT_CANCELED)
                            activity.finish()
                        }
                    }
                }
                compose.waitUntil(timeoutMillis = 5_000) {
                    compose.onAllNodesWithTag(mealKey).fetchSemanticsNodes().isNotEmpty()
                }
                waitForContentDescription("Mood, 4 of 5, Good")
                val mood = compose.onNodeWithContentDescription("Mood, 4 of 5, Good")
                val save = compose.onNodeWithTag("capture-save")
                mood.performScrollTo().performClick()
                compose.onNodeWithTag(mealKey).performScrollTo().performClick()
                compose.waitUntil(timeoutMillis = 5_000) { model.uiState.value.pendingEventWrites == 1 }
                save.performScrollTo().performClick()
                compose.waitUntil(timeoutMillis = 5_000) { model.uiState.value.shouldClose }
                assertEquals(1, model.uiState.value.pendingEventWrites)
                val checkIn = runBlocking { repository.observeCheckIns(today).first().single() }
                assertEquals(4, checkIn.mood)

                failFirstWrite.complete(Unit)
                compose.waitUntil(timeoutMillis = 5_000) { model.uiState.value.pendingEventWrites == 0 }
                compose.onNodeWithText("Could not log Meal.").assertExists()
                assertEquals(Lifecycle.State.RESUMED, scenario.state)
                mood.assertIsNotEnabled()
                save.assertIsNotEnabled()
                compose.onNodeWithText("Dismiss").assertIsEnabled()
                compose.onNodeWithText("Retry").performScrollTo().assertIsEnabled().performClick()

                compose.waitUntil(timeoutMillis = 5_000) { retryStarted.isCompleted }
                assertEquals(Lifecycle.State.RESUMED, scenario.state)
                assertTrue(runBlocking { repository.observeEvents(today).first().isEmpty() })
                finishRetry.complete(Unit)
                compose.waitUntil(timeoutMillis = 5_000) { scenario.state == Lifecycle.State.DESTROYED }
                assertEquals(Activity.RESULT_OK, scenario.result.resultCode)
                assertTrue(committedAtClose.get())
                runBlocking {
                    assertEquals(listOf(checkIn), repository.observeCheckIns(today).first())
                    assertEquals(mealId, repository.observeEvents(today).first().single().eventTypeId)
                }
            }
        } finally {
            failFirstWrite.cancel()
            finishRetry.cancel()
            database.close()
            app.deleteDatabase(databaseName)
        }
    }

    @Test
    fun dedicatedCaptureWaitsForOneUndoRetryAfterSavingCheckIn() {
        val app = ApplicationProvider.getApplicationContext<PulseApplication>()
        val clock = Clock.fixed(Instant.parse("2026-03-10T11:42:00Z"), ZoneOffset.UTC)
        val today = LocalDate.of(2026, 3, 10)
        val databaseName = "test-dedicated-undo-${UUID.randomUUID()}.db"
        val database = PulseDatabase.open(app, databaseName, clock)
        val repository = PulseRepository(database, clock) { ZoneOffset.UTC }
        val failFirstDelete = CompletableDeferred<Unit>()
        val finishRetry = CompletableDeferred<Unit>()
        val retryCommitted = CompletableDeferred<Unit>()
        val committedAtClose = AtomicBoolean()
        val deleteAttempts = AtomicInteger()
        val model = CaptureViewModel(
            saver = CheckInSaver(repository::saveCheckIn),
            closeOnSave = true,
            repository = repository,
            eventDeleter = { id ->
                if (deleteAttempts.incrementAndGet() == 1) {
                    failFirstDelete.await()
                    error("First event deletion failed")
                }
                finishRetry.await()
                repository.deleteEvent(id)
                retryCommitted.complete(Unit)
            },
        )
        val clockState = PulseClock(clock) { ZoneOffset.UTC }
        val mealKey = "capture-event-${DefaultEventTypes.definitions.first().first}"
        try {
            val intent = Intent(app, CaptureActivity::class.java)
            ActivityScenario.launchActivityForResult<CaptureActivity>(intent).use { scenario ->
                scenario.onActivity { activity ->
                    activity.setContent {
                        DedicatedCapture(clockState, model, repository) { saved ->
                            committedAtClose.set(retryCommitted.isCompleted)
                            activity.setResult(if (saved) Activity.RESULT_OK else Activity.RESULT_CANCELED)
                            activity.finish()
                        }
                    }
                }
                compose.waitUntil(timeoutMillis = 5_000) {
                    compose.onAllNodesWithTag(mealKey).fetchSemanticsNodes().isNotEmpty()
                }
                waitForContentDescription("Mood, 4 of 5, Good")
                val mood = compose.onNodeWithContentDescription("Mood, 4 of 5, Good")
                val save = compose.onNodeWithTag("capture-save")
                mood.performScrollTo().performClick()
                compose.onNodeWithTag(mealKey).performScrollTo().performClick()
                compose.waitUntil(timeoutMillis = 5_000) { model.uiState.value.loggedEvent != null }
                val event = runBlocking { repository.observeEvents(today).first().single() }
                compose.onNodeWithTag("undo-event").performScrollTo().performClick()
                compose.waitUntil(timeoutMillis = 5_000) { deleteAttempts.get() == 1 }
                save.performScrollTo().performClick()
                compose.waitUntil(timeoutMillis = 5_000) { model.uiState.value.shouldClose }
                assertTrue(model.uiState.value.undoInProgress)
                assertEquals(Lifecycle.State.RESUMED, scenario.state)
                val checkIn = runBlocking { repository.observeCheckIns(today).first().single() }
                assertEquals(4, checkIn.mood)

                failFirstDelete.complete(Unit)
                compose.waitUntil(timeoutMillis = 5_000) { !model.uiState.value.undoInProgress }
                compose.onNodeWithText("Could not undo Meal.").assertExists()
                assertEquals(Lifecycle.State.RESUMED, scenario.state)
                compose.onNodeWithText("Dismiss").assertIsEnabled()
                val failure = model.uiState.value.eventFailure as EventFailure.Undo
                assertEquals(event.id, failure.event.id)
                compose.onNodeWithText("Retry").performScrollTo().assertIsEnabled().performClick()
                compose.waitUntil(timeoutMillis = 5_000) { deleteAttempts.get() == 2 }
                // Replay the same Retry callback while the first retry is suspended.
                compose.runOnIdle { model.retryEventFailure(failure) }
                assertEquals(2, deleteAttempts.get())
                assertTrue(model.uiState.value.undoInProgress)
                assertEquals(Lifecycle.State.RESUMED, scenario.state)
                assertEquals(listOf(event), runBlocking { repository.observeEvents(today).first() })

                finishRetry.complete(Unit)
                compose.waitUntil(timeoutMillis = 5_000) { scenario.state == Lifecycle.State.DESTROYED }
                assertEquals(Activity.RESULT_OK, scenario.result.resultCode)
                assertTrue(committedAtClose.get())
                assertEquals(2, deleteAttempts.get())
                runBlocking {
                    assertEquals(listOf(checkIn), repository.observeCheckIns(today).first())
                    assertTrue(repository.observeEvents(today).first().isEmpty())
                }
            }
        } finally {
            failFirstDelete.cancel()
            finishRetry.cancel()
            database.close()
            app.deleteDatabase(databaseName)
        }
    }

    @Test
    fun dedicatedEntrySavesOneRowAndReturnsResultOk() {
        val app = ApplicationProvider.getApplicationContext<PulseApplication>()
        val today = LocalDate.now()
        val beforeIds = runBlocking {
            app.repository.observeCheckIns(today).first().map { it.id }.toSet()
        }
        val intent = Intent(app, CaptureActivity::class.java)
        val scenario = ActivityScenario.launchActivityForResult<CaptureActivity>(intent)
        try {
            compose.onNodeWithText(
                app.getString(R.string.daily_averages_label),
                ignoreCase = true,
            ).assertDoesNotExist()
            compose.onNodeWithText(app.getString(R.string.save_check_in)).assertIsNotEnabled()
            waitForContentDescription("Mood, 4 of 5, Good")

            compose.onNodeWithContentDescription("Mood, 4 of 5, Good").performClick()
            compose.onNodeWithContentDescription("Energy, 2 of 5, Low").performClick()
            compose.onNodeWithContentDescription("Libido, 3 of 5, Moderate").performClick()
            compose.onNodeWithText(app.getString(R.string.save_check_in)).performClick()

            compose.waitUntil(timeoutMillis = 5_000) {
                scenario.state == Lifecycle.State.DESTROYED
            }
            assertEquals(Activity.RESULT_OK, scenario.result.resultCode)

            val inserted = runBlocking {
                app.repository.observeCheckIns(today).first().filterNot { it.id in beforeIds }
            }
            assertEquals(1, inserted.size)
            assertEquals(4, inserted.single().mood)
            assertEquals(2, inserted.single().energy)
            assertEquals(3, inserted.single().libido)
        } finally {
            scenario.close()
            runBlocking {
                app.repository.observeCheckIns(today).first()
                    .filterNot { it.id in beforeIds }
                    .forEach { row ->
                        app.database.openHelper.writableDatabase.execSQL(
                            "DELETE FROM checkins WHERE id = ?",
                            arrayOf<Any>(row.id),
                        )
                    }
            }
        }
    }
}
