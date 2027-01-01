package com.blkfinch.pulse.ui.records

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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.blkfinch.pulse.data.CheckInEntity
import com.blkfinch.pulse.data.EventEntity
import com.blkfinch.pulse.data.EventTypeEntity
import com.blkfinch.pulse.data.PulseRepository
import com.blkfinch.pulse.domain.Metric
import com.blkfinch.pulse.domain.MetricDefinition
import com.blkfinch.pulse.domain.definitionFor
import com.blkfinch.pulse.ui.capture.CaptureDraft
import com.blkfinch.pulse.ui.theme.PulseTheme
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

private val RECORD_DATE_FORMAT = DateTimeFormatter.ofPattern("EEEE, d MMMM yyyy", Locale.US)
private val RECORD_TIME_FORMAT = DateTimeFormatter.ofPattern("HH:mm:ss.SSS", Locale.ROOT)

private data class DailyRecords(
    val checkIns: List<CheckInEntity> = emptyList(),
    val events: List<EventEntity> = emptyList(),
    val eventTypes: List<EventTypeEntity> = emptyList(),
    val metricDefinitions: List<MetricDefinition> = emptyList(),
)

private data class RecordEdit(
    val checkIn: CheckInEntity? = null,
    val event: EventEntity? = null,
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DailyRecordsScreen(
    repository: PulseRepository,
    initialDate: LocalDate,
    onBack: () -> Unit,
    onEventMutationSucceeded: (String) -> Unit,
) {
    var date by remember { mutableStateOf(initialDate) }
    val records by key(date) {
        remember(repository, date) {
            combine(
                repository.observeCheckIns(date),
                repository.observeEvents(date),
                repository.observeEventTypes(),
                repository.observeMetricDefinitions(),
            ) { checkIns, events, eventTypes, definitions ->
                DailyRecords(checkIns, events, eventTypes, definitions)
            }
        }.collectAsStateWithLifecycle(initialValue = null)
    }
    var editing by remember { mutableStateOf<RecordEdit?>(null) }
    var deleting by remember { mutableStateOf<RecordEdit?>(null) }
    var deleteError by remember { mutableStateOf<String?>(null) }
    var isDeleting by remember { mutableStateOf(false) }
    var feedback by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val colors = PulseTheme.colors
    val type = PulseTheme.type
    val typesById = remember(records) { records?.eventTypes.orEmpty().associateBy { it.id } }
    val definitions = records?.metricDefinitions.orEmpty()
    val orderedEntries = remember(records) {
        buildList<Pair<Instant, RecordEdit>> {
            records?.checkIns.orEmpty().forEach { add(it.observation.instant to RecordEdit(checkIn = it)) }
            records?.events.orEmpty().forEach { add(it.observation.instant to RecordEdit(event = it)) }
        }.sortedWith(
            compareBy<Pair<Instant, RecordEdit>>({ it.first }, { it.second.checkIn?.id ?: it.second.event?.id.orEmpty() }),
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.menu)
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = PulseTheme.dimens.gutter, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        RecordAction("Back", "records-back", onBack)
        Text("DAILY RECORDS", style = type.section, color = colors.textSecondary, modifier = Modifier.semantics { heading() })
        Column(modifier = Modifier.fillMaxWidth()) {
            Text(date.format(RECORD_DATE_FORMAT), style = type.secondary, color = colors.textPrimary, modifier = Modifier.padding(vertical = 8.dp))
            FlowRow(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                RecordAction("Previous day", "records-previous-day") { date = date.minusDays(1) }
                RecordAction("Next day", "records-next-day") { date = date.plusDays(1) }
            }
        }
        if (records != null && orderedEntries.isEmpty()) {
            Text("No records on this day", style = type.secondary, color = colors.textSecondary, modifier = Modifier.testTag("records-empty"))
        }
        orderedEntries.forEach { (_, entry) ->
            val checkIn = entry.checkIn
            if (checkIn != null) {
                RecordRow(
                    time = checkIn.observation.localTime,
                    offsetMinutes = checkIn.observation.offsetMinutes,
                    detail = buildString {
                        definitions.definitionFor(Metric.MOOD)?.let { addMetric(it.name, checkIn.mood) }
                        definitions.definitionFor(Metric.ENERGY)?.let { addMetric(it.name, checkIn.energy) }
                        definitions.definitionFor(Metric.LIBIDO)?.let { addMetric(it.name, checkIn.libido) }
                    },
                    tag = "checkin-${checkIn.id}",
                    onEdit = { editing = entry },
                    onDelete = { deleteError = null; deleting = entry },
                )
            } else {
                val event = requireNotNull(entry.event)
                val eventType = typesById[event.eventTypeId]
                RecordRow(
                    time = event.observation.localTime,
                    offsetMinutes = event.observation.offsetMinutes,
                    detail = eventType?.displayName ?: "Event type unavailable",
                    tag = "event-${event.id}",
                    archived = eventType?.archived == true,
                    onEdit = { editing = entry },
                    onDelete = { deleteError = null; deleting = entry },
                )
            }
        }
        feedback?.let { Text(it, style = type.secondary, color = colors.textPrimary, modifier = Modifier.testTag("records-feedback")) }
    }

    editing?.let { edit ->
        RecordEditDialog(
            edit = edit,
            definitions = definitions,
            onDismiss = { editing = null },
            onSave = { local, offset, mood, energy, libido ->
                if (edit.checkIn != null) {
                    repository.editCheckIn(edit.checkIn.id, mood, energy, libido, local, offset)
                } else if (local != null) {
                    val eventId = requireNotNull(edit.event).id
                    repository.editEventTime(eventId, local, offset)
                    onEventMutationSucceeded(eventId)
                }
                editing = null
                feedback = "Record updated"
            },
        )
    }

    deleting?.let { remove ->
        val description = remove.checkIn?.let { "check-in" } ?: "event"
        AlertDialog(
            onDismissRequest = { if (!isDeleting) deleting = null },
            title = { Text("Delete $description?") },
            text = {
                Column {
                    Text("This record will be permanently removed.")
                    deleteError?.let { Text(it, modifier = Modifier.testTag("records-delete-error")) }
                }
            },
            confirmButton = {
                TextButton(
                    modifier = Modifier.testTag("records-confirm-delete"),
                    enabled = !isDeleting,
                    onClick = {
                        isDeleting = true
                        scope.launch {
                            try {
                                if (remove.checkIn != null) repository.deleteCheckIn(remove.checkIn.id)
                                else {
                                    val eventId = requireNotNull(remove.event).id
                                    repository.deleteEvent(eventId)
                                    onEventMutationSucceeded(eventId)
                                }
                                deleting = null
                                deleteError = null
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
                ) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { deleting = null }, enabled = !isDeleting) { Text("Cancel") } },
        )
    }
}

@Composable
@OptIn(ExperimentalLayoutApi::class)
private fun RecordEditDialog(
    edit: RecordEdit,
    definitions: List<MetricDefinition>,
    onDismiss: () -> Unit,
    onSave: suspend (LocalDateTime?, ZoneOffset?, Int?, Int?, Int?) -> Unit,
) {
    val observation = edit.checkIn?.observation ?: requireNotNull(edit.event).observation
    val zone = remember(observation.zoneId) { ZoneId.of(observation.zoneId) }
    var dateText by remember(edit) { mutableStateOf(observation.localDate.toString()) }
    var timeText by remember(edit) { mutableStateOf(observation.localTime.format(RECORD_TIME_FORMAT)) }
    var ratings by remember(edit) {
        mutableStateOf(CaptureDraft(edit.checkIn?.mood, edit.checkIn?.energy, edit.checkIn?.libido))
    }
    var error by remember(edit) { mutableStateOf<String?>(null) }
    var isSaving by remember(edit) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val parsedLocal = runCatching { LocalDateTime.of(LocalDate.parse(dateText), LocalTime.parse(timeText)) }.getOrNull()
    val validOffsets = parsedLocal?.let(zone.rules::getValidOffsets).orEmpty()
    val originalLocal = observation.localDate.atTime(observation.localTime)
    val originalOffset = ZoneOffset.ofTotalSeconds(observation.offsetMinutes * 60)
    var selectedOffset by remember(parsedLocal) {
        mutableStateOf(originalOffset.takeIf { parsedLocal == originalLocal })
    }
    val chosenOffset = selectedOffset.takeIf { it in validOffsets }
    val timeUnchanged = parsedLocal == originalLocal && selectedOffset == originalOffset
    val canSaveTime = parsedLocal != null && (timeUnchanged ||
        validOffsets.size == 1 || (validOffsets.size > 1 && chosenOffset != null))

    AlertDialog(
        onDismissRequest = { if (!isSaving) onDismiss() },
        title = { Text(if (edit.checkIn != null) "Edit check-in" else "Edit event time") },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Time zone: ${zone.id}")
                TextField(dateText, { dateText = it; error = null }, label = { Text("Local date") }, singleLine = true, enabled = !isSaving, modifier = Modifier.testTag("records-edit-date"))
                TextField(timeText, { timeText = it; error = null }, label = { Text("Local time (HH:mm:ss.SSS)") }, singleLine = true, enabled = !isSaving, modifier = Modifier.testTag("records-edit-time"))
                if (parsedLocal != null && !timeUnchanged && validOffsets.isEmpty()) {
                    Text("This local time does not exist. Try ${zone.rules.getTransition(parsedLocal)?.dateTimeAfter ?: "another time"} or later.")
                }
                if (validOffsets.size > 1) {
                    Text("This local time occurs twice. Choose its UTC offset.")
                    validOffsets.forEachIndexed { index, offset ->
                        ChoiceButton(
                            label = "UTC offset ${offset.id}",
                            tag = "records-offset-$index",
                            selected = selectedOffset == offset,
                            enabled = !isSaving,
                        ) { selectedOffset = offset }
                    }
                }
                if (edit.checkIn != null) {
                    Metric.entries.forEach { metric ->
                        val definition = definitions.definitionFor(metric) ?: return@forEach
                        val value = ratings.ratingFor(metric)
                        val tag = "records-${metric.name.lowercase(Locale.ROOT)}"
                        Text("${definition.name}: ${value ?: "Missing"}")
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            ChoiceButton("Missing", "$tag-missing", value == null, !isSaving) {
                                ratings = ratings.withCleared(metric)
                            }
                            (1..5).forEach { score ->
                                ChoiceButton(score.toString(), "$tag-$score", value == score, !isSaving) {
                                    ratings = ratings.withCleared(metric).withToggle(metric, score)
                                }
                            }
                        }
                    }
                }
                error?.let { Text(it, modifier = Modifier.testTag("records-edit-error")) }
            }
        },
        confirmButton = {
            TextButton(
                modifier = Modifier.testTag("records-save-edit"),
                enabled = !isSaving && canSaveTime &&
                    (edit.checkIn == null || ratings.hasSelection),
                onClick = {
                    isSaving = true
                    scope.launch {
                        try {
                            onSave(
                                parsedLocal.takeUnless { timeUnchanged },
                                chosenOffset.takeUnless { timeUnchanged },
                                ratings.mood,
                                ratings.energy,
                                ratings.libido,
                            )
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
private fun ChoiceButton(label: String, tag: String, selected: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val colors = PulseTheme.colors
    TextButton(
        modifier = Modifier.testTag(tag)
            .semantics { this.selected = selected }
            .heightIn(min = PulseTheme.dimens.minTouch)
            .then(if (selected) Modifier.border(1.dp, colors.primaryAction) else Modifier),
        enabled = enabled,
        onClick = onClick,
    ) { Text(label) }
}

@Composable
@OptIn(ExperimentalLayoutApi::class)
private fun RecordRow(
    time: LocalTime,
    offsetMinutes: Int,
    detail: String,
    tag: String,
    archived: Boolean = false,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val colors = PulseTheme.colors
    val type = PulseTheme.type
    Column(modifier = Modifier.fillMaxWidth().testTag(tag).padding(vertical = 4.dp)) {
        Text("${time.format(RECORD_TIME_FORMAT)} (${formatOffset(offsetMinutes)})", style = type.secondary, color = colors.textSecondary)
        Text(if (archived) "$detail · Archived" else detail, style = type.body, color = colors.textPrimary)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            RecordAction("Edit", "$tag-edit", onEdit)
            RecordAction("Delete", "$tag-delete", onDelete)
        }
    }
}

@Composable
private fun RecordAction(label: String, tag: String, onClick: () -> Unit) {
    val colors = PulseTheme.colors
    val type = PulseTheme.type
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    Text(
        text = label,
        style = type.secondary,
        color = colors.textPrimary,
        modifier = Modifier
            .heightIn(min = PulseTheme.dimens.minTouch)
            .then(if (focused) Modifier.border(2.dp, colors.textPrimary) else Modifier)
            .clickable(interaction, LocalIndication.current, role = Role.Button, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 14.dp)
            .testTag(tag),
    )
}

private fun StringBuilder.addMetric(label: String, value: Int?) {
    if (isNotEmpty()) append(" · ")
    append(label)
    append(' ')
    append(value ?: "—")
}

private fun formatOffset(minutes: Int): String =
    ZoneOffset.ofTotalSeconds(minutes * 60).id.let { if (it == "Z") "UTC+00:00" else "UTC$it" }
