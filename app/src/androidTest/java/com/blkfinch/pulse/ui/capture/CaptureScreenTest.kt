package com.blkfinch.pulse.ui.capture

import android.content.Context
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.blkfinch.pulse.DedicatedCapture
import com.blkfinch.pulse.R
import com.blkfinch.pulse.data.DefaultEventTypes
import com.blkfinch.pulse.data.PulseDatabase
import com.blkfinch.pulse.data.PulseRepository
import com.blkfinch.pulse.domain.DefaultMetricCatalog
import com.blkfinch.pulse.domain.Metric
import com.blkfinch.pulse.time.PulseClock
import com.blkfinch.pulse.ui.PulseNav
import com.blkfinch.pulse.ui.theme.PulseTheme
import com.blkfinch.pulse.ui.today.TodayScreen
import com.blkfinch.pulse.ui.today.TodayViewModel
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.UUID
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CaptureScreenTest {
    @get:Rule
    val compose = createComposeRule()

    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val databaseName = "test-capture-${UUID.randomUUID()}.db"
    private val clock = Clock.fixed(Instant.parse("2026-03-10T16:42:00Z"), ZoneOffset.UTC)
    private val chicago = ZoneId.of("America/Chicago")
    private val today = LocalDate.of(2026, 3, 10)
    private lateinit var database: PulseDatabase
    private lateinit var repository: PulseRepository

    @Before
    fun setUp() {
        database = PulseDatabase.open(context, databaseName, clock)
        repository = PulseRepository(database, clock) { chicago }
    }

    @After
    fun tearDown() {
        database.close()
        context.deleteDatabase(databaseName)
    }

    @Test
    fun selectClearAndAccessibilitySemanticsToggleSave() {
        val viewModel = CaptureViewModel(
            saver = CheckInSaver { m, e, l -> runBlocking { repository.saveCheckIn(m, e, l) } },
            closeOnSave = false,
            metricDefinitionsFlow = flowOf(DefaultMetricCatalog.definitions),
        )
        compose.setContent {
            val state by viewModel.uiState.collectAsState()
            PulseTheme {
                CaptureForm(
                    state = state,
                    currentTime = LocalTime.of(11, 42),
                    onToggleRating = viewModel::toggleRating,
                    onClearRating = viewModel::clearRating,
                    onSave = viewModel::save,
                )
            }
        }

        waitForContentDescription("Mood, 4 of 5, Good")
        val rootBounds = compose.onRoot().fetchSemanticsNode().boundsInRoot
        fun ratingBounds(selectedMood: Int? = null) = Metric.entries.map { metric ->
            val definition = DefaultMetricCatalog.forMetric(metric)
            val bounds = (1..5).map { score ->
                val selection = if (metric == Metric.MOOD && score == selectedMood) ", selected" else ""
                val description = "${definition.name}, $score of 5, ${definition.descriptorFor(score)}$selection"
                compose.onNodeWithContentDescription(description).fetchSemanticsNode().boundsInRoot
            }
            assertEquals(rootBounds.left, bounds.first().left, 1f)
            assertEquals(rootBounds.right, bounds.last().right, 1f)
            bounds.zipWithNext().forEach { (left, right) ->
                assertEquals(left.right, right.left, 1f)
            }
            bounds
        }

        fun assertSaveWidth() {
            val bounds = compose.onNodeWithTag("capture-save").fetchSemanticsNode().boundsInRoot
            assertEquals(rootBounds.left, bounds.left, 1f)
            assertEquals(rootBounds.right, bounds.right, 1f)
        }

        val initialBounds = ratingBounds()
        assertSaveWidth()

        val saveButton = compose.onNodeWithText(context.getString(R.string.save_check_in))
        saveButton.assertIsNotEnabled()

        val moodFour = compose.onNodeWithContentDescription("Mood, 4 of 5, Good")
        moodFour.assertIsNotSelected()
        moodFour.performClick()

        val moodFourSelected = compose.onNodeWithContentDescription("Mood, 4 of 5, Good, selected")
        moodFourSelected.assertIsSelected()
        ratingBounds(selectedMood = 4).flatten().zip(initialBounds.flatten()).forEach { (after, before) ->
            assertEquals(before.left, after.left, 1f)
            assertEquals(before.right, after.right, 1f)
            assertEquals(before.top, after.top, 1f)
            assertEquals(before.bottom, after.bottom, 1f)
        }
        assertSaveWidth()
        compose.onNodeWithText("4 · Good").assertIsDisplayed()
        saveButton.assertIsEnabled()

        val customActions = moodFourSelected.fetchSemanticsNode().config.getOrNull(
            SemanticsActions.CustomActions,
        )
        assertTrue(customActions?.any { it.label == "Clear Mood" } == true)

        moodFourSelected.performClick()
        compose.onNodeWithContentDescription("Mood, 4 of 5, Good").assertIsNotSelected()
        saveButton.assertIsNotEnabled()
    }

    @Test
    fun dedicatedCaptureUpdatesSaveTimeWithoutLosingDraft() {
        val source = AdvancingClock(Instant.parse("2026-03-10T15:30:59.900Z"))
        val pulseClock = PulseClock(source) { chicago }
        val viewModel = CaptureViewModel(
            saver = CheckInSaver { _, _, _ -> error("Unexpected save") },
            closeOnSave = true,
            metricDefinitionsFlow = flowOf(DefaultMetricCatalog.definitions),
        )
        compose.setContent {
            DedicatedCapture(pulseClock, viewModel) { error("Unexpected close") }
        }

        selectAndAdvance(source, "10:30", "10:45")
    }

    @Test
    fun todayUpdatesSaveTimeAndSavesRetainedDraftOnceOnNewDay() {
        val source = AdvancingClock(Instant.parse("2026-03-11T04:44:59.900Z"))
        val pulseClock = PulseClock(source) { chicago }
        val records = PulseRepository(database, source) { chicago }
        val previous = runBlocking { records.saveCheckIn(1, null, null) }
        compose.setContent {
            PulseTheme { PulseNav(records, pulseClock) }
        }
        waitForText("Last at 23:44")
        compose.onNodeWithText("Tue, 10 Mar 2026").assertIsDisplayed()
        selectAndAdvance(source, "23:44", "23:59")

        source.advanceMinutes(1)
        waitForText("Wed, 11 Mar 2026")
        compose.onNodeWithText("00:00").assertExists()
        compose.onNodeWithText(context.getString(R.string.today_empty)).assertExists()
        compose.onNodeWithContentDescription("Mood, 4 of 5, Good, selected").assertIsSelected()
        compose.onNodeWithText(context.getString(R.string.save_check_in)).performClick()

        waitForText("Last at 00:00")
        compose.onNodeWithText("4.0").assertIsDisplayed()
        compose.onNodeWithText("1 check-in").performClick()
        compose.onNodeWithText("Mood 4").assertIsDisplayed()
        compose.onNodeWithText("Mood 1").assertDoesNotExist()
        runBlocking {
            assertEquals(previous.id, records.observeCheckIns(today).first().single().id)
            val saved = records.observeCheckIns(today.plusDays(1)).first().single()
            assertEquals(4, saved.mood)
            assertEquals(source.instant(), saved.observation.instant)
        }
    }

    private fun selectAndAdvance(source: AdvancingClock, before: String, after: String) {
        compose.onNodeWithText(before).assertExists()
        waitForContentDescription("Mood, 4 of 5, Good")
        compose.onNodeWithContentDescription("Mood, 4 of 5, Good").performClick()
        source.advanceMinutes(15)
        waitForText(after)
        compose.onNodeWithText(before).assertDoesNotExist()
        compose.onNodeWithContentDescription("Mood, 4 of 5, Good, selected").assertIsSelected()
        compose.onNodeWithText(context.getString(R.string.save_check_in)).assertIsEnabled()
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

    // Stay 100 ms from a boundary so the real lifecycle ticker wakes promptly on each step.
    private class AdvancingClock(@Volatile private var now: Instant) : Clock() {
        override fun getZone(): ZoneId = ZoneOffset.UTC
        override fun withZone(zone: ZoneId): Clock = Clock.fixed(now, zone)
        override fun instant(): Instant = now

        fun advanceMinutes(minutes: Long) {
            now = now.plusSeconds(minutes * 60)
        }
    }

    @Test
    fun manualSaveClearsDraftAndRefreshesToday() {
        val todayViewModel = TodayViewModel(repository, PulseClock(clock) { chicago })
        val captureViewModel = CaptureViewModel(
            saver = CheckInSaver { m, e, l -> repository.saveCheckIn(m, e, l) },
            closeOnSave = false,
            metricDefinitionsFlow = flowOf(DefaultMetricCatalog.definitions),
        )
        compose.setContent {
            val todayState by todayViewModel.uiState.collectAsState()
            val captureState by captureViewModel.uiState.collectAsState()
            PulseTheme {
                TodayScreen(
                    todayState = todayState,
                    captureState = captureState,
                    onToggleHistory = todayViewModel::toggleHistory,
                    onToggleRating = captureViewModel::toggleRating,
                    onClearRating = captureViewModel::clearRating,
                    onSave = captureViewModel::save,
                    onDismissSavedFeedback = captureViewModel::dismissSavedFeedback,
                    onOpenDailyRecords = {},
                )
            }
        }

        compose.onNodeWithText(context.getString(R.string.today_empty)).assertIsDisplayed()
        waitForContentDescription("Mood, 4 of 5, Good")
        compose.onNodeWithContentDescription("Mood, 4 of 5, Good").performClick()
        compose.onNodeWithContentDescription("Energy, 2 of 5, Low").performClick()
        compose.onNodeWithContentDescription("Libido, 3 of 5, Moderate").performClick()
        compose.onNodeWithText(context.getString(R.string.save_check_in)).performClick()

        compose.waitUntil(timeoutMillis = 5_000) {
            compose.onAllNodesWithText("1 check-in").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("4.0").assertIsDisplayed()
        compose.onNodeWithText("2.0").assertIsDisplayed()
        compose.onNodeWithText("3.0").assertIsDisplayed()
        compose.onNodeWithText("1 check-in").assertIsDisplayed()
        compose.onNodeWithText("Last at 11:42").assertIsDisplayed()
        compose.onNodeWithText(context.getString(R.string.save_check_in)).assertIsNotEnabled()

        val rows = runBlocking { repository.observeCheckIns(today).first() }
        assertEquals(1, rows.size)
        assertEquals(4, rows.single().mood)
        assertEquals(2, rows.single().energy)
        assertEquals(3, rows.single().libido)
    }

    @Test
    fun eventOnlyDayKeepsEventHistoryAccessibleWithoutCheckInTime() {
        val eventClock = Clock.fixed(Instant.parse("2026-03-10T13:35:00Z"), ZoneOffset.UTC)
        val eventRepository = PulseRepository(database, eventClock) { chicago }
        runBlocking {
            eventRepository.logEvent(DefaultEventTypes.definitions.first().first)
        }
        val todayViewModel = TodayViewModel(repository, PulseClock(clock) { chicago })
        val captureViewModel = CaptureViewModel(
            saver = CheckInSaver { m, e, l -> repository.saveCheckIn(m, e, l) },
            closeOnSave = false,
            metricDefinitionsFlow = flowOf(DefaultMetricCatalog.definitions),
        )
        compose.setContent {
            val todayState by todayViewModel.uiState.collectAsState()
            val captureState by captureViewModel.uiState.collectAsState()
            PulseTheme {
                TodayScreen(
                    todayState = todayState,
                    captureState = captureState,
                    onToggleHistory = todayViewModel::toggleHistory,
                    onToggleRating = captureViewModel::toggleRating,
                    onClearRating = captureViewModel::clearRating,
                    onSave = captureViewModel::save,
                    onDismissSavedFeedback = captureViewModel::dismissSavedFeedback,
                    onOpenDailyRecords = {},
                )
            }
        }

        val emptyRow = compose.onNodeWithText(context.getString(R.string.today_empty))
        emptyRow.assertIsDisplayed()
        compose.onNodeWithText("Last at", substring = true).assertDoesNotExist()
        emptyRow.performClick()

        compose.onNodeWithText("Meal").assertIsDisplayed()
        compose.onNodeWithText("08:35").assertIsDisplayed()
    }
}
