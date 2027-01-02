package com.blkfinch.pulse.ui.settings

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.blkfinch.pulse.data.export.SnapshotExportResult
import com.blkfinch.pulse.data.export.SnapshotExporter
import com.blkfinch.pulse.data.export.SnapshotRowCounts
import com.blkfinch.pulse.ui.theme.PulseTheme
import kotlinx.coroutines.launch

/**
 * Settings destination. Step 1.5 exposes the full snapshot export here.
 *
 * The export uses Android's Create Document picker so the user chooses the destination. Because
 * the file leaves app-private storage, the screen warns that other apps or sync services can read it.
 */
@Composable
internal fun SettingsScreen(
    exporter: SnapshotExporter,
    onBack: () -> Unit,
    onOpenMetrics: () -> Unit,
    onOpenEventTypes: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var status by remember { mutableStateOf<ExportStatus?>(null) }
    var exporting by remember { mutableStateOf(false) }
    val colors = PulseTheme.colors
    val dimens = PulseTheme.dimens
    val type = PulseTheme.type

    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/zip"),
    ) { uri ->
        if (uri == null) {
            status = ExportStatus.Cancelled
        } else {
            exporting = true
            status = null
            scope.launch {
                val result = exporter.exportTo(context.contentResolver, uri)
                exporting = false
                status = when (result) {
                    is SnapshotExportResult.Success -> ExportStatus.Success(result.rowCounts)
                    is SnapshotExportResult.Failure -> ExportStatus.Failure(result.message)
                }
            }
        }
    }

    // System Back must match the visible Back control, which is disabled while exporting.
    BackHandler(enabled = !exporting) { onBack() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.menu)
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(dimens.gutter),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            TextButton(
                onClick = onBack,
                enabled = !exporting,
                modifier = Modifier.heightIn(min = dimens.minTouch),
            ) { Text("Back") }
            Text("Settings", style = type.brand, modifier = Modifier.semantics { heading() })
        }
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = "METRICS",
                style = type.section,
                color = colors.textSecondary,
                modifier = Modifier
                    .testTag("settings-metrics-heading")
                    .semantics { heading() },
            )
            Text(
                text = "Change each metric slot name and its five score descriptions. " +
                    "Scores stay 1 to 5.",
                style = type.body,
                modifier = Modifier.testTag("settings-metrics-body"),
            )
            TextButton(
                onClick = onOpenMetrics,
                enabled = !exporting,
                modifier = Modifier
                    .heightIn(min = dimens.minTouch)
                    .testTag("settings-metrics"),
            ) { Text("EDIT METRICS") }
        }
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = "EVENT TYPES",
                style = type.section,
                color = colors.textSecondary,
                modifier = Modifier
                    .testTag("settings-event-types-heading")
                    .semantics { heading() },
            )
            Text(
                text = "Create, rename, reorder, archive and reactivate event types. " +
                    "Archived types keep their history.",
                style = type.body,
                modifier = Modifier.testTag("settings-event-types-body"),
            )
            TextButton(
                onClick = onOpenEventTypes,
                enabled = !exporting,
                modifier = Modifier
                    .heightIn(min = dimens.minTouch)
                    .testTag("settings-event-types"),
            ) { Text("EDIT EVENT TYPES") }
        }
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = "EXPORT",
                style = type.section,
                color = colors.textSecondary,
                modifier = Modifier
                    .testTag("settings-export-heading")
                    .semantics { heading() },
            )
            Text(
                text = "Export a full snapshot of your records, event types and settings as a ZIP archive.",
                style = type.body,
                modifier = Modifier.testTag("settings-export-body"),
            )
            Text(
                text = "Exported files can be read by other apps or sync services depending on where you " +
                    "save them. Save the archive somewhere private.",
                style = type.secondary,
                color = colors.textSecondary,
                modifier = Modifier.testTag("settings-export-privacy"),
            )
            TextButton(
                onClick = { launcher.launch(DEFAULT_FILE_NAME) },
                enabled = !exporting,
                modifier = Modifier
                    .heightIn(min = dimens.minTouch)
                    .testTag("export-snapshot"),
            ) { Text(if (exporting) "EXPORTING…" else "EXPORT SNAPSHOT") }
        }
        status?.let { ExportStatusText(it) }
    }
}

private const val DEFAULT_FILE_NAME = "pulse-snapshot.zip"

private sealed interface ExportStatus {
    data object Cancelled : ExportStatus
    data class Success(val counts: SnapshotRowCounts) : ExportStatus
    data class Failure(val message: String) : ExportStatus
}

@Composable
private fun ExportStatusText(status: ExportStatus) {
    val colors = PulseTheme.colors
    val type = PulseTheme.type
    val text = when (status) {
        ExportStatus.Cancelled -> "Export cancelled. Your records are unchanged."
        is ExportStatus.Success ->
            "Snapshot saved: ${status.counts.eventTypes} event types, " +
                "${status.counts.checkins} check-ins, ${status.counts.events} events."
        is ExportStatus.Failure -> status.message
    }
    Text(
        text = text,
        style = type.secondary,
        color = colors.textPrimary,
        modifier = Modifier
            .testTag("export-status")
            .semantics { liveRegion = LiveRegionMode.Polite },
    )
}
