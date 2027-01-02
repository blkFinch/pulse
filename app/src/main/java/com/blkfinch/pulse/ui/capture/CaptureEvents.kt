package com.blkfinch.pulse.ui.capture

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.blkfinch.pulse.ui.theme.PulseTheme
import kotlinx.coroutines.delay
import java.time.format.DateTimeFormatter
import kotlin.time.Duration.Companion.milliseconds

@Composable
internal fun CaptureEvents(
    state: CaptureUiState,
    viewModel: CaptureViewModel,
    enabled: Boolean = true,
) {
    val eventTypes by viewModel.eventTypes.collectAsStateWithLifecycle()
    val activeTypes = eventTypes?.filterNot { it.archived }.orEmpty()
    val canStartEventAction = enabled && !state.shouldClose
    val colors = PulseTheme.colors
    val minTouch = PulseTheme.dimens.minTouch
    val accessibilityManager = LocalAccessibilityManager.current

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = PulseTheme.dimens.gutter),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text("EVENTS", style = PulseTheme.type.section)
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val compactFeedback = LocalDensity.current.fontScale < 1.3f && maxWidth >= 280.dp
            val feedbackReserve = if (compactFeedback) minTouch else minTouch * 2
            Box(modifier = Modifier.fillMaxWidth().heightIn(min = feedbackReserve)) {
                state.loggedEvent?.let { event ->
                    LaunchedEffect(event.id) {
                        val timeout = accessibilityManager?.calculateRecommendedTimeoutMillis(
                            5_000L,
                            containsText = true,
                            containsControls = true,
                        ) ?: 5_000L
                        delay(timeout.milliseconds)
                        viewModel.dismissEventFeedback(event.id)
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            "${event.name} logged · ${event.time.format(EVENT_TIME_FORMAT)}",
                            style = PulseTheme.type.secondary,
                            color = colors.textPrimary,
                            modifier = Modifier
                                .weight(1f)
                                .semantics { liveRegion = LiveRegionMode.Polite },
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Button(
                            onClick = { viewModel.undoEvent(event) },
                            enabled = canStartEventAction && !state.undoInProgress,
                            shape = MaterialTheme.shapes.small,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = colors.primaryAction,
                                contentColor = colors.textInverse,
                            ),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                            modifier = Modifier.heightIn(min = minTouch).testTag("undo-event"),
                        ) {
                            Text("UNDO", style = PulseTheme.type.section)
                        }
                    }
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
                    onClick = { viewModel.retryEventFailure(failure) },
                    modifier = Modifier.heightIn(min = minTouch),
                ) { Text("Retry") }
                TextButton(
                    onClick = viewModel::dismissEventFailure,
                    modifier = Modifier.heightIn(min = minTouch),
                ) { Text("Dismiss") }
            }
        }
        when {
            eventTypes == null -> Text(
                "Loading event types…",
                style = PulseTheme.type.secondary,
                color = colors.textSecondary,
            )
            activeTypes.isEmpty() -> Text(
                "No active event types. Manage them in Settings → Event types.",
                style = PulseTheme.type.secondary,
                color = colors.textSecondary,
            )
            else -> BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                val fontScale = LocalDensity.current.fontScale
                val columns = when {
                    fontScale >= 1.6f || maxWidth < 240.dp ||
                        activeTypes.any { it.displayName.length > 24 } -> 1

                    fontScale >= 1.2f || maxWidth < 320.dp ||
                        activeTypes.any { it.displayName.length > 14 } -> 2

                    else -> 3
                }

                val gap = 6.dp

                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(gap),
                ) {
                    activeTypes.chunked(columns).forEach { row ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(gap),
                        ) {
                            row.forEach { type ->
                                Button(
                                    onClick = { viewModel.logEvent(type) },
                                    enabled = canStartEventAction,
                                    shape = MaterialTheme.shapes.small,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = colors.key,
                                        contentColor = colors.textPrimary,
                                    ),
                                    contentPadding = PaddingValues(
                                        horizontal = 4.dp,
                                        vertical = 6.dp,
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = minTouch)
                                        .testTag("capture-event-${type.id}"),
                                ) {
                                    Text(
                                        text = type.displayName,
                                        textAlign = TextAlign.Center,
                                        style = PulseTheme.type.event,
                                    )
                                }
                            }

                            repeat(columns - row.size) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }
    }
}

private val EVENT_TIME_FORMAT = DateTimeFormatter.ofPattern("HH:mm")
