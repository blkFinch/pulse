package com.blkfinch.pulse.ui.settings

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.blkfinch.pulse.data.MetricDefinitionUpdateResult
import com.blkfinch.pulse.data.PulseDatabase
import com.blkfinch.pulse.data.PulseRepository
import com.blkfinch.pulse.data.export.SnapshotExportResult
import com.blkfinch.pulse.data.export.SnapshotExporter
import com.blkfinch.pulse.domain.DefaultMetricCatalog
import com.blkfinch.pulse.domain.Metric
import com.blkfinch.pulse.domain.MetricDefinition
import com.blkfinch.pulse.domain.definitionFor
import com.blkfinch.pulse.test.SnapshotTestDocumentProvider
import com.blkfinch.pulse.time.PulseClock
import com.blkfinch.pulse.ui.PulseNav
import com.blkfinch.pulse.ui.theme.PulseTheme
import java.io.ByteArrayInputStream
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.zip.ZipInputStream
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
class MetricsSettingsScreenTest {
    @get:Rule
    val compose = createComposeRule()

    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val databaseName = "test-metrics-settings.db"
    private val clock = Clock.fixed(Instant.parse("2026-03-10T16:42:00Z"), ZoneOffset.UTC)
    private val chicago = ZoneId.of("America/Chicago")
    private val today = LocalDate.of(2026, 3, 10)
    private lateinit var database: PulseDatabase
    private lateinit var repository: PulseRepository

    @Before
    fun setUp() {
        context.deleteDatabase(databaseName)
        database = PulseDatabase.open(context, databaseName, clock)
        repository = PulseRepository(database, clock) { chicago }
    }

    @After
    fun tearDown() {
        database.close()
        context.deleteDatabase(databaseName)
        SnapshotTestDocumentProvider.reset()
    }

    @Test
    fun settingsNavigationShowsMetricsSlotsInFixedOrder() {
        val pulseClock = PulseClock(clock) { chicago }
        compose.setContent {
            PulseTheme { PulseNav(repository, pulseClock) }
        }
        waitForTag("settings-action")
        compose.onNodeWithTag("settings-action").performClick()
        waitForTag("settings-metrics")
        compose.onNodeWithTag("settings-metrics").performScrollTo().performClick()
        waitForTag("metric-slot-mood")
        waitForTag("metric-slot-energy")
        waitForTag("metric-slot-libido")
        val moodTop = compose.onNodeWithTag("metric-slot-mood").fetchSemanticsNode().boundsInRoot.top
        val energyTop = compose.onNodeWithTag("metric-slot-energy").fetchSemanticsNode().boundsInRoot.top
        val libidoTop = compose.onNodeWithTag("metric-slot-libido").fetchSemanticsNode().boundsInRoot.top
        assertTrue("Slots must stay in fixed order", moodTop < energyTop && energyTop < libidoTop)
        compose.onNodeWithTag("metric-slot-mood-descriptor-1").assertTextEquals("1 · Very low")
        compose.onNodeWithTag("metric-slot-energy-descriptor-1").assertTextEquals("1 · Exhausted")
        compose.onNodeWithTag("metric-slot-libido-descriptor-1").assertTextEquals("1 · Absent")
    }

    @Test
    fun settingsSectionsKeepCompactSpacingAndMinTouchTargets() {
        val pulseClock = PulseClock(clock) { chicago }
        compose.setContent {
            PulseTheme { PulseNav(repository, pulseClock) }
        }
        waitForTag("settings-action")
        compose.onNodeWithTag("settings-action").performClick()
        waitForTag("settings-metrics")
        val density = compose.onNodeWithTag("settings-metrics")
            .fetchSemanticsNode().layoutInfo.density.density
        fun bounds(tag: String): Rect {
            val node = compose.onNodeWithTag(tag).fetchSemanticsNode()
            val x = node.positionInRoot.x
            val y = node.positionInRoot.y
            return Rect(x, y, x + node.size.width, y + node.size.height)
        }
        fun assertMinTouch(tag: String) {
            val b = bounds(tag)
            assertTrue("$tag height ${b.height}", b.height >= 48f * density - 0.5f)
            assertTrue("$tag width ${b.width}", b.width >= 48f * density - 0.5f)
        }
        listOf("settings-metrics", "settings-event-types", "export-snapshot").forEach {
            assertMinTouch(it)
        }
        fun assertCompactGap(before: String, after: String) {
            val first = bounds(before)
            val second = bounds(after)
            assertTrue("$before should sit above $after", first.bottom <= second.top + 0.5f)
            assertTrue(
                "$before to $after gap ${(second.top - first.bottom) / density}dp",
                second.top - first.bottom <= 8f * density,
            )
        }
        assertCompactGap("settings-metrics-heading", "settings-metrics-body")
        assertCompactGap("settings-metrics-body", "settings-metrics")
        assertCompactGap("settings-event-types-heading", "settings-event-types-body")
        assertCompactGap("settings-event-types-body", "settings-event-types")
        assertCompactGap("settings-export-heading", "settings-export-body")
        assertCompactGap("settings-export-body", "settings-export-privacy")
        assertCompactGap("settings-export-privacy", "export-snapshot")
    }

    @Test
    fun painExamplePersistsAcrossRestartExportsAndResets() {
        val saved = runBlocking {
            repository.saveCheckIn(mood = 2, energy = null, libido = 4)
        }
        val active = launchMetrics()
        waitForTag("metric-slot-libido")
        editMetric("libido")

        replaceField("metric-name", "Pain")
        replaceField("metric-descriptor-1", "None")
        replaceField("metric-descriptor-2", "Mild")
        replaceField("metric-descriptor-3", "Moderate")
        replaceField("metric-descriptor-4", "Severe")
        replaceField("metric-descriptor-5", "Extreme")
        compose.onNodeWithTag("metric-save").performClick()
        waitForTag("confirm-apply")

        compose.onNodeWithTag("confirm-current-name").assertTextEquals("Libido")
        compose.onNodeWithTag("confirm-proposed-name").assertTextEquals("Pain")
        compose.onNodeWithTag("confirm-current-1").assertTextEquals("1 · Absent")
        compose.onNodeWithTag("confirm-proposed-4").assertTextEquals("4 · Severe")
        compose.onNodeWithText(
            "Past records for this slot will use the new name and descriptors. " +
                "Recorded scores stay the same.",
        ).assertExists()
        compose.onNodeWithTag("confirm-cancel").assertHasClickAction()
        compose.onNodeWithTag("confirm-apply").assertHasClickAction()
        compose.onNodeWithTag("confirm-cancel").performClick()
        waitForTag("metric-name-field")
        compose.onNodeWithTag("metric-name-field").assertTextContains("Pain")
        assertEquals("Libido", definitions().definitionFor(Metric.LIBIDO)!!.name)

        compose.onNodeWithTag("metric-save").performClick()
        waitForTag("confirm-apply")
        compose.onNodeWithTag("confirm-apply").performClick()
        waitForText("Saved Pain labels.")

        val afterPain = definitions()
        assertEquals(MetricDefinition(Metric.LIBIDO, "Pain", PAIN_DESCRIPTORS), afterPain.definitionFor(Metric.LIBIDO))
        assertEquals(DefaultMetricCatalog.forMetric(Metric.MOOD), afterPain.definitionFor(Metric.MOOD))
        assertEquals(DefaultMetricCatalog.forMetric(Metric.ENERGY), afterPain.definitionFor(Metric.ENERGY))
        compose.onNodeWithTag("metric-slot-libido-descriptor-4").assertTextEquals("4 · Severe")
        val rowAfter = checkIns().single()
        assertEquals(saved.id, rowAfter.id)
        assertEquals(2, rowAfter.mood)
        assertNull(rowAfter.energy)
        assertEquals(4, rowAfter.libido)
        assertEquals(saved, rowAfter)

        compose.runOnIdle {
            database.close()
            database = PulseDatabase.open(context, databaseName, clock)
            repository = PulseRepository(database, clock) { chicago }
            active.value = repository
        }
        waitForTag("metric-slot-libido")
        waitForText("Pain")
        assertEquals(PAIN_DESCRIPTORS, definitions().definitionFor(Metric.LIBIDO)!!.descriptors)
        assertEquals(saved, checkIns().single())

        val entries = exportEntries()
        assertTrue(entries.getValue("metric_definitions.csv").contains("libido,Pain,None,Mild,Moderate,Severe,Extreme"))
        val exportedRow = csvRowById(entries.getValue("checkins.csv"), saved.id)
        assertEquals("2", exportedRow["mood"])
        assertEquals("", exportedRow["energy"])
        assertEquals("4", exportedRow["libido"])
        assertEquals("4", exportedRow.getValue("libido"))

        compose.onNodeWithTag("metric-reset-libido").performScrollTo().performClick()
        waitForTag("confirm-apply")
        compose.onNodeWithTag("confirm-current-name").assertTextEquals("Pain")
        compose.onNodeWithTag("confirm-proposed-name").assertTextEquals("Libido")
        compose.onNodeWithTag("confirm-current-4").assertTextEquals("4 · Severe")
        compose.onNodeWithTag("confirm-proposed-1").assertTextEquals("1 · Absent")
        compose.onNodeWithTag("confirm-apply").performClick()
        waitForText("Reset Libido to defaults.")
        val reset = definitions()
        assertEquals(DefaultMetricCatalog.forMetric(Metric.LIBIDO), reset.definitionFor(Metric.LIBIDO))
        assertEquals(DefaultMetricCatalog.forMetric(Metric.MOOD), reset.definitionFor(Metric.MOOD))
        assertEquals(DefaultMetricCatalog.forMetric(Metric.ENERGY), reset.definitionFor(Metric.ENERGY))
        assertEquals(saved, checkIns().single())
    }

    @Test
    fun descriptorOnlyEditWithHistoryWarnsAndChangesOnlyThatDescriptor() {
        val saved = runBlocking { repository.saveCheckIn(mood = 3, energy = null, libido = null) }
        launchMetrics()
        waitForTag("metric-slot-mood")
        editMetric("mood")
        replaceField("metric-descriptor-1", "Awful")
        compose.onNodeWithTag("metric-save").performClick()
        waitForTag("confirm-apply")
        compose.onNodeWithTag("confirm-current-name").assertTextEquals("Mood")
        compose.onNodeWithTag("confirm-proposed-name").assertTextEquals("Mood")
        compose.onNodeWithTag("confirm-current-1").assertTextEquals("1 · Very low")
        compose.onNodeWithTag("confirm-proposed-1").assertTextEquals("1 · Awful")
        compose.onNodeWithTag("confirm-proposed-2").assertTextEquals("2 · Low")
        compose.onNodeWithTag("confirm-apply").performClick()
        waitForText("Saved Mood labels.")

        val defs = definitions()
        val mood = defs.definitionFor(Metric.MOOD)!!
        assertEquals("Mood", mood.name)
        assertEquals(listOf("Awful", "Low", "Neutral", "Good", "Excellent"), mood.descriptors)
        assertEquals(DefaultMetricCatalog.forMetric(Metric.ENERGY), defs.definitionFor(Metric.ENERGY))
        assertEquals(DefaultMetricCatalog.forMetric(Metric.LIBIDO), defs.definitionFor(Metric.LIBIDO))
        assertEquals(saved, checkIns().single())
    }

    @Test
    fun noOpSaveClosesWithoutWarningOrWrite() {
        launchMetrics()
        waitForTag("metric-slot-mood")
        editMetric("mood")
        compose.onNodeWithTag("metric-save").performClick()
        waitForText("No changes to save.")
        compose.onNodeWithTag("metric-name-field").assertDoesNotExist()
        compose.onNodeWithTag("confirm-apply").assertDoesNotExist()
        assertEquals(DefaultMetricCatalog.definitions, definitions())
    }

    @Test
    fun blankDuplicateAndTooLongInputShowFieldErrorsAndRetainInputs() {
        launchMetrics()
        waitForTag("metric-slot-mood")
        editMetric("mood")
        replaceField("metric-descriptor-1", "Custom one")
        replaceField("metric-name", "   ")
        replaceField("metric-descriptor-2", "")
        replaceField("metric-descriptor-5", "x".repeat(33))
        compose.onNodeWithTag("metric-save").performClick()
        waitForUnmergedTag("metric-name-error")
        waitForUnmergedTag("metric-descriptor-2-error")
        waitForUnmergedTag("metric-descriptor-5-error")
        compose.onNodeWithTag("metric-descriptor-1-field").performScrollTo().assertTextContains("Custom one")
        compose.onNodeWithTag("metric-name-error", useUnmergedTree = true)
            .performScrollTo()
            .assertTextEquals("Metric name must not be blank.")
        compose.onNodeWithTag("metric-descriptor-2-error", useUnmergedTree = true)
            .performScrollTo()
            .assertTextEquals("Descriptor 2 must not be blank.")
        compose.onNodeWithTag("metric-descriptor-5-error", useUnmergedTree = true)
            .performScrollTo()
            .assertTextEquals("Descriptor 5 must be at most 32 Unicode code points.")
        assertEquals(DefaultMetricCatalog.definitions, definitions())

        replaceField("metric-name", "Energy")
        replaceField("metric-descriptor-2", "Low")
        replaceField("metric-descriptor-5", "Excellent")
        compose.onNodeWithTag("metric-save").performClick()
        waitForUnmergedTag("metric-name-error")
        compose.onNodeWithTag("metric-name-field").performScrollTo().assertTextContains("Energy")
        compose.onNodeWithTag("metric-name-error", useUnmergedTree = true)
            .performScrollTo()
            .assertTextEquals("Slot 2 already uses that name.")
        compose.onNodeWithTag("confirm-apply").assertDoesNotExist()
        assertEquals(DefaultMetricCatalog.definitions, definitions())

        compose.onNodeWithTag("metric-cancel-editor").performClick()
        waitForTag("metric-slot-mood")
        assertEquals(DefaultMetricCatalog.definitions, definitions())
    }

    @Test
    fun allNullSlotHasNoHistoryAndSavesWithoutConfirmation() {
        val saved = runBlocking { repository.saveCheckIn(mood = 3, energy = null, libido = null) }
        launchMetrics()
        waitForTag("metric-slot-energy")
        editMetric("energy")
        replaceField("metric-name", "Focus")
        replaceField("metric-descriptor-4", "Sharp")
        compose.onNodeWithTag("metric-save").performClick()
        waitForText("Saved Focus labels.")
        compose.onNodeWithTag("confirm-apply").assertDoesNotExist()
        val defs = definitions()
        val energy = defs.definitionFor(Metric.ENERGY)!!
        assertEquals("Focus", energy.name)
        assertEquals("Sharp", energy.descriptors[3])
        assertEquals(DefaultMetricCatalog.forMetric(Metric.MOOD), defs.definitionFor(Metric.MOOD))
        assertEquals(DefaultMetricCatalog.forMetric(Metric.LIBIDO), defs.definitionFor(Metric.LIBIDO))
        assertEquals(saved, checkIns().single())
    }

    @Test
    fun resetConflictIdentifiesConflictingSlotAndPreservesBothSlots() {
        launchMetrics()
        waitForTag("metric-slot-energy")
        editMetric("energy")
        replaceField("metric-name", "Vigor")
        compose.onNodeWithTag("metric-save").performClick()
        waitForText("Saved Vigor labels.")
        editMetric("mood")
        replaceField("metric-name", "Energy")
        compose.onNodeWithTag("metric-save").performClick()
        waitForText("Saved Energy labels.")

        compose.onNodeWithTag("metric-reset-energy").performScrollTo().performClick()
        waitForText(
            "Cannot reset to defaults: slot 1 is already named \"Energy\". Rename that slot first.",
        )
        val defs = definitions()
        assertEquals("Energy", defs.definitionFor(Metric.MOOD)!!.name)
        assertEquals("Vigor", defs.definitionFor(Metric.ENERGY)!!.name)
        assertEquals(DefaultMetricCatalog.forMetric(Metric.LIBIDO), defs.definitionFor(Metric.LIBIDO))
    }

    @Test
    fun editorExposesFocusLabeledFieldsAndAccessibleDialogActions() {
        launchMetrics()
        waitForTag("metric-slot-mood")
        editMetric("mood")
        waitForTag("metric-name-field")
        compose.onNodeWithText("Name", useUnmergedTree = true).assertExists()
        for (score in 1..5) {
            compose.onNodeWithText("Score " + score + " descriptor", useUnmergedTree = true).assertExists()
        }
        compose.onNodeWithTag("metric-name-field").performClick()
        compose.onNodeWithTag("metric-name-field").assertIsFocused()
        compose.onNodeWithTag("metric-name-field").performImeAction()
        compose.onNodeWithTag("metric-descriptor-1-field").assertIsFocused()
        for (score in 1..5) {
            compose.onNodeWithTag("metric-descriptor-" + score + "-field").assert(hasSetTextAction())
        }
        compose.onNodeWithTag("metric-cancel-editor").assertHasClickAction()
        compose.onNodeWithTag("metric-reset-editor").assertHasClickAction()
        compose.onNodeWithTag("metric-save").assertHasClickAction()
        compose.onNodeWithTag("metric-cancel-editor").performClick()
        waitForTag("metric-slot-mood")
    }

    @Test
    fun largeTextNarrowViewportKeepsEditorFieldsAndActionsReachable() {
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(density.density, fontScale = 2f),
            ) {
                Box(modifier = Modifier.width(320.dp)) {
                    PulseTheme {
                        MetricsSettingsScreen(repository, onBack = {})
                    }
                }
            }
        }
        waitForTag("metric-slot-mood")
        editMetric("mood")
        compose.onNodeWithTag("metric-name-field").performScrollTo().assertExists()
        compose.onNodeWithTag("metric-descriptor-5-field").performScrollTo().assertExists()
        compose.onNodeWithTag("metric-save").assertHasClickAction()
        compose.onNodeWithTag("metric-cancel-editor").assertHasClickAction()
    }

    @Test
    fun editorResetToDefaultsUsesConfirmationPathAndCancelPreservesEditorInput() {
        val saved = runBlocking {
            val current = repository.observeMetricDefinitions().first()
                .definitionFor(Metric.LIBIDO)!!
            val updated = repository.updateMetricDefinition(
                metric = Metric.LIBIDO,
                expectedCurrent = current,
                name = "Pain",
                descriptors = PAIN_DESCRIPTORS,
            )
            assertTrue(updated is MetricDefinitionUpdateResult.Updated)
            repository.saveCheckIn(mood = null, energy = null, libido = 4)
        }
        launchMetrics()
        waitForTag("metric-slot-libido")
        editMetric("libido")
        replaceField("metric-name", "Unsaved draft")
        compose.onNodeWithTag("metric-reset-editor").performClick()
        waitForTag("confirm-apply")
        compose.onNodeWithTag("confirm-current-name").assertTextEquals("Pain")
        compose.onNodeWithTag("confirm-proposed-name").assertTextEquals("Libido")
        compose.onNodeWithTag("confirm-cancel").performClick()
        waitForTag("metric-name-field")
        compose.onNodeWithTag("metric-name-field").assertTextContains("Unsaved draft")
        assertEquals("Pain", definitions().definitionFor(Metric.LIBIDO)!!.name)

        compose.onNodeWithTag("metric-reset-editor").performClick()
        waitForTag("confirm-apply")
        compose.onNodeWithTag("confirm-apply").performClick()
        waitForText("Reset Libido to defaults.")
        compose.onNodeWithTag("metric-name-field").assertDoesNotExist()
        assertEquals(DefaultMetricCatalog.forMetric(Metric.LIBIDO), definitions().definitionFor(Metric.LIBIDO))
        assertEquals(saved, checkIns().single())
    }

    @Test
    fun editorResetRejectsCompetingEditOnSlotWithoutHistoryAndRequiresReload() {
        runBlocking {
            val energy = repository.observeMetricDefinitions().first()
                .definitionFor(Metric.ENERGY)!!
            val updated = repository.updateMetricDefinition(
                metric = Metric.ENERGY,
                expectedCurrent = energy,
                name = "Focus",
                descriptors = energy.descriptors,
            )
            assertTrue(updated is MetricDefinitionUpdateResult.Updated)
        }
        launchMetrics()
        waitForTag("metric-slot-energy")
        editMetric("energy")

        runBlocking {
            val current = repository.observeMetricDefinitions().first()
                .definitionFor(Metric.ENERGY)!!
            val competing = repository.updateMetricDefinition(
                metric = Metric.ENERGY,
                expectedCurrent = current,
                name = "Vigor",
                descriptors = current.descriptors,
            )
            assertTrue(competing is MetricDefinitionUpdateResult.Updated)
        }
        waitForText("Vigor")

        compose.onNodeWithTag("metric-reset-editor").performClick()
        waitForText("The definition changed. Reopen the editor to review the latest values.")
        compose.onNodeWithTag("metric-name-field").assertDoesNotExist()
        val after = definitions().definitionFor(Metric.ENERGY)!!
        assertEquals("Vigor", after.name)
        assertTrue(after != DefaultMetricCatalog.forMetric(Metric.ENERGY))

        editMetric("energy")
        compose.onNodeWithTag("metric-name-field").assertTextContains("Vigor")
    }

    private fun launchMetrics(initial: PulseRepository = repository): MutableState<PulseRepository> {
        val active = mutableStateOf(initial)
        compose.setContent {
            key(active.value) {
                PulseTheme {
                    MetricsSettingsScreen(active.value, onBack = {})
                }
            }
        }
        return active
    }

    private fun editMetric(wireKey: String) {
        val tag = "metric-edit-" + wireKey
        waitForTag(tag)
        compose.onNodeWithTag(tag).performScrollTo().performClick()
        waitForTag("metric-name-field")
    }

    private fun replaceField(tag: String, value: String) {
        val node = compose.onNodeWithTag(tag + "-field")
        node.performScrollTo()
        node.performTextReplacement(value)
    }

    private fun definitions(): List<MetricDefinition> =
        runBlocking { repository.observeMetricDefinitions().first() }

    private fun checkIns() = runBlocking { repository.observeCheckIns(today).first() }

    private fun exportEntries(): Map<String, String> = runBlocking {
        val uri = SnapshotTestDocumentProvider.documentUri("metrics-settings-export.zip")
        val result = SnapshotExporter(repository, clock).exportTo(context.contentResolver, uri)
        assertTrue(result is SnapshotExportResult.Success)
        val stream = context.contentResolver.openInputStream(uri)
        assertTrue(stream != null)
        val bytes = stream!!.use { it.readBytes() }
        val entries = mutableMapOf<String, String>()
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                entries[entry.name] = zip.readBytes().toString(Charsets.UTF_8)
            }
        }
        entries
    }

    private fun csvRowById(csv: String, id: String): Map<String, String> {
        val lines = csv.trim().split("\r\n")
        val header = lines.first().split(",")
        val line = lines.drop(1).first { it.startsWith(id + ",") }
        val cells = line.split(",")
        return header.mapIndexed { index, name -> name to cells[index] }.toMap()
    }

    private fun waitForTag(tag: String) {
        compose.waitUntil(timeoutMillis = 5_000) {
            compose.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun waitForUnmergedTag(tag: String) {
        compose.waitUntil(timeoutMillis = 5_000) {
            compose.onAllNodesWithTag(tag, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun waitForText(text: String) {
        compose.waitUntil(timeoutMillis = 5_000) {
            compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private companion object {
        val PAIN_DESCRIPTORS = listOf("None", "Mild", "Moderate", "Severe", "Extreme")
    }
}
