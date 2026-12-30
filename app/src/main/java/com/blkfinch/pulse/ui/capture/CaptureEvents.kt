package com.blkfinch.pulse.ui.capture

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.blkfinch.pulse.ui.theme.PulseTheme
import java.time.format.DateTimeFormatter

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CaptureEvents(
    state: CaptureUiState,
    viewModel: CaptureViewModel,
    onManage: () -> Unit,
    enabled: Boolean = true,
) {
    val eventTypes by viewModel.eventTypes.collectAsStateWithLifecycle()
    val activeTypes = eventTypes.filterNot { it.archived }
    val colors = PulseTheme.colors
    val minTouch = PulseTheme.dimens.minTouch
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = PulseTheme.dimens.gutter),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        FlowRow(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
            Text("EVENTS", style = PulseTheme.type.section, modifier = Modifier.padding(top = 16.dp))
            TextButton(onClick = onManage, enabled = enabled, modifier = Modifier.heightIn(min = minTouch)) {
                Text("Manage")
            }
        }
        state.loggedEvent?.let { event ->
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "${event.name} logged · ${event.time.format(EVENT_TIME_FORMAT)}",
                    style = PulseTheme.type.secondary,
                    modifier = Modifier.padding(top = 12.dp).semantics { liveRegion = LiveRegionMode.Polite },
                )
                TextButton(
                    onClick = { viewModel.undoEvent(event) },
                    enabled = enabled && !state.undoInProgress,
                    modifier = Modifier.heightIn(min = minTouch).testTag("undo-event"),
                ) {
                    Text("Undo")
                }
            }
        }
        state.eventFailure?.let { failure ->
            val message = when (failure) {
                is EventFailure.Log -> "Could not log ${failure.type.displayName}."
                is EventFailure.Undo -> "Could not undo ${failure.event.name}."
            }
            Text(message, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
            FlowRow {
                TextButton(
                    enabled = enabled && !state.undoInProgress,
                    onClick = {
                        when (failure) {
                            is EventFailure.Log -> viewModel.logEvent(failure.type)
                            is EventFailure.Undo -> viewModel.undoEvent(failure.event)
                        }
                    },
                    modifier = Modifier.heightIn(min = minTouch),
                ) { Text("Retry") }
                TextButton(
                    onClick = viewModel::dismissEventFailure,
                    modifier = Modifier.heightIn(min = minTouch),
                ) { Text("Dismiss") }
            }
        }
        if (activeTypes.isEmpty() && eventTypes.isNotEmpty()) {
            TextButton(onClick = onManage, enabled = enabled, modifier = Modifier.heightIn(min = minTouch)) {
                Text("Add event type")
            }
        }
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val fontScale = LocalDensity.current.fontScale
            val columns = when {
                fontScale >= 1.6f || maxWidth < 240.dp || activeTypes.any { it.displayName.length > 24 } -> 1
                fontScale >= 1.2f || maxWidth < 330.dp || activeTypes.any { it.displayName.length > 14 } -> 2
                else -> 3
            }
            val gap = 6.dp
            val keyWidth = (maxWidth - gap * (columns - 1)) / columns
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(gap),
                verticalArrangement = Arrangement.spacedBy(gap),
                maxItemsInEachRow = columns,
            ) {
                activeTypes.forEach { type ->
                    Button(
                        onClick = { viewModel.logEvent(type) },
                        enabled = enabled,
                        shape = MaterialTheme.shapes.small,
                        colors = ButtonDefaults.buttonColors(containerColor = colors.key, contentColor = colors.textPrimary),
                        modifier = Modifier
                            .width(keyWidth)
                            .heightIn(min = minTouch)
                            .testTag("capture-event-${type.id}"),
                    ) {
                        Text(type.displayName, textAlign = TextAlign.Center, style = PulseTheme.type.event)
                    }
                }
            }
        }
    }
}

private val EVENT_TIME_FORMAT = DateTimeFormatter.ofPattern("HH:mm")
