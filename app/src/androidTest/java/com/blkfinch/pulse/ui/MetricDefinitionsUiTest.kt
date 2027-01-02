package com.blkfinch.pulse.ui

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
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
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.blkfinch.pulse.DedicatedCapture
import com.blkfinch.pulse.R
import com.blkfinch.pulse.data.PulseDatabase
import com.blkfinch.pulse.data.MetricDefinitionUpdateResult
import com.blkfinch.pulse.data.PulseRepository
import com.blkfinch.pulse.domain.DefaultMetricCatalog
import com.blkfinch.pulse.domain.Metric
import com.blkfinch.pulse.domain.MetricDefinition
import com.blkfinch.pulse.domain.definitionFor
import com.blkfinch.pulse.time.PulseClock
import com.blkfinch.pulse.ui.capture.CaptureScreen
import com.blkfinch.pulse.ui.capture.CaptureUiState
import com.blkfinch.pulse.ui.capture.CaptureViewModel
import com.blkfinch.pulse.ui.capture.CheckInSaver
import com.blkfinch.pulse.ui.theme.PulseTheme
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.UUID
import java.util.concurrent.atomic.AtomicReference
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
class MetricDefinitionsUiTest {
    @get:Rule
    val compose = createComposeRule()

    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val databaseName = "test-metric-ui-${UUID.randomUUID()}.db"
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
    fun todayColdStartShowsDefaultLabelsAndDescriptors() {
        launchToday()

        waitForText("Mood")
        waitForText("Energy")
        waitForText("Libido")
        waitForContentDescription("Mood, 4 of 5, Good")
        waitForContentDescription("Energy, 4 of 5, High")
        waitForContentDescription("Libido, 4 of 5, High")
        compose.onNodeWithContentDescription("Mood, no data, 0 samples").assertExists()
        compose.onNodeWithContentDescription("Energy, no data, 0 samples").assertExists()
        compose.onNodeWithContentDescription("Libido, no data, 0 samples").assertExists()
    }

    @Test
    fun definitionEditUpdatesTodayLabelsWithin500msWithoutRefresh() {
        launchToday()
        waitForContentDescription("Libido, 4 of 5, High")

        updateDefinition(
            metric = Metric.LIBIDO,
            name = "Intimate",
            descriptors = listOf("Absent", "Low", "Moderate", "Passionate", "Very high"),
        )

        compose.waitUntil(timeoutMillis = 500) {
            compose.onAllNodesWithText("Intimate").fetchSemanticsNodes().isNotEmpty()
        }
        waitForContentDescription("Intimate, 4 of 5, Passionate")
        compose.onNodeWithContentDescription("Libido, 4 of 5, High").assertDoesNotExist()

        // A second rapid edit replaces the labels again without a manual refresh.
        updateDefinition(
            metric = Metric.LIBIDO,
            name = "Passionate",
            descriptors = listOf("Absent", "Low", "Moderate", "High", "Intense"),
        )
        compose.waitUntil(timeoutMillis = 500) {
            compose.onAllNodesWithText("Passionate").fetchSemanticsNodes().isNotEmpty()
        }
        waitForContentDescription("Passionate, 5 of 5, Intense")
    }

    @Test
    fun seededPainFlowsThroughCaptureTodayHistoryRecordsAndEdit() {
        updateDefinition(
            metric = Metric.LIBIDO,
            name = "Pain",
            descriptors = listOf("None", "Mild", "Moderate", "Severe", "Extreme"),
        )
        launchToday()

        waitForContentDescription("Pain, 4 of 5, Severe")
        waitForText("Pain")
        compose.onNodeWithContentDescription("Mood, 2 of 5, Low").performScrollTo().performClick()
        compose.onNodeWithContentDescription("Pain, 4 of 5, Severe").performScrollTo().performClick()
        compose.onNodeWithText(context.getString(R.string.save_check_in)).performScrollTo().performClick()

        waitForText("1 check-in")
        val saved = runBlocking { repository.observeCheckIns(today).first().single() }
        assertEquals(2, saved.mood)
        assertNull(saved.energy)
        assertEquals(4, saved.libido)

        compose.onNodeWithText("1 check-in").performClick()
        waitForText("Mood 2 · Pain 4")

        compose.onNodeWithText("Daily records").performScrollTo().performClick()
        compose.waitUntil(timeoutMillis = 5_000) {
            compose.onAllNodesWithTag("inspect-screen").fetchSemanticsNodes().isNotEmpty()
        }
        waitForText("Mood 2 · Low · Energy — · Pain 4 · Severe")
        compose.onNodeWithTag("inspect-checkin-${saved.id}-edit").performScrollTo().performClick()
        waitForText("Pain: 4 · Severe")
        compose.onNodeWithTag("inspect-libido-5").performScrollTo().performClick()
        compose.onNodeWithTag("inspect-libido-5").assertIsSelected()
        compose.onNodeWithTag("inspect-save-edit").performClick()
        waitForText("Record updated")

        runBlocking {
            val updated = repository.observeCheckIns(today).first().single()
            assertEquals(2, updated.mood)
            assertNull(updated.energy)
            assertEquals(5, updated.libido)
        }
    }

    @Test
    fun definitionEditPreservesUnsavedDraftAndUpdatesLabels() {
        launchToday()
        waitForContentDescription("Mood, 4 of 5, Good")
        compose.onNodeWithContentDescription("Mood, 4 of 5, Good").performScrollTo().performClick()
        compose.onNodeWithContentDescription("Mood, 4 of 5, Good, selected").assertIsSelected()

        updateDefinition(
            metric = Metric.ENERGY,
            name = "Focus",
            descriptors = listOf("Foggy", "Low", "Moderate", "Sharp", "Very high"),
        )

        waitForContentDescription("Focus, 4 of 5, Sharp")
        compose.onNodeWithContentDescription("Mood, 4 of 5, Good, selected").assertIsSelected()
        compose.onNodeWithText(context.getString(R.string.save_check_in)).performScrollTo().performClick()
        waitForText("1 check-in")
        runBlocking {
            val saved = repository.observeCheckIns(today).first().single()
            assertEquals(4, saved.mood)
            assertNull(saved.energy)
            assertNull(saved.libido)
        }
    }

    @Test
    fun dedicatedCaptureUsesSeededPainAndReturnsToCaller() {
        updateDefinition(
            metric = Metric.LIBIDO,
            name = "Pain",
            descriptors = listOf("None", "Mild", "Moderate", "Severe", "Extreme"),
        )
        val pulseClock = PulseClock(clock) { chicago }
        val model = CaptureViewModel(
            saver = CheckInSaver(repository::saveCheckIn),
            closeOnSave = true,
            repository = repository,
        )
        val completion = AtomicReference<Boolean?>()
        compose.setContent {
            DedicatedCapture(pulseClock, model) { saved -> completion.set(saved) }
        }

        waitForContentDescription("Pain, 4 of 5, Severe")
        compose.onNodeWithText(context.getString(R.string.daily_averages_label), ignoreCase = true)
            .assertDoesNotExist()
        compose.onNodeWithContentDescription("Mood, 3 of 5, Neutral").performScrollTo().performClick()
        compose.onNodeWithContentDescription("Pain, 4 of 5, Severe").performScrollTo().performClick()
        compose.onNodeWithTag("capture-save").performScrollTo().performClick()

        compose.waitUntil(timeoutMillis = 5_000) { completion.get() == true }
        runBlocking {
            val saved = repository.observeCheckIns(today).first().single()
            assertEquals(3, saved.mood)
            assertNull(saved.energy)
            assertEquals(4, saved.libido)
        }
    }

    @Test
    fun longLabelsAtLargeFontScaleRemainDisplayedOnNarrowViewport() {
        val longDefinitions = listOf(
            MetricDefinition(
                metric = Metric.MOOD,
                name = "Maximum Name 16",
                descriptors = listOf(
                    "Descriptor one at max length 32",
                    "Descriptor two at max length 32",
                    "Descriptor three at max length 32",
                    "Descriptor four at max length 32",
                    "Descriptor five at max length 32",
                ),
            ),
            MetricDefinition(
                metric = Metric.ENERGY,
                name = "Energy Long Name",
                descriptors = DefaultMetricCatalog.forMetric(Metric.ENERGY).descriptors,
            ),
            MetricDefinition(
                metric = Metric.LIBIDO,
                name = "Libido Long Name",
                descriptors = DefaultMetricCatalog.forMetric(Metric.LIBIDO).descriptors,
            ),
        )
        val state = CaptureUiState(metricDefinitions = longDefinitions)
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(density.density, fontScale = 2f),
            ) {
                Box(modifier = Modifier.width(320.dp)) {
                    PulseTheme {
                        CaptureScreen(
                            date = today,
                            currentTime = LocalTime.of(11, 42),
                            state = state,
                            onToggleRating = { _, _ -> },
                            onClearRating = {},
                            onSave = {},
                            onClose = {},
                        )
                    }
                }
            }
        }

        compose.onNodeWithText("Maximum Name 16").assertExists()
        compose.onNodeWithText("Energy Long Name").assertExists()
        compose.onNodeWithText("Libido Long Name").assertExists()
        compose.onNodeWithTag("capture-save").assertExists()
    }

    private fun launchToday() {
        val pulseClock = PulseClock(clock) { chicago }
        compose.setContent {
            PulseTheme { PulseNav(repository, pulseClock) }
        }
    }

    private fun updateDefinition(
        metric: Metric,
        name: String,
        descriptors: List<String>,
    ) {
        runBlocking {
            val current = repository.observeMetricDefinitions().first().definitionFor(metric)
                ?: error("Missing definition for $metric")
            val first = repository.updateMetricDefinition(metric, current, name, descriptors)
            val result = if (first is MetricDefinitionUpdateResult.ConfirmationRequired) {
                repository.updateMetricDefinition(
                    metric = metric,
                    expectedCurrent = current,
                    name = name,
                    descriptors = descriptors,
                    confirmation = first.confirmation,
                )
            } else {
                first
            }
            assertTrue(
                "Expected definition update, got $result",
                result is MetricDefinitionUpdateResult.Updated ||
                    result is MetricDefinitionUpdateResult.Unchanged,
            )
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
