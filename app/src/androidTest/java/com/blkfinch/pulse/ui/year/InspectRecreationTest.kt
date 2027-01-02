package com.blkfinch.pulse.ui.year

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.swipe
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.blkfinch.pulse.data.CheckInEntity
import com.blkfinch.pulse.data.EventEntity
import com.blkfinch.pulse.data.EventTypeEntity
import com.blkfinch.pulse.data.RecordedObservation
import com.blkfinch.pulse.domain.ObservationTime
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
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
class InspectRecreationTest {
    @get:Rule val compose = createEmptyComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val zone = ZoneId.of("America/Chicago")
    private val today = LocalDate.of(2028, 3, 12)
    private val archivedTypeId = "00000000-0000-4000-8000-000000000099"
    private var scenario: ActivityScenario<YearInspectActivity>? = null

    @Before
    fun setUp() {
        YearInspectActivity.resetForTests(context)
    }

    @After
    fun tearDown() {
        scenario?.close()
        scenario = null
        YearInspectActivity.resetForTests(context)
    }

    @Test
    fun navigatedDateSurvivesActivityRecreation() {
        val checkIn = checkIn("2028-03-13T15:00:00Z", "checkin-mar-13", mood = 2)
        runBlocking { YearInspectActivity.databaseFor(context).pulseDao().insertCheckIn(checkIn) }
        launch()
        compose.onNodeWithTag("year-tab").performClick()
        waitForTag("year-open-day")
        compose.onNodeWithTag("year-open-day").performScrollTo().performClick()
        waitForTag("inspect-screen")
        compose.onNodeWithTag("inspect-date").assertTextEquals("Sunday, 12 March 2028")
        compose.onNodeWithTag("inspect-next-day").performScrollTo().performClick()
        compose.onNodeWithTag("inspect-date").assertTextEquals("Monday, 13 March 2028")

        scenario!!.recreate()

        waitForTag("inspect-screen")
        compose.onNodeWithTag("inspect-date").assertTextEquals("Monday, 13 March 2028")
        // A post-recreation edit reaches the live Room flow.
        compose.onNodeWithTag("inspect-checkin-${checkIn.id}-edit").performScrollTo().performClick()
        waitForTag("inspect-edit-date")
        compose.onNodeWithTag("inspect-mood-5").performScrollTo().performClick()
        compose.onNodeWithTag("inspect-save-edit").performClick()
        compose.waitUntil(timeoutMillis = 5_000) {
            runBlocking { repository().observeCheckIns(LocalDate.of(2028, 3, 13)).first().single().mood == 5 }
        }
        compose.waitUntil(timeoutMillis = 5_000) {
            compose.onAllNodesWithTag("inspect-summary-mood-value").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("inspect-summary-mood-value").assertTextEquals("5.0")
    }

    @Test
    fun todayOriginRestoresDraftHistoryScrollAndTabViaVisibleBack() {
        runTodayOriginRestoration(useSystemBack = false)
    }

    @Test
    fun todayOriginRestoresDraftHistoryScrollAndTabViaSystemBack() {
        runTodayOriginRestoration(useSystemBack = true)
    }

    @Test
    fun yearOriginRestoresSelectionScrollAndArchivedEventViaVisibleBack() {
        runYearOriginRestoration(useSystemBack = false, layout = YearLayout.COMPACT)
    }

    @Test
    fun yearOriginRestoresSelectionScrollAndArchivedEventViaSystemBack() {
        runYearOriginRestoration(useSystemBack = true, layout = YearLayout.COMPACT)
    }

    @Test
    fun yearOriginRestoresSelectionScrollAndArchivedEventViaVisibleBackInMonths() {
        runYearOriginRestoration(useSystemBack = false, layout = YearLayout.MONTHS)
    }

    @Test
    fun yearOriginRestoresSelectionScrollAndArchivedEventViaSystemBackInMonths() {
        runYearOriginRestoration(useSystemBack = true, layout = YearLayout.MONTHS)
    }

    @Test
    fun recreationOnSourceScreenPreservesTodayDraftHistoryAndScroll() {
        seedTodayFixture()
        launch()
        waitForContentDescription("Mood, 4 of 5, Good")
        compose.onNodeWithContentDescription("Mood, 4 of 5, Good").performClick()
        compose.onNodeWithContentDescription("Mood, 4 of 5, Good, selected").assertIsSelected()
        waitForText("2 check-ins")
        compose.onNodeWithText("2 check-ins").performClick()
        waitForText("Mood 2")
        waitForText("Mood 5")
        val anchorY = scrollTodaySlightly()

        scenario!!.recreate()

        waitForTag("today-tab")
        compose.onNodeWithContentDescription("Mood, 4 of 5, Good, selected").assertIsSelected()
        waitForText("Mood 2")
        waitForText("Mood 5")
        assertTrue(compose.onAllNodesWithTag("today-daily-records").fetchSemanticsNodes().isNotEmpty())
        assertEquals(anchorY, anchorY("today-daily-records"), 1.5f)
    }

    @Test
    fun recreationOnSourceScreenPreservesYearSelectionAndScroll() {
        runRecreationOnSourceScreenYear(YearLayout.COMPACT)
    }

    @Test
    fun recreationOnSourceScreenPreservesYearMonthsSelectionAndScroll() {
        runRecreationOnSourceScreenYear(YearLayout.MONTHS)
    }

    private fun runRecreationOnSourceScreenYear(layout: YearLayout) {
        seedYearFixture()
        launch()
        compose.onNodeWithTag("year-tab").performClick()
        waitForTag("year-mode-events")
        compose.onNodeWithTag("year-mode-events").performClick()
        waitForTag("year-event-$archivedTypeId")
        compose.onNodeWithTag("year-event-$archivedTypeId").performClick()
        waitUntilSelected("year-event-$archivedTypeId")
        waitForTag("year-grid-compact")
        if (layout == YearLayout.MONTHS) {
            compose.onNodeWithTag("year-layout-toggle").performScrollTo().performClick()
            waitForTag("year-grid-months")
            waitUntilTagText("year-legend-title", "LBRP")
        }
        compose.onNodeWithTag("year-open-day").performScrollTo()
        val anchorY = anchorY("year-open-day")

        scenario!!.recreate()

        waitForTag("year-tab")
        compose.onNodeWithTag("year-mode-events").assertIsSelected()
        compose.onNodeWithTag("year-event-$archivedTypeId").assertIsSelected()
        compose.onNodeWithTag("year-selected-date").assertTextEquals("March 12, 2028")
        assertEquals(anchorY, anchorY("year-open-day"), 1.5f)
        if (layout == YearLayout.COMPACT) {
            compose.onNodeWithTag("year-grid-compact").assertExists()
            assertLayoutToggle("Show months", "Compact")
            compose.onNodeWithTag("year-legend-title").assertDoesNotExist()
        } else {
            compose.onNodeWithTag("year-grid-months").assertExists()
            assertLayoutToggle("Compact view", "Months")
            compose.onNodeWithTag("year-legend-title").assertTextEquals("LBRP")
        }
    }

    @Test
    fun rotationWhileInspectKeepsVisitedDate() {
        seedTodayFixture()
        launch()
        compose.onNodeWithTag("today-daily-records").performClick()
        waitForTag("inspect-screen")
        compose.onNodeWithTag("inspect-next-day").performScrollTo().performClick()
        compose.onNodeWithTag("inspect-date").assertTextEquals("Monday, 13 March 2028")

        // ActivityScenario.recreate performs the configuration change a rotation triggers.
        scenario!!.recreate()

        waitForTag("inspect-screen")
        compose.onNodeWithTag("inspect-date").assertTextEquals("Monday, 13 March 2028")
        compose.onNodeWithTag("inspect-back").performClick()
        waitForTag("today-tab")
    }

    private fun runTodayOriginRestoration(useSystemBack: Boolean) {
        seedTodayFixture()
        launch()
        waitForContentDescription("Mood, 4 of 5, Good")
        compose.onNodeWithContentDescription("Mood, 4 of 5, Good").performClick()
        compose.onNodeWithContentDescription("Mood, 4 of 5, Good, selected").assertIsSelected()
        waitForText("2 check-ins")
        compose.onNodeWithText("2 check-ins").performClick()
        waitForText("Mood 2")
        waitForText("Mood 5")
        val anchorY = scrollTodaySlightly()

        compose.onNodeWithTag("today-daily-records").performClick()
        waitForTag("inspect-screen")
        compose.onNodeWithTag("inspect-date").assertTextEquals("Sunday, 12 March 2028")
        compose.onNodeWithTag("inspect-next-day").performScrollTo().performClick()
        compose.onNodeWithTag("inspect-date").assertTextEquals("Monday, 13 March 2028")

        scenario!!.recreate()

        waitForTag("inspect-screen")
        compose.onNodeWithTag("inspect-date").assertTextEquals("Monday, 13 March 2028")
        if (useSystemBack) systemBack() else compose.onNodeWithTag("inspect-back").performClick()
        waitForTag("today-tab")

        // Assert source controls and scroll before any test scroll.
        assertTrue(compose.onAllNodesWithTag("today-daily-records").fetchSemanticsNodes().isNotEmpty())
        assertEquals(anchorY, anchorY("today-daily-records"), 1.5f)
        compose.onNodeWithContentDescription("Mood, 4 of 5, Good, selected").assertIsSelected()
        waitForText("Mood 2")
        waitForText("Mood 5")

        compose.onNodeWithTag("capture-save").performScrollTo().performClick()
        compose.waitUntil(timeoutMillis = 5_000) {
            runBlocking {
                repository().observeCheckIns(today).first().count {
                    it.mood == 4 && it.energy == null && it.libido == null
                } == 1
            }
        }
        val saved = runBlocking {
            repository().observeCheckIns(today).first().single { it.mood == 4 }
        }
        assertNull(saved.energy)
        assertNull(saved.libido)
    }

    private fun runYearOriginRestoration(useSystemBack: Boolean, layout: YearLayout) {
        seedYearFixture()
        launch()
        compose.onNodeWithTag("year-tab").performClick()
        waitForTag("year-mode-events")
        compose.onNodeWithTag("year-mode-events").performClick()
        waitForTag("year-event-$archivedTypeId")
        compose.onNodeWithTag("year-event-$archivedTypeId").performClick()
        waitUntilSelected("year-event-$archivedTypeId")
        waitForTag("year-grid-compact")
        if (layout == YearLayout.MONTHS) {
            compose.onNodeWithTag("year-layout-toggle").performScrollTo().performClick()
            waitForTag("year-grid-months")
            waitUntilTagText("year-legend-title", "LBRP")
        }
        compose.onNodeWithTag("year-open-day").performScrollTo()
        val anchorY = anchorY("year-open-day")

        compose.onNodeWithTag("year-open-day").performClick()
        waitForTag("inspect-screen")
        compose.onNodeWithTag("inspect-date").assertTextEquals("Sunday, 12 March 2028")
        compose.onNodeWithTag("inspect-selected-event-summary")
            .assertTextEquals("◆ LBRP · 1 occurrence · 10:00:00.000 · Archived")
        compose.onNodeWithTag("inspect-next-day").performScrollTo().performClick()
        compose.onNodeWithTag("inspect-date").assertTextEquals("Monday, 13 March 2028")

        scenario!!.recreate()

        waitForTag("inspect-screen")
        compose.onNodeWithTag("inspect-date").assertTextEquals("Monday, 13 March 2028")
        if (useSystemBack) systemBack() else compose.onNodeWithTag("inspect-back").performClick()
        waitForTag("year-tab")

        // Assert source controls and scroll before any test scroll.
        assertTrue(compose.onAllNodesWithTag("year-open-day").fetchSemanticsNodes().isNotEmpty())
        assertEquals(anchorY, anchorY("year-open-day"), 1.5f)
        compose.onNodeWithTag("year-mode-events").assertIsSelected()
        compose.onNodeWithTag("year-event-$archivedTypeId").assertIsSelected()
        compose.onNodeWithTag("year-selected-date").assertTextEquals("March 12, 2028")
        if (layout == YearLayout.COMPACT) {
            compose.onNodeWithTag("year-grid-compact").assertExists()
            assertLayoutToggle("Show months", "Compact")
            compose.onNodeWithTag("year-legend-title").assertDoesNotExist()
        } else {
            compose.onNodeWithTag("year-grid-months").assertExists()
            assertLayoutToggle("Compact view", "Months")
            compose.onNodeWithTag("year-legend-title").assertTextEquals("LBRP")
        }

        // Reopen from the other tab and verify no stale event highlight survives.
        compose.onNodeWithTag("today-tab").performScrollTo().performClick()
        waitForTag("today-daily-records")
        compose.onNodeWithTag("today-daily-records").performClick()
        waitForTag("inspect-screen")
        compose.onNodeWithTag("inspect-date").assertTextEquals("Sunday, 12 March 2028")
        compose.onNodeWithTag("inspect-selected-event-summary").assertDoesNotExist()
        assertTrue(
            compose.onAllNodesWithText("◆ LBRP · Highlighted", substring = true)
                .fetchSemanticsNodes().isEmpty(),
        )
        if (useSystemBack) systemBack() else compose.onNodeWithTag("inspect-back").performClick()
        waitForTag("today-tab")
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

    private fun launch() {
        scenario = ActivityScenario.launch(YearInspectActivity::class.java)
        waitForTag("today-tab")
    }

    private fun systemBack() {
        scenario!!.onActivity { it.onBackPressedDispatcher.onBackPressed() }
    }

    private fun seedTodayFixture() {
        val dao = YearInspectActivity.databaseFor(context).pulseDao()
        runBlocking {
            dao.insertCheckIn(checkIn("2028-03-12T14:00:00Z", "checkin-today-1", mood = 2))
            dao.insertCheckIn(checkIn("2028-03-12T16:00:00Z", "checkin-today-2", mood = 5))
        }
    }

    private fun seedYearFixture() {
        val dao = YearInspectActivity.databaseFor(context).pulseDao()
        runBlocking {
            dao.insertEventType(
                EventTypeEntity(
                    id = archivedTypeId,
                    displayName = "LBRP",
                    sortOrder = 10,
                    archived = true,
                    activeNameKey = null,
                    createdAt = Instant.EPOCH,
                    updatedAt = Instant.EPOCH,
                ),
            )
            dao.insertEvent(event("2028-03-12T15:00:00Z", "event-archived-1"))
            dao.insertEvent(event("2028-03-13T15:00:00Z", "event-archived-2"))
            dao.insertCheckIn(checkIn("2028-03-12T14:00:00Z", "checkin-year-1", mood = 2))
        }
    }

    private fun repository() = YearInspectActivity.repositoryFor(context)

    private fun scrollTodaySlightly(): Float {
        val before = anchorY("today-daily-records")
        compose.onRoot().performTouchInput {
            swipe(
                start = center,
                end = Offset(center.x, center.y - 80f),
                durationMillis = 250,
            )
        }
        compose.waitForIdle()
        val after = anchorY("today-daily-records")
        assertTrue("Expected the Today surface to scroll before opening Inspect", after < before)
        return after
    }

    private fun anchorY(tag: String): Float =
        compose.onNodeWithTag(tag).fetchSemanticsNode().positionInRoot.y

    private fun checkIn(utc: String, id: String, mood: Int?): CheckInEntity {
        val time = ObservationTime.at(Instant.parse(utc), zone)
        return CheckInEntity(
            id = id,
            observation = RecordedObservation(time),
            mood = mood,
            energy = null,
            libido = null,
            createdAt = time.instant,
            updatedAt = time.instant,
        )
    }

    private fun event(utc: String, id: String): EventEntity {
        val time = ObservationTime.at(Instant.parse(utc), zone)
        return EventEntity(
            id = id,
            observation = RecordedObservation(time),
            eventTypeId = archivedTypeId,
            metadataJson = null,
            createdAt = time.instant,
            updatedAt = time.instant,
        )
    }

    private fun waitForTag(tag: String) {
        compose.waitUntil(5_000) { compose.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun waitForText(text: String) {
        compose.waitUntil(5_000) { compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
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
}
