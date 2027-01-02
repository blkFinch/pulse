package com.blkfinch.pulse.ui.year

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.blkfinch.pulse.data.CheckInEntity
import com.blkfinch.pulse.data.EventEntity
import com.blkfinch.pulse.data.EventTypeEntity
import com.blkfinch.pulse.data.RecordedObservation
import com.blkfinch.pulse.domain.DefaultMetricCatalog
import com.blkfinch.pulse.domain.Metric
import com.blkfinch.pulse.domain.MetricDefinition
import com.blkfinch.pulse.domain.ObservationTime
import com.blkfinch.pulse.ui.theme.PulseTheme
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class YearScreenTest {
    @get:Rule
    val compose = createComposeRule()

    private val chicago = ZoneId.of("America/Chicago")
    private val today = LocalDate.of(2028, 3, 10)
    private val firstTypeId = "00000000-0000-4000-8000-000000000001"
    private val secondTypeId = "00000000-0000-4000-8000-000000000002"
    private val fixedInstant = Instant.parse("2028-01-01T00:00:00Z")

    @Test
    fun compactLayoutOpensFirstWithLeapYearAndAbsentChromeInBothModes() {
        val source = FakeYearDataSource().apply {
            checkIns.value = listOf(
                checkIn("2028-02-29T18:00:00Z", mood = 4, energy = null, libido = null),
            )
            eventTypes.value = listOf(eventType(firstTypeId, "LBRP", sortOrder = 0))
        }
        launchYear(source)

        waitForTag("year-grid-compact")
        assertLayoutToggle("Show months", "Compact")
        assertEquals(1, compose.onAllNodesWithTag("year-layout-toggle").fetchSemanticsNodes().size)
        compose.onNodeWithTag("year-grid-months").assertDoesNotExist()
        compose.onNodeWithTag("year-layout-months").assertDoesNotExist()
        compose.onNodeWithTag("year-layout-compact").assertDoesNotExist()
        compose.onNodeWithTag("year-legend-title").assertDoesNotExist()
        compose.onNodeWithTag("year-legend-rating-1").assertDoesNotExist()
        compose.onNodeWithTag("year-legend-missing").assertDoesNotExist()
        compose.onNodeWithTag("year-total-days").assertDoesNotExist()
        compose.onNodeWithTag("year-total-value").assertDoesNotExist()
        compose.onNodeWithTag("year-label").assertTextEquals("2028")
        compose.onNodeWithTag("year-cell-2028-01-01").assertExists()
        compose.onNodeWithTag("year-cell-2028-02-29").assertExists()
        compose.onNodeWithTag("year-cell-2028-12-31").assertExists()
        compose.onNodeWithTag("year-cell-2028-02-30").assertDoesNotExist()
        assertEquals(366, yearCellCount())

        // Events mode also omits the title, key and totals in Compact.
        compose.onNodeWithTag("year-mode-events").performClick()
        waitForTag("year-event-$firstTypeId")
        compose.onNodeWithTag("year-grid-compact").assertExists()
        assertLayoutToggle("Show months", "Compact")
        compose.onNodeWithTag("year-legend-title").assertDoesNotExist()
        compose.onNodeWithTag("year-legend-count-1").assertDoesNotExist()
        compose.onNodeWithTag("year-total-days").assertDoesNotExist()
        compose.onNodeWithTag("year-total-value").assertDoesNotExist()

        compose.onNodeWithTag("year-mode-metrics").performClick()
        waitForTag("year-metric-mood")
        compose.onNodeWithTag("year-grid-compact").assertExists()
        assertLayoutToggle("Show months", "Compact")

        // Compact also renders the full common year without leap-day padding.
        compose.onNodeWithContentDescription("Previous year").performScrollTo().performClick()
        waitUntilTagText("year-label", "2027")
        waitForTag("year-grid-compact")
        assertLayoutToggle("Show months", "Compact")
        compose.onNodeWithTag("year-cell-2027-01-01").assertExists()
        compose.onNodeWithTag("year-cell-2027-12-31").assertExists()
        compose.onNodeWithTag("year-cell-2027-02-29").assertDoesNotExist()
        assertEquals(365, yearCellCount())
    }

    @Test
    fun tapDateCellAndFullSizeOpenDayTriggerOpenAction() {
        val opened = AtomicReference<LocalDate?>(null)
        val source = FakeYearDataSource()
        launchYear(source) { date, _ -> opened.set(date) }

        waitForTag("year-grid-compact")
        assertLayoutToggle("Show months", "Compact")

        compose.onNodeWithTag("year-cell-2028-01-01").performScrollTo().performClick()
        assertEquals(LocalDate.of(2028, 1, 1), opened.get())
        compose.onNodeWithTag("year-selected-date").assertTextEquals("January 1, 2028")

        compose.onNodeWithTag("year-next-day").performScrollTo().performClick()
        compose.onNodeWithTag("year-selected-date").assertTextEquals("January 2, 2028")
        compose.onNodeWithTag("year-open-day").performScrollTo().performClick()
        assertEquals(LocalDate.of(2028, 1, 2), opened.get())
    }

    @Test
    fun yearNavigationControlsChangeYearAndRefreshTotalsInMonths() {
        val source = FakeYearDataSource().apply {
            checkIns.value = listOf(
                checkIn("2028-03-10T15:00:00Z", mood = 3, energy = null, libido = null),
                checkIn("2027-03-10T15:00:00Z", mood = 5, energy = null, libido = null),
            )
        }
        launchYear(source)

        waitForTag("year-grid-compact")
        openMonths()
        assertLayoutToggle("Compact view", "Months")
        waitForTag("year-total-value")
        compose.onNodeWithTag("year-label").assertTextEquals("2028")
        compose.onNodeWithTag("year-total-days").assertTextEquals("1 day")
        compose.onNodeWithTag("year-total-value").assertTextEquals("3.0")

        compose.onNodeWithContentDescription("Next year").performClick()
        waitUntilTagText("year-label", "2029")
        compose.onNodeWithTag("year-total-days").assertTextEquals("0 days")
        compose.onNodeWithTag("year-total-value").assertTextEquals("—")

        compose.onNodeWithContentDescription("Previous year").performClick()
        waitUntilTagText("year-label", "2028")
        compose.onNodeWithContentDescription("Previous year").performClick()
        waitUntilTagText("year-label", "2027")
        compose.onNodeWithTag("year-total-days").assertTextEquals("1 day")
        compose.onNodeWithTag("year-total-value").assertTextEquals("5.0")
    }

    @Test
    fun accessibleLabelsDistinguishStatesAndSwitchMoodToMissingLibido() {
        val source = FakeYearDataSource().apply {
            checkIns.value = listOf(
                checkIn("2028-02-29T18:00:00Z", mood = 1, energy = null, libido = null),
                checkIn("2028-03-10T15:00:00Z", mood = 3, energy = null, libido = null),
            )
        }
        launchYear(source)
        waitForTag("year-grid-compact")

        // Leap day with rating 1 is recorded, not missing data.
        waitForContentDescription("February 29, 2028. Mood. Average 1.0 from 1 sample.")
        compose.onNodeWithContentDescription("March 9, 2028. Mood. No data.").assertExists()
        compose.onNodeWithContentDescription("March 11, 2028. Mood. Future.").assertExists()
        compose.onNodeWithTag("year-cell-2028-02-30").assertDoesNotExist()
        compose.onNodeWithTag("year-total-days").assertDoesNotExist()
        compose.onNodeWithTag("year-legend-title").assertDoesNotExist()

        // Enter Months explicitly for the legend and totals.
        openMonths()
        assertLayoutToggle("Compact view", "Months")
        waitForTag("year-total-days")
        compose.onNodeWithTag("year-total-days").assertTextEquals("2 days")
        compose.onNodeWithTag("year-total-value").assertTextEquals("2.0")
        compose.onNodeWithTag("year-legend-title").assertTextEquals("MOOD")

        compose.onNodeWithTag("year-metric-libido").performScrollTo().performClick()
        waitForContentDescription("February 29, 2028. Libido. No data.")
        compose.onNodeWithContentDescription("February 29, 2028. Mood. Average 1.0 from 1 sample.")
            .assertDoesNotExist()
        compose.onNodeWithContentDescription("March 9, 2028. Libido. No data.").assertExists()
        compose.onNodeWithContentDescription("March 11, 2028. Libido. Future.").assertExists()
        compose.onNodeWithTag("year-legend-title").assertTextEquals("LIBIDO")
        compose.onNodeWithTag("year-total-days").assertTextEquals("0 days")
        compose.onNodeWithTag("year-total-value").assertTextEquals("—")

        // Switching back preserves selections.
        openCompact()
        assertLayoutToggle("Show months", "Compact")
        compose.onNodeWithTag("year-metric-libido").assertIsSelected()
        waitForContentDescription("February 29, 2028. Libido. No data.")
        compose.onNodeWithTag("year-total-days").assertDoesNotExist()
        compose.onNodeWithTag("year-legend-title").assertDoesNotExist()
    }

    @Test
    fun legendTotalsAndEventSelectionDisplayCurrentDefinitions() {
        val source = FakeYearDataSource().apply {
            checkIns.value = listOf(
                checkIn("2028-03-10T14:00:00Z", mood = 1, energy = null, libido = null),
                checkIn("2028-03-10T23:00:00Z", mood = 5, energy = null, libido = null),
                checkIn("2028-03-11T15:00:00Z", mood = 5, energy = null, libido = null),
            )
            events.value = listOf(
                event("2028-03-10T15:00:00Z", firstTypeId),
                event("2028-03-10T18:00:00Z", firstTypeId),
                event("2028-03-11T15:00:00Z", firstTypeId),
            )
            eventTypes.value = listOf(
                eventType(firstTypeId, "LBRP", sortOrder = 0),
                eventType(secondTypeId, "Caffeine", sortOrder = 1, archived = true),
            )
        }
        launchYear(source)

        waitForTag("year-grid-compact")
        openMonths()
        waitForTag("year-legend-title")
        waitUntilTagText("year-legend-title", "MOOD")
        for (score in 1..5) {
            compose.onNodeWithTag("year-legend-rating-$score").assertExists()
        }
        compose.onNodeWithTag("year-legend-missing").assertExists()
        compose.onNodeWithTag("year-legend-future").assertExists()
        compose.onNodeWithTag("year-total-days-label").assertTextEquals("Included days")
        compose.onNodeWithTag("year-total-value-label").assertTextEquals("Annual mean")
        compose.onNodeWithTag("year-total-days").assertTextEquals("2 days")
        compose.onNodeWithTag("year-total-value").assertTextEquals("4.0")

        compose.onNodeWithTag("year-mode-events").performScrollTo().performClick()
        waitForTag("year-event-$firstTypeId")
        compose.onNodeWithTag("year-event-$firstTypeId").assertExists()
        compose.onNodeWithTag("year-event-$secondTypeId").assertExists()
        compose.onNodeWithTag("year-legend-title").assertTextEquals("LBRP")
        for (category in 1..5) {
            compose.onNodeWithTag("year-legend-count-$category").assertExists()
        }
        compose.onNodeWithTag("year-total-days-label").assertTextEquals("Distinct days")
        compose.onNodeWithTag("year-total-value-label").assertTextEquals("Occurrences")
        compose.onNodeWithTag("year-total-days").assertTextEquals("2 days")
        compose.onNodeWithTag("year-total-value").assertTextEquals("3")

        // Archived event type stays selectable and resolves its label by ID.
        compose.onNodeWithTag("year-event-$secondTypeId").performClick()
        waitUntilTagText("year-legend-title", "CAFFEINE")
        compose.onNodeWithTag("year-total-days").assertTextEquals("0 days")
        compose.onNodeWithTag("year-total-value").assertTextEquals("0")
    }

    @Test
    fun renamedMetricDefinitionAppearsInMonthsLegendAndCells() {
        val source = FakeYearDataSource().apply {
            checkIns.value = listOf(
                checkIn("2028-03-10T15:00:00Z", mood = 5, energy = null, libido = null),
            )
            definitions.value = DefaultMetricCatalog.definitions.map { definition ->
                if (definition.metric == Metric.MOOD) {
                    MetricDefinition(
                        metric = Metric.MOOD,
                        name = "Spirit",
                        descriptors = listOf("Lowest", "Low", "Steady", "High", "Highest"),
                    )
                } else {
                    definition
                }
            }
        }
        launchYear(source)

        waitForTag("year-grid-compact")
        openMonths()
        waitUntilTagText("year-legend-title", "SPIRIT")
        compose.onNodeWithTag("year-legend-title").assertTextEquals("SPIRIT")
        compose.onNodeWithContentDescription("Rating 5, Highest").assertExists()
        waitForContentDescription("March 10, 2028. Spirit. Average 5.0 from 1 sample.")
        compose.onNodeWithTag("year-total-days").assertTextEquals("1 day")
        compose.onNodeWithTag("year-total-value").assertTextEquals("5.0")
    }

    @Test
    fun monthsLayoutTransposesTwelveMonthsWithValidBoundsAndAlignment() {
        val source = FakeYearDataSource().apply {
            checkIns.value = listOf(
                checkIn("2028-02-29T18:00:00Z", mood = 4, energy = null, libido = null),
            )
        }
        launchYear(source)
        waitForTag("year-grid-compact")
        openMonths()
        compose.onNodeWithTag("year-month-header-row").assertExists()
        val rootWidth = compose.onRoot().fetchSemanticsNode().size.width.toFloat()

        // Twelve equal month columns with January left of December inside the safe width.
        // Row weights hand out fractional residual pixels, so equal columns may differ by at
        // most one physical pixel in width while still sharing identical edges.
        val headerBounds = (1..12).map { month -> boundsOf("year-month-header-$month") }
        headerBounds.forEach { bounds ->
            assertTrue(
                "Month header should stay inside the safe width",
                bounds.left >= 0f && bounds.right <= rootWidth + 0.5f,
            )
        }
        val headerWidths = headerBounds.map { it.width }
        assertTrue(
            "Month header widths vary by at most one physical pixel: $headerWidths",
            headerWidths.max() - headerWidths.min() <= 1f,
        )
        (1..11).forEach { index ->
            assertTrue(headerBounds[index].left > headerBounds[index - 1].left)
        }
        // Header and body columns share the same measured edges and gaps.
        val rowCells = (1..12).map { month ->
            val suffix = month.toString().padStart(2, '0')
            boundsOf("year-cell-2028-$suffix-15")
        }
        headerBounds.forEachIndexed { index, header ->
            assertEquals(
                "Header ${index + 1} should align with body column",
                header.left,
                rowCells[index].left,
                1f,
            )
            assertEquals(
                "Header ${index + 1} should align with body column",
                header.right,
                rowCells[index].right,
                1f,
            )
        }
        (1..10).forEach { index ->
            assertEquals(
                "Header gap should match body gap",
                headerBounds[index + 1].left - headerBounds[index].right,
                rowCells[index + 1].left - rowCells[index].right,
                1f,
            )
        }
        for (day in 1..31) {
            val suffix = day.toString().padStart(2, '0')
            val january = boundsOf("year-cell-2028-01-$suffix")
            val december = boundsOf("year-cell-2028-12-$suffix")
            assertTrue(january.left >= 0f && january.right <= rootWidth + 0.5f)
            assertTrue(december.left >= 0f && december.right <= rootWidth + 0.5f)
        }

        // February header centers over its column; day labels center on each row.
        val februaryHeader = boundsOf("year-month-header-2")
        val februaryCell = boundsOf("year-cell-2028-02-15")
        assertEquals(centerX(februaryHeader), centerX(februaryCell), 1f)
        val dayLabel15 = boundsOf("year-day-label-15")
        val row15Cell = boundsOf("year-cell-2028-01-15")
        assertEquals(centerY(dayLabel15), centerY(row15Cell), 1f)

        // Thirty-one day rows and labels.
        for (day in 1..31) {
            compose.onNodeWithTag("year-month-day-row-$day").assertExists()
            compose.onNodeWithTag("year-day-label-$day").assertExists()
        }
        val rowCount = compose.onAllNodes(
            SemanticsMatcher("month day row") { node ->
                node.config.getOrNull(SemanticsProperties.TestTag)
                    ?.startsWith("year-month-day-row-") == true
            },
        ).fetchSemanticsNodes().size
        assertEquals(31, rowCount)

        // Months has no horizontal pan; a horizontal swipe leaves columns put.
        compose.onNodeWithTag("year-grid-months").assert(
            SemanticsMatcher.keyNotDefined(SemanticsProperties.HorizontalScrollAxisRange),
        )
        val beforeSwipe = boundsOf("year-month-header-1")
        compose.onRoot().performTouchInput { swipeLeft() }
        compose.waitForIdle()
        val afterSwipe = boundsOf("year-month-header-1")
        assertEquals(beforeSwipe.left, afterSwipe.left, 0.5f)
        assertEquals(beforeSwipe.right, afterSwipe.right, 0.5f)

        // Leap year has 366 unique valid dates and no impossible cells.
        val leapTags = yearCellTags()
        assertEquals(366, leapTags.size)
        assertEquals(366, leapTags.distinct().size)
        val leapDates = leapTags.map { tag -> LocalDate.parse(tag.removePrefix("year-cell-")) }
        assertEquals(366, leapDates.distinct().size)
        assertTrue(leapDates.all { it.year == 2028 })
        compose.onNodeWithTag("year-cell-2028-02-30").assertDoesNotExist()
        compose.onNodeWithTag("year-cell-2028-04-31").assertDoesNotExist()

        // Common year has 365 cells and no February 29 or April 31.
        compose.onNodeWithContentDescription("Previous year").performScrollTo().performClick()
        waitUntilTagText("year-label", "2027")
        compose.waitUntil(5_000) {
            compose.onAllNodesWithTag("year-cell-2027-01-01").fetchSemanticsNodes().isNotEmpty()
        }
        val commonTags = yearCellTags()
        assertEquals(365, commonTags.size)
        assertEquals(365, commonTags.distinct().size)
        compose.onNodeWithTag("year-cell-2027-02-29").assertDoesNotExist()
        compose.onNodeWithTag("year-cell-2027-04-31").assertDoesNotExist()
        compose.onNodeWithTag("year-cell-2028-02-30").assertDoesNotExist()
    }

    @Test
    fun monthsLayoutOpensLeapDayDecember31AndFutureDateLikeCompact() {
        val opened = AtomicReference<LocalDate?>(null)
        val source = FakeYearDataSource().apply {
            checkIns.value = listOf(
                checkIn("2028-02-29T18:00:00Z", mood = 4, energy = null, libido = null),
            )
        }
        launchYear(source) { date, _ -> opened.set(date) }
        waitForTag("year-grid-compact")
        val descriptions = listOf(
            "February 29, 2028. Mood. Average 4.0 from 1 sample.",
            "March 10, 2028. Mood. No data.",
            "March 11, 2028. Mood. Future.",
        )
        descriptions.forEach { description ->
            compose.onNodeWithContentDescription(description).assertExists()
        }

        openMonths()
        descriptions.forEach { description ->
            compose.onNodeWithContentDescription(description).assertExists()
        }

        compose.onNodeWithTag("year-cell-2028-02-29").performScrollTo().performClick()
        assertEquals(LocalDate.of(2028, 2, 29), opened.get())
        compose.onNodeWithTag("year-selected-date").assertTextEquals("February 29, 2028")

        compose.onNodeWithTag("year-cell-2028-12-31").performScrollTo().performClick()
        assertEquals(LocalDate.of(2028, 12, 31), opened.get())
        compose.onNodeWithTag("year-selected-date").assertTextEquals("December 31, 2028")

        compose.onNodeWithTag("year-cell-2028-03-11").performScrollTo().performClick()
        assertEquals(LocalDate.of(2028, 3, 11), opened.get())
        compose.onNodeWithTag("year-selected-date").assertTextEquals("March 11, 2028")

        // Switching layouts preserves the selected date and the same descriptions.
        openCompact()
        compose.onNodeWithTag("year-selected-date").assertTextEquals("March 11, 2028")
        descriptions.forEach { description ->
            compose.onNodeWithContentDescription(description).assertExists()
        }
    }

    private fun launchYear(
        source: YearDataSource,
        onOpenDay: (LocalDate, String?) -> Unit = { _, _ -> },
    ) {
        compose.setContent {
            PulseTheme {
                YearHarness(source = source, today = today, onOpenDay = onOpenDay)
            }
        }
    }

    private fun openMonths() {
        compose.onNodeWithTag("year-layout-toggle").performScrollTo().performClick()
        waitForTag("year-grid-months")
    }

    private fun openCompact() {
        compose.onNodeWithTag("year-layout-toggle").performScrollTo().performClick()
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

    private fun boundsOf(tag: String): Rect {
        val node = compose.onNodeWithTag(tag).fetchSemanticsNode()
        val x = node.positionInRoot.x
        val y = node.positionInRoot.y
        return Rect(x, y, x + node.size.width, y + node.size.height)
    }

    private fun centerX(bounds: Rect): Float = (bounds.left + bounds.right) / 2f

    private fun centerY(bounds: Rect): Float = (bounds.top + bounds.bottom) / 2f

    private fun yearCellTags(): List<String> = compose.onAllNodes(
        SemanticsMatcher("year cell") { node ->
            node.config.getOrNull(SemanticsProperties.TestTag)?.startsWith("year-cell-") == true
        },
    ).fetchSemanticsNodes().mapNotNull { it.config.getOrNull(SemanticsProperties.TestTag) }

    private fun yearCellCount(): Int = compose.onAllNodes(
        SemanticsMatcher("year cell") { node ->
            node.config.getOrNull(SemanticsProperties.TestTag)?.startsWith("year-cell-") == true
        },
    ).fetchSemanticsNodes().size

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

    private fun waitUntilTagText(tag: String, text: String) {
        compose.waitUntil(timeoutMillis = 5_000) {
            val nodes = compose.onAllNodesWithTag(tag).fetchSemanticsNodes()
            nodes.isNotEmpty() && nodes.all {
                it.config.getOrNull(SemanticsProperties.Text)?.any { value -> value.text == text } == true
            }
        }
    }

    @Composable
    private fun YearHarness(
        source: YearDataSource,
        today: LocalDate,
        onOpenDay: (LocalDate, String?) -> Unit,
    ) {
        val todayFlow = remember(today) { MutableStateFlow(today) }
        val viewModel = remember(source, today) { YearViewModel(source, todayFlow, today) }
        val state by viewModel.uiState.collectAsStateWithLifecycle()
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
                .verticalScroll(rememberScrollState()),
        ) {
            YearScreen(
                state = state,
                onPreviousYear = viewModel::previousYear,
                onNextYear = viewModel::nextYear,
                onSelectMode = viewModel::selectMode,
                onSelectMetric = viewModel::selectMetric,
                onSelectEventType = viewModel::selectEventType,
                onSelectLayout = viewModel::selectLayout,
                onSelectDate = viewModel::selectDate,
                onPreviousDay = viewModel::previousDay,
                onNextDay = viewModel::nextDay,
                onOpenDay = onOpenDay,
            )
        }
    }

    private class FakeYearDataSource : YearDataSource {
        val checkIns = MutableStateFlow<List<CheckInEntity>>(emptyList())
        val events = MutableStateFlow<List<EventEntity>>(emptyList())
        val definitions = MutableStateFlow(DefaultMetricCatalog.definitions)
        val eventTypes = MutableStateFlow<List<EventTypeEntity>>(emptyList())

        override fun observeCheckInsInRange(start: LocalDate, end: LocalDate): Flow<List<CheckInEntity>> =
            checkIns.map { rows -> rows.filter { it.observation.localDate in start..end } }

        override fun observeEventsInRange(start: LocalDate, end: LocalDate): Flow<List<EventEntity>> =
            events.map { rows -> rows.filter { it.observation.localDate in start..end } }

        override fun observeMetricDefinitions(): Flow<List<MetricDefinition>> = definitions

        override fun observeEventTypes(): Flow<List<EventTypeEntity>> = eventTypes
    }

    private fun checkIn(
        utc: String,
        mood: Int?,
        energy: Int?,
        libido: Int?,
    ): CheckInEntity {
        val time = ObservationTime.at(Instant.parse(utc), chicago)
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

    private fun event(utc: String, eventTypeId: String): EventEntity {
        val time = ObservationTime.at(Instant.parse(utc), chicago)
        return EventEntity(
            id = UUID.randomUUID().toString(),
            observation = RecordedObservation(time),
            eventTypeId = eventTypeId,
            metadataJson = null,
            createdAt = time.instant,
            updatedAt = time.instant,
        )
    }

    private fun eventType(
        id: String,
        name: String,
        sortOrder: Int,
        archived: Boolean = false,
    ): EventTypeEntity = EventTypeEntity(
        id = id,
        displayName = name,
        sortOrder = sortOrder,
        archived = archived,
        activeNameKey = if (archived) null else name.lowercase(),
        createdAt = fixedInstant,
        updatedAt = fixedInstant,
    )
}
