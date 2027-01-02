package com.blkfinch.pulse.ui.inspect

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.blkfinch.pulse.data.CheckInEntity
import com.blkfinch.pulse.data.EventEntity
import com.blkfinch.pulse.data.PulseRepository
import com.blkfinch.pulse.domain.MetricDefinition
import com.blkfinch.pulse.ui.capture.CaptureDraft
import com.blkfinch.pulse.domain.Metric
import com.blkfinch.pulse.domain.definitionFor
import com.blkfinch.pulse.ui.theme.PulseTheme
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private val INSPECT_DATE_FORMAT = DateTimeFormatter.ofPattern("EEEE, d MMMM yyyy", Locale.US)
private val INSPECT_TIME_FORMAT = DateTimeFormatter.ofPattern("HH:mm:ss.SSS", Locale.ROOT)
private data class InspectEdit(val checkIn: CheckInEntity? = null, val event: EventEntity? = null)

@Composable
fun InspectScreen(repository: PulseRepository, initialDate: LocalDate, selectedEventTypeId: String?, onBack: () -> Unit, onEventMutationSucceeded: (String) -> Unit) {
    val model: InspectViewModel = viewModel(
        key = "inspect-$initialDate-${selectedEventTypeId.orEmpty()}",
        factory = InspectViewModel.factory(repository, initialDate, selectedEventTypeId),
    )
    InspectScreen(model, onBack, onEventMutationSucceeded)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun InspectScreen(
    viewModel: InspectViewModel,
    onBack: () -> Unit,
    onEventMutationSucceeded: (String) -> Unit = {},
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<InspectEdit?>(null) }
    var deleting by remember { mutableStateOf<InspectEntry?>(null) }
    var deleteError by remember { mutableStateOf<String?>(null) }
    var isDeleting by remember { mutableStateOf(false) }
    var feedback by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val colors = PulseTheme.colors
    val type = PulseTheme.type

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.menu)
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = PulseTheme.dimens.gutter, vertical = 14.dp)
            .testTag("inspect-screen"),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        InspectAction("Back", "inspect-back", onBack)
        Text("INSPECT", style = type.section, color = colors.textSecondary,
            modifier = Modifier.semantics { heading() })
        Text(state.date.format(INSPECT_DATE_FORMAT), style = type.interval, color = colors.textPrimary,
            modifier = Modifier.testTag("inspect-date"))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            InspectAction("Previous day", "inspect-previous-day", viewModel::previousDay)
            InspectAction("Next day", "inspect-next-day", viewModel::nextDay)
        }

        Text("DAILY AVERAGES", style = type.section, color = colors.textSecondary)
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            Metric.entries.forEach { metric ->
                val definition = state.metricDefinitions.definitionFor(metric)
                val summary = state.aggregation.summaryFor(metric)
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .testTag("inspect-summary-${metric.wireKey}"),
                ) {
                    Text(definition?.name ?: metric.wireKey, style = type.secondary, color = colors.textSecondary)
                    Text(summary.mean?.let { String.format(Locale.ROOT, "%.1f", it) } ?: "—",
                        style = type.body, color = colors.textPrimary,
                        modifier = Modifier.testTag("inspect-summary-${metric.wireKey}-value"))
                    Text("${summary.count} sample${if (summary.count == 1) "" else "s"}",
                        style = type.secondary, color = colors.textSecondary,
                        modifier = Modifier.testTag("inspect-summary-${metric.wireKey}-count"))
                    Text(summary.mean?.let { definition?.descriptorFor(it.roundToInt().coerceIn(1, 5)) } ?: "—",
                        style = type.secondary, color = colors.textSecondary,
                        modifier = Modifier.testTag("inspect-summary-${metric.wireKey}-descriptor"))
                }
            }
        }

        Text("RATING SAMPLES", style = type.section, color = colors.textSecondary)
        Metric.entries.forEach { metric ->
            val samples = state.ratingSamples.filter { it.metric == metric }
            val definition = state.metricDefinitions.definitionFor(metric)
            TimelineLane(
                label = definition?.name ?: metric.wireKey,
                samples = samples,
                metric = metric,
                tag = "inspect-rating-lane-${metric.wireKey}",
            )
        }
        if (state.ratingSamples.isEmpty()) {
            Text("No rating samples", style = type.secondary, color = colors.textSecondary,
                modifier = Modifier.testTag("inspect-no-ratings"))
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                state.ratingSamples.forEach { sample ->
                    val name = state.metricDefinitions.definitionFor(sample.metric)?.name ?: sample.metric.wireKey
                    Text(
                        "${sample.localTime.format(INSPECT_TIME_FORMAT)} · $name ${sample.score} · ${sample.descriptor}",
                        style = type.secondary,
                        color = colors.textPrimary,
                        modifier = Modifier.testTag("inspect-sample-${sample.checkInId}-${sample.metric.wireKey}"),
                    )
                }
            }
        }

        Text("EVENT LANE", style = type.section, color = colors.textSecondary)
        EventTimeline(state)
        state.selectedEventTypeName?.let { name ->
            Text(
                "◆ $name · ${state.selectedEventCount} occurrence${if (state.selectedEventCount == 1) "" else "s"}" +
                    (if (state.selectedEventTimes.isEmpty()) "" else " · ${state.selectedEventTimes.joinToString()}") +
                    (if (state.selectedEventType?.archived == true) " · Archived" else ""),
                style = type.body,
                color = colors.textPrimary,
                modifier = Modifier.testTag("inspect-selected-event-summary"),
            )
        }
        if (state.eventsOldestFirst.isEmpty()) {
            Text("No events", style = type.secondary, color = colors.textSecondary)
        }

        Text("RAW ENTRIES · OLDEST FIRST", style = type.section, color = colors.textSecondary)
        if (state.entriesOldestFirst.isEmpty()) {
            Text("No records on this day", style = type.secondary, color = colors.textSecondary,
                modifier = Modifier.testTag("inspect-empty"))
        }
        state.entriesOldestFirst.forEach { entry ->
            when (entry) {
                is InspectEntry.CheckIn -> {
                    val record = entry.record
                    val detail = Metric.entries.joinToString(" · ") { metric ->
                        val value = when (metric) {
                            Metric.MOOD -> record.mood
                            Metric.ENERGY -> record.energy
                            Metric.LIBIDO -> record.libido
                        }
                        "${state.metricDefinitions.definitionFor(metric)?.name ?: metric.wireKey} ${value ?: "—"}${value?.let { " · ${state.metricDefinitions.definitionFor(metric)?.descriptorFor(it)}" } ?: ""}"
                    }
                    InspectEntryRow(entry, detail, "inspect-checkin-${record.id}",
                        onEdit = { editing = InspectEdit(checkIn = record) },
                        onDelete = { deleteError = null; deleting = entry })
                }
                is InspectEntry.Event -> {
                    val record = entry.record
                    val eventType = state.eventTypes.firstOrNull { it.id == record.eventTypeId }
                    val highlighted = record.eventTypeId == state.selectedEventTypeId
                    val name = eventType?.displayName ?: "Event type unavailable"
                    InspectEntryRow(entry,
                        (if (highlighted) "◆ $name · Highlighted" else name) +
                            if (eventType?.archived == true) " · Archived" else "",
                        "inspect-event-${record.id}",
                        onEdit = { editing = InspectEdit(event = record) },
                        onDelete = { deleteError = null; deleting = entry })
                }
            }
        }
        feedback?.let { Text(it, style = type.secondary, color = colors.textPrimary, modifier = Modifier.testTag("inspect-feedback")) }
    }

    editing?.let { edit ->
        InspectEditDialog(
            edit = edit,
            definitions = state.metricDefinitions,
            onDismiss = { editing = null },
            onSave = { local, offset, mood, energy, libido ->
                edit.checkIn?.let {
                    viewModel.editCheckIn(it.id, mood, energy, libido, local, offset)
                } ?: edit.event?.let {
                    if (local != null) {
                        viewModel.editEventTime(it.id, local, offset)
                        onEventMutationSucceeded(it.id)
                    }
                }
                editing = null
                feedback = "Record updated"
            },
        )
    }

    deleting?.let { entry ->
        AlertDialog(
            onDismissRequest = { if (!isDeleting) deleting = null },
            title = { Text(if (entry is InspectEntry.CheckIn) "Delete check-in?" else "Delete event?") },
            text = { Column { Text("This record will be permanently removed."); deleteError?.let { Text(it, modifier = Modifier.testTag("inspect-delete-error")) } } },
            confirmButton = {
                TextButton(
                    enabled = !isDeleting,
                    onClick = {
                        isDeleting = true
                        deleteError = null
                        scope.launch {
                            try {
                                when (entry) {
                                    is InspectEntry.CheckIn -> viewModel.deleteCheckIn(entry.id)
                                    is InspectEntry.Event -> {
                                        viewModel.deleteEvent(entry.id)
                                        onEventMutationSucceeded(entry.id)
                                    }
                                }
                                deleting = null
                                feedback = "Record deleted"
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (_: Exception) {
                                deleteError = "Could not delete record. Try again."
                            } finally {
                                isDeleting = false
                            }
                        }
                    },
                    modifier = Modifier.testTag("inspect-confirm-delete"),
                ) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { deleting = null }, enabled = !isDeleting) { Text("Cancel") } },
        )
    }
}

@Composable
private fun TimelineLane(label: String, samples: List<RatingSample>, metric: Metric, tag: String) {
    val colors = PulseTheme.colors
    val type = PulseTheme.type
    Column(modifier = Modifier.fillMaxWidth().testTag(tag)) {
        Text(label, style = type.secondary, color = colors.textSecondary)
        Canvas(modifier = Modifier.fillMaxWidth().height(24.dp)) {
            drawLine(colors.key, Offset(0f, size.height / 2), Offset(size.width, size.height / 2))
            samples.forEach { sample ->
                val fraction = sample.localTime.toSecondOfDay().toFloat() / 86_400f
                val x = fraction * size.width
                drawCircle(color = colors.ratingColor(metric, sample.score), radius = 5.dp.toPx(), center = Offset(x, size.height / 2))
            }
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            listOf("00", "06", "12", "18", "24").forEach {
                Text(it, style = type.secondary, color = colors.textSecondary)
            }
        }
    }
}

@Composable
private fun EventTimeline(state: InspectUiState) {
    val colors = PulseTheme.colors
    Canvas(modifier = Modifier.fillMaxWidth().height(30.dp).testTag("inspect-event-lane")) {
        drawLine(colors.key, Offset(0f, size.height / 2), Offset(size.width, size.height / 2))
        state.eventsOldestFirst.forEach { event ->
            val fraction = event.observation.localTime.toSecondOfDay().toFloat() / 86_400f
            val center = Offset(fraction * size.width, size.height / 2)
            if (event.eventTypeId == state.selectedEventTypeId) {
                val diamond = Path().apply {
                    moveTo(center.x, center.y - 6.dp.toPx()); lineTo(center.x + 6.dp.toPx(), center.y)
                    lineTo(center.x, center.y + 6.dp.toPx()); lineTo(center.x - 6.dp.toPx(), center.y); close()
                }
                drawPath(diamond, colors.textPrimary)
            } else {
                drawCircle(colors.textSecondary, radius = 4.dp.toPx(), center = center)
            }
        }
    }
}

@Composable
private fun InspectEntryRow(
    entry: InspectEntry,
    detail: String,
    tag: String,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val colors = PulseTheme.colors
    val type = PulseTheme.type
    Column(modifier = Modifier.fillMaxWidth().testTag(tag)) {
        Text("${entry.localTime.format(INSPECT_TIME_FORMAT)} (${formatOffset(entry.offsetMinutes)})", style = type.secondary, color = colors.textSecondary)
        Text(detail, style = type.body, color = colors.textPrimary)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            InspectAction("Edit", "$tag-edit", onEdit)
            InspectAction("Delete", "$tag-delete", onDelete)
        }
    }
}


@Composable
@OptIn(ExperimentalLayoutApi::class)
private fun InspectEditDialog(
    edit: InspectEdit,
    definitions: List<MetricDefinition>,
    onDismiss: () -> Unit,
    onSave: suspend (LocalDateTime?, ZoneOffset?, Int?, Int?, Int?) -> Unit,
) {
    val observation = edit.checkIn?.observation ?: requireNotNull(edit.event).observation
    val zone = remember(observation.zoneId) { ZoneId.of(observation.zoneId) }
    var dateText by remember(edit) { mutableStateOf(observation.localDate.toString()) }
    var timeText by remember(edit) { mutableStateOf(observation.localTime.format(INSPECT_TIME_FORMAT)) }
    var ratings by remember(edit) { mutableStateOf(CaptureDraft(edit.checkIn?.mood, edit.checkIn?.energy, edit.checkIn?.libido)) }
    var error by remember(edit) { mutableStateOf<String?>(null) }
    var isSaving by remember(edit) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val parsedLocal = runCatching { LocalDateTime.of(LocalDate.parse(dateText), LocalTime.parse(timeText)) }.getOrNull()
    val validOffsets = parsedLocal?.let(zone.rules::getValidOffsets).orEmpty()
    val originalLocal = observation.localDate.atTime(observation.localTime)
    val originalOffset = ZoneOffset.ofTotalSeconds(observation.offsetMinutes * 60)
    var selectedOffset by remember(parsedLocal) { mutableStateOf(originalOffset.takeIf { parsedLocal == originalLocal }) }
    val chosenOffset = selectedOffset.takeIf { it in validOffsets }
    val timeUnchanged = parsedLocal == originalLocal && selectedOffset == originalOffset
    val canSaveTime = parsedLocal != null && (timeUnchanged || validOffsets.size == 1 || (validOffsets.size > 1 && chosenOffset != null))

    AlertDialog(
        onDismissRequest = { if (!isSaving) onDismiss() },
        title = { Text(if (edit.checkIn != null) "Edit check-in" else "Edit event time") },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Time zone: ${zone.id}")
                TextField(dateText, { dateText = it; error = null }, label = { Text("Local date") }, singleLine = true,
                    enabled = !isSaving, modifier = Modifier.testTag("inspect-edit-date"))
                TextField(timeText, { timeText = it; error = null }, label = { Text("Local time (HH:mm:ss.SSS)") }, singleLine = true,
                    enabled = !isSaving, modifier = Modifier.testTag("inspect-edit-time"))
                if (parsedLocal != null && !timeUnchanged && validOffsets.isEmpty()) {
                    Text("This local time does not exist. Try ${zone.rules.getTransition(parsedLocal)?.dateTimeAfter ?: "another time"} or later.")
                }
                if (validOffsets.size > 1) {
                    Text("This local time occurs twice. Choose its UTC offset.")
                    validOffsets.forEachIndexed { index, offset ->
                        InspectChoice("UTC offset ${offset.id}", "inspect-offset-$index", selectedOffset == offset, !isSaving) { selectedOffset = offset }
                    }
                }
                if (edit.checkIn != null) {
                    Metric.entries.forEach { metric ->
                        val definition = definitions.definitionFor(metric) ?: return@forEach
                        val value = ratings.ratingFor(metric)
                        val tag = "inspect-${metric.wireKey}"
                        Text("${definition.name}: ${value ?: "Missing"}${value?.let { " · ${definition.descriptorFor(it)}" } ?: ""}")
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            InspectChoice("Missing", "$tag-missing", value == null, !isSaving) { ratings = ratings.withCleared(metric) }
                            (1..5).forEach { score ->
                                InspectChoice("$score · ${definition.descriptorFor(score)}", "$tag-$score", value == score, !isSaving) {
                                    ratings = ratings.withCleared(metric).withToggle(metric, score)
                                }
                            }
                        }
                    }
                }
                error?.let { Text(it, modifier = Modifier.testTag("inspect-edit-error")) }
            }
        },
        confirmButton = {
            TextButton(
                modifier = Modifier.testTag("inspect-save-edit"),
                enabled = !isSaving && canSaveTime && (edit.checkIn == null || ratings.hasSelection),
                onClick = {
                    isSaving = true
                    scope.launch {
                        try {
                            onSave(parsedLocal.takeUnless { timeUnchanged }, chosenOffset.takeUnless { timeUnchanged },
                                ratings.mood, ratings.energy, ratings.libido)
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (_: Exception) {
                            error = "Could not update record. Your edits are kept. Try again."
                        } finally {
                            isSaving = false
                        }
                    }
                },
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !isSaving) { Text("Cancel") } },
    )
}

@Composable
private fun InspectChoice(label: String, tag: String, selected: Boolean, enabled: Boolean, onClick: () -> Unit) {
    TextButton(
        modifier = Modifier.testTag(tag).semantics { this.selected = selected }.heightIn(min = PulseTheme.dimens.minTouch)
            .then(if (selected) Modifier.border(1.dp, PulseTheme.colors.primaryAction) else Modifier),
        enabled = enabled, onClick = onClick,
    ) { Text(label) }
}

@Composable
private fun InspectAction(label: String, tag: String, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    Text(
        text = label, style = PulseTheme.type.secondary, color = PulseTheme.colors.textPrimary,
        modifier = Modifier.heightIn(min = PulseTheme.dimens.minTouch)
            .then(if (focused) Modifier.border(2.dp, PulseTheme.colors.textPrimary) else Modifier)
            .clickable(interaction, LocalIndication.current, role = Role.Button, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 14.dp).testTag(tag),
    )
}

private fun formatOffset(minutes: Int): String =
    ZoneOffset.ofTotalSeconds(minutes * 60).id.let { if (it == "Z") "UTC+00:00" else "UTC$it" }
