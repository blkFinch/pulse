package com.blkfinch.pulse.ui.year

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.blkfinch.pulse.data.CheckInEntity
import com.blkfinch.pulse.data.EventEntity
import com.blkfinch.pulse.data.EventTypeEntity
import com.blkfinch.pulse.data.PulseDatabase
import com.blkfinch.pulse.data.PulseRepository
import com.blkfinch.pulse.data.RecordedObservation
import com.blkfinch.pulse.domain.ObservationTime
import com.blkfinch.pulse.time.PulseClock
import com.blkfinch.pulse.ui.PulseNav
import com.blkfinch.pulse.ui.theme.PulseTheme
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class YearInspectTest {
    @get:Rule val compose = createComposeRule()

    private val zone = ZoneId.of("America/Chicago")
    private val now = Instant.parse("2028-03-12T18:00:00Z")
    private val typeId = "00000000-0000-4000-8000-000000000099"
    private lateinit var database: PulseDatabase
    private lateinit var repository: PulseRepository

    @Before
    fun setUp() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        database = PulseDatabase.open(context, "year-inspect-${UUID.randomUUID()}.db", Clock.fixed(now, zone))
        repository = PulseRepository(database, Clock.fixed(now, zone)) { zone }
    }

    @After fun tearDown() = database.close()

    @Test
    fun yearOpensEventAndRatingDaysEditsDeleteAndBackRestoresScroll() {
        seedThreeOccurrenceFixture()
        launch()
        openLbrpYear()

        // Compact is first and marks the same dates with exact spoken counts.
        assertLayoutToggle("Show months", "Compact")
        compose.onNodeWithTag("year-total-days").assertDoesNotExist()
        compose.onNodeWithTag("year-legend-title").assertDoesNotExist()
        waitForContentDescription("March 10, 2028. LBRP. 2 occurrences.")
        compose.onNodeWithContentDescription("March 11, 2028. LBRP. 1 occurrence.").assertExists()
        compose.onNodeWithTag("year-cell-2028-03-10").assertExists()
        compose.onNodeWithTag("year-cell-2028-03-11").assertExists()

        // Enter Months explicitly for the legend and totals.
        compose.onNodeWithTag("year-layout-toggle").performScrollTo().performClick()
        waitForTag("year-grid-months")
        assertLayoutToggle("Compact view", "Months")
        waitForContentDescription("March 10, 2028. LBRP. 2 occurrences.")
        compose.onNodeWithContentDescription("March 11, 2028. LBRP. 1 occurrence.").assertExists()
        compose.onNodeWithTag("year-cell-2028-03-10").assertExists()
        compose.onNodeWithTag("year-cell-2028-03-11").assertExists()
        assertEventTotals(days = "2 days", occurrences = "3")

        // Open March 10 from Months with full-size controls, not a tiny pixel target.
        repeat(2) {
            compose.onNodeWithTag("year-previous-day").performScrollTo().performClick()
        }
        compose.onNodeWithTag("year-open-day").performScrollTo().performClick()
        waitForTag("inspect-screen")
        compose.onNodeWithTag("inspect-summary-mood-value").assertTextEquals("3.0")
        compose.onNodeWithTag("inspect-summary-mood-count").assertTextEquals("2 samples")
        compose.onNodeWithTag("inspect-selected-event-summary")
            .assertTextEquals("◆ LBRP · 2 occurrences · 08:00:00.000, 10:00:00.000")

        compose.onNodeWithTag("inspect-back").performClick()
        waitForTag("year-grid-months")
        compose.onNodeWithTag("year-open-day").assertIsDisplayed()
        compose.onNodeWithTag("year-selected-date").assertTextEquals("March 10, 2028")
        compose.onNodeWithTag("year-legend-title").assertTextEquals("LBRP")

        compose.onNodeWithTag("year-layout-toggle").performScrollTo().performClick()
        waitForTag("year-grid-compact")
        assertLayoutToggle("Show months", "Compact")
        compose.onNodeWithTag("year-cell-2028-03-11").performScrollTo().performClick()
        waitForTag("inspect-no-ratings")
        compose.onNodeWithTag("inspect-selected-event-summary")
            .assertTextEquals("◆ LBRP · 1 occurrence · 09:00:00.000")
        compose.onNodeWithTag("inspect-summary-mood-value").assertTextEquals("—")
        compose.onNodeWithTag("inspect-summary-mood-count").assertTextEquals("0 samples")
        compose.onNodeWithTag("inspect-back").performClick()
        waitForTag("year-grid-compact")
        compose.onNodeWithTag("year-cell-2028-03-11").assertIsDisplayed()

        // Delete one sample and verify the average/count changes without reopening Inspect.
        compose.onNodeWithTag("year-cell-2028-03-10").performScrollTo().performClick()
        waitForTag("inspect-screen")
        val checkIns = runBlocking { database.pulseDao().allCheckIns() }
        val removed = checkIns.single { it.mood == 1 }
        compose.onNodeWithTag("inspect-checkin-${removed.id}-delete").performScrollTo().performClick()
        compose.onNodeWithTag("inspect-confirm-delete").performClick()
        waitUntilTagText("inspect-summary-mood-value", "5.0")
        compose.onNodeWithTag("inspect-summary-mood-value").assertTextEquals("5.0")
        compose.onNodeWithTag("inspect-summary-mood-count").assertTextEquals("1 sample")

        // Move the remaining check-in to the event-only day. Both days recompute from raw rows.
        val remaining = checkIns.single { it.mood == 5 }
        compose.onNodeWithTag("inspect-checkin-${remaining.id}-edit").performScrollTo().performClick()
        compose.onNodeWithTag("inspect-edit-date").performTextReplacement("2028-03-11")
        compose.onNodeWithTag("inspect-save-edit").performClick()
        waitForTag("inspect-no-ratings")
        compose.onNodeWithTag("inspect-summary-mood-value").assertTextEquals("—")
        compose.onNodeWithTag("inspect-summary-mood-count").assertTextEquals("0 samples")
        compose.onNodeWithTag("inspect-next-day").performScrollTo().performClick()
        waitUntilTagText("inspect-summary-mood-value", "5.0")
        compose.onNodeWithTag("inspect-summary-mood-value").assertTextEquals("5.0")
        compose.onNodeWithTag("inspect-summary-mood-count").assertTextEquals("1 sample")
    }

    @Test
    fun archivedRenameKeepsHistoryByIdAndReactivationRestoresActiveType() {
        seedThreeOccurrenceFixture()
        launch()
        openLbrpYear()

        runBlocking {
            repository.renameEventType(typeId, "Practice")
            repository.setEventTypeArchived(typeId, true)
        }
        waitForContentDescription("Practice, archived")
        compose.onNodeWithContentDescription("Practice, archived").assertExists()
        waitForContentDescription("March 10, 2028. Practice. 2 occurrences.")

        compose.onNodeWithTag("year-layout-toggle").performScrollTo().performClick()
        waitForTag("year-grid-months")
        waitUntilTagText("year-legend-title", "PRACTICE")
        assertEventTotals(days = "2 days", occurrences = "3")
        compose.onNodeWithTag("year-previous-day").performScrollTo().performClick()
        compose.onNodeWithTag("year-open-day").performScrollTo().performClick()
        waitForTag("inspect-selected-event-summary")
        compose.onNodeWithTag("inspect-selected-event-summary")
            .assertTextEquals("◆ Practice · 1 occurrence · 09:00:00.000 · Archived")

        compose.onNodeWithTag("inspect-back").performClick()
        waitForTag("year-grid-months")
        compose.onNodeWithTag("year-open-day").assertIsDisplayed()
        compose.onNodeWithTag("year-legend-title").assertTextEquals("PRACTICE")
        runBlocking { repository.setEventTypeArchived(typeId, false) }
        compose.waitUntil(5_000) {
            compose.onAllNodesWithContentDescription("Practice, archived")
                .fetchSemanticsNodes().isEmpty()
        }
        compose.onNodeWithTag("year-event-$typeId").assertExists()
        assertEventTotals(days = "2 days", occurrences = "3")
    }

    @Test
    fun sixOccurrencesShowFivePlusAndExactTotalInBothLayouts() {
        runBlocking {
            database.pulseDao().insertEventType(eventType("LBRP"))
            repeat(6) { index ->
                database.pulseDao().insertEvent(event("2028-03-10T1$index:00:00Z"))
            }
        }
        launch()
        openLbrpYear()

        // Compact keeps the exact six occurrences in semantics without a legend.
        assertLayoutToggle("Show months", "Compact")
        compose.onNodeWithTag("year-total-days").assertDoesNotExist()
        compose.onNodeWithTag("year-legend-count-5").assertDoesNotExist()
        waitForContentDescription("March 10, 2028. LBRP. 6 occurrences.")

        // Months shows the 5+ category key and the one-day/six-occurrence totals.
        compose.onNodeWithTag("year-layout-toggle").performScrollTo().performClick()
        waitForTag("year-grid-months")
        assertLayoutToggle("Compact view", "Months")
        waitForContentDescription("March 10, 2028. LBRP. 6 occurrences.")
        assertEventTotals(days = "1 day", occurrences = "6")
        compose.onNodeWithTag("year-legend-count-5").assertExists()
        compose.onNodeWithContentDescription("5 or more occurrences").assertExists()
    }

    @Test
    fun openEventOnlyDateFromTransposedMonthsGridAndRestoreSameVisibleRow() {
        seedThreeOccurrenceFixture()
        launch()
        openLbrpYear()
        compose.onNodeWithTag("year-layout-toggle").performScrollTo().performClick()
        waitForTag("year-grid-months")

        val eventOnlyCell = compose.onNodeWithTag("year-cell-2028-03-11")
        eventOnlyCell.performScrollTo()
        compose.waitForIdle()
        val beforeY = eventOnlyCell.fetchSemanticsNode().positionInRoot.y
        compose.onNodeWithTag("year-day-label-11").assertIsDisplayed()

        eventOnlyCell.performClick()
        waitForTag("inspect-no-ratings")
        compose.onNodeWithTag("inspect-selected-event-summary")
            .assertTextEquals("◆ LBRP · 1 occurrence · 09:00:00.000")
        compose.onNodeWithTag("inspect-summary-mood-value").assertTextEquals("—")

        compose.onNodeWithTag("inspect-back").performClick()
        waitForTag("year-grid-months")
        val restored = compose.onNodeWithTag("year-cell-2028-03-11")
        restored.assertIsDisplayed()
        assertEquals(beforeY, restored.fetchSemanticsNode().positionInRoot.y, 1.5f)
        compose.onNodeWithTag("year-day-label-11").assertIsDisplayed()
    }

    private fun seedThreeOccurrenceFixture() = runBlocking {
        database.pulseDao().insertEventType(eventType("LBRP"))
        database.pulseDao().insertCheckIn(checkIn("2028-03-10T14:00:00Z", mood = 1))
        database.pulseDao().insertCheckIn(checkIn("2028-03-10T20:00:00Z", mood = 5))
        database.pulseDao().insertEvent(event("2028-03-10T14:00:00Z"))
        database.pulseDao().insertEvent(event("2028-03-10T16:00:00Z"))
        database.pulseDao().insertEvent(event("2028-03-11T15:00:00Z"))
    }

    private fun launch() {
        compose.setContent {
            PulseTheme { PulseNav(repository, PulseClock(Clock.fixed(now, zone)) { zone }) }
        }
        compose.onNodeWithTag("year-tab").performClick()
        waitForTag("year-mode-events")
    }

    private fun openLbrpYear() {
        compose.onNodeWithTag("year-mode-events").performClick()
        waitForTag("year-event-$typeId")
        compose.onNodeWithTag("year-event-$typeId").performClick()
        waitUntilSelected("year-event-$typeId")
        waitForTag("year-grid-compact")
    }

    private fun assertLayoutToggle(label: String, currentLayout: String) {
        val toggle = compose.onNodeWithTag("year-layout-toggle")
        toggle.assertTextEquals(label)
        toggle.assert(
            SemanticsMatcher.expectValue(
                SemanticsProperties.StateDescription,
                currentLayout,
            ),
        )
    }

    private fun assertEventTotals(days: String, occurrences: String) {
        compose.onNodeWithTag("year-total-days").assertTextEquals(days)
        compose.onNodeWithTag("year-total-value").assertTextEquals(occurrences)
    }

    private fun waitForTag(tag: String) {
        compose.waitUntil(5_000) { compose.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun waitForContentDescription(description: String) {
        compose.waitUntil(5_000) {
            compose.onAllNodesWithContentDescription(description).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun waitUntilSelected(tag: String) {
        compose.waitUntil(5_000) {
            compose.onAllNodesWithTag(tag).fetchSemanticsNodes().any { node ->
                node.config.getOrNull(SemanticsProperties.Selected) == true
            }
        }
    }

    private fun waitUntilTagText(tag: String, text: String) {
        compose.waitUntil(5_000) {
            compose.onAllNodesWithTag(tag).fetchSemanticsNodes().any { node ->
                node.config[androidx.compose.ui.semantics.SemanticsProperties.Text]
                    .any { it.text == text }
            }
        }
    }

    private fun checkIn(utc: String, mood: Int): CheckInEntity {
        val time = ObservationTime.at(Instant.parse(utc), zone)
        return CheckInEntity(UUID.randomUUID().toString(), RecordedObservation(time),
            mood, null, null, time.instant, time.instant)
    }

    private fun event(utc: String): EventEntity {
        val time = ObservationTime.at(Instant.parse(utc), zone)
        return EventEntity(UUID.randomUUID().toString(), RecordedObservation(time), typeId,
            null, time.instant, time.instant)
    }

    private fun eventType(name: String) = EventTypeEntity(typeId, name, 100, false,
        name.lowercase(), now, now)
}
