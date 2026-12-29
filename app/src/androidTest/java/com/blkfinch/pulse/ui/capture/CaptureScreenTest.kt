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
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.blkfinch.pulse.R
import com.blkfinch.pulse.data.DefaultEventTypes
import com.blkfinch.pulse.data.PulseDatabase
import com.blkfinch.pulse.data.PulseRepository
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

        val saveButton = compose.onNodeWithText(context.getString(R.string.save_check_in))
        saveButton.assertIsNotEnabled()

        val moodFour = compose.onNodeWithContentDescription("Mood, 4 of 5, Good")
        moodFour.assertIsNotSelected()
        moodFour.performClick()

        val moodFourSelected = compose.onNodeWithContentDescription("Mood, 4 of 5, Good, selected")
        moodFourSelected.assertIsSelected()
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
    fun manualSaveClearsDraftAndRefreshesToday() {
        val todayViewModel = TodayViewModel(repository, clock) { chicago }
        val captureViewModel = CaptureViewModel(
            saver = CheckInSaver { m, e, l -> repository.saveCheckIn(m, e, l) },
            closeOnSave = false,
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
                )
            }
        }

        compose.onNodeWithText(context.getString(R.string.today_empty)).assertIsDisplayed()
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
        val todayViewModel = TodayViewModel(repository, clock) { chicago }
        val captureViewModel = CaptureViewModel(
            saver = CheckInSaver { m, e, l -> repository.saveCheckIn(m, e, l) },
            closeOnSave = false,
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
