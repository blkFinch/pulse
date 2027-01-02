package com.blkfinch.pulse.ui.today

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.blkfinch.pulse.R
import com.blkfinch.pulse.data.CheckInEntity
import com.blkfinch.pulse.domain.Metric
import com.blkfinch.pulse.domain.MetricDailySummary
import com.blkfinch.pulse.domain.MetricDefinition
import com.blkfinch.pulse.domain.definitionFor
import com.blkfinch.pulse.ui.capture.CaptureForm
import com.blkfinch.pulse.ui.capture.CaptureUiState
import com.blkfinch.pulse.ui.theme.PulseTheme
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs

private val TIME_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TodayScreen(
    todayState: TodayUiState,
    captureState: CaptureUiState,
    onToggleHistory: () -> Unit,
    onToggleRating: (Metric, Int) -> Unit,
    onClearRating: (Metric) -> Unit,
    onSave: () -> Unit,
    onDismissSavedFeedback: () -> Unit,
    onOpenDailyRecords: () -> Unit,
    modifier: Modifier = Modifier,
    eventContent: @Composable () -> Unit = {},
) {
    val colors = PulseTheme.colors
    val dimens = PulseTheme.dimens
    val type = PulseTheme.type

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(colors.menu),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = dimens.gutter)
                .padding(top = 18.dp),
        ) {
            Text(
                text = stringResource(R.string.daily_averages_label).uppercase(Locale.ROOT),
                style = type.section,
                color = colors.textSecondary,
            )

            Spacer(modifier = Modifier.height(13.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Metric.entries.forEach { metric ->
                    DailySummaryColumn(
                        metric = metric,
                        definition = todayState.metricDefinitions?.definitionFor(metric),
                        summary = todayState.aggregation.summaryFor(metric),
                        checkInsOldestFirst = todayState.checkInsOldestFirst,
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.spacedBy(4.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                HistoryToggleRow(
                    checkInCount = todayState.checkInsOldestFirst.size,
                    latestCheckInTime = todayState.latestCheckInTime,
                    hasHistory = todayState.hasHistory,
                    isExpanded = todayState.isHistoryExpanded,
                    onClick = onToggleHistory,
                )
                DailyRecordsAction(onClick = onOpenDailyRecords)
            }
        }

        Spacer(
            modifier = Modifier
                .fillMaxWidth()
                .height(dimens.ruleWidth)
                .background(colors.textPrimary),
        )

        if (todayState.isHistoryExpanded && todayState.hasHistory) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = dimens.gutter, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                todayState.historyOldestFirst.forEach { entry ->
                    HistoryRow(entry = entry, definitions = todayState.metricDefinitions)
                }
            }
        }

        CaptureForm(
            state = captureState,
            currentTime = todayState.currentTime,
            onToggleRating = onToggleRating,
            onClearRating = onClearRating,
            onSave = onSave,
            eventContent = eventContent,
        )

        if (captureState.lastSavedAt != null) {
            SavedFeedbackBar(
                savedAt = captureState.lastSavedAt,
                onDismiss = onDismissSavedFeedback,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DailySummaryColumn(
    metric: Metric,
    definition: MetricDefinition?,
    summary: MetricDailySummary,
    checkInsOldestFirst: List<CheckInEntity>,
    modifier: Modifier = Modifier,
) {
    val colors = PulseTheme.colors
    val dimens = PulseTheme.dimens
    val type = PulseTheme.type

    val formattedMean = summary.mean?.let { String.format(Locale.ROOT, "%.1f", it) }
    val sampleWord = if (summary.count == 1) "sample" else "samples"
    val label = definition?.name
    val spokenSummary = label?.let {
        if (formattedMean != null) {
            "$it, average $formattedMean from ${summary.count} $sampleWord"
        } else {
            "$it, no data, 0 samples"
        }
    }

    Column(
        modifier = if (spokenSummary != null) {
            modifier.semantics(mergeDescendants = true) {
                contentDescription = spokenSummary
            }
        } else {
            modifier
        },
    ) {
        if (label != null) {
            Text(
                text = label,
                style = type.secondary,
                color = colors.textPrimary,
            )
        }
        Text(
            text = formattedMean ?: "—",
            style = type.average,
            color = colors.textPrimary,
        )
        Spacer(modifier = Modifier.height(6.dp))
        FlowRow(
            modifier = Modifier
                .fillMaxWidth()
                .clearAndSetSemantics {},
            horizontalArrangement = Arrangement.spacedBy(dimens.pixelGap),
            verticalArrangement = Arrangement.spacedBy(dimens.pixelGap),
        ) {
            checkInsOldestFirst.forEach { checkIn ->
                val rating = when (metric) {
                    Metric.MOOD -> checkIn.mood
                    Metric.ENERGY -> checkIn.energy
                    Metric.LIBIDO -> checkIn.libido
                }
                if (rating != null) {
                    Box(
                        modifier = Modifier
                            .size(dimens.chip)
                            .background(colors.ratingColor(metric, rating)),
                    )
                } else {
                    Canvas(
                        modifier = Modifier
                            .size(dimens.chip)
                            .background(colors.noRecord),
                    ) {
                        drawLine(
                            color = colors.slash,
                            start = Offset(0f, size.height),
                            end = Offset(size.width, 0f),
                            strokeWidth = 1.5.dp.toPx(),
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HistoryToggleRow(
    checkInCount: Int,
    latestCheckInTime: LocalTime?,
    hasHistory: Boolean,
    isExpanded: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = PulseTheme.colors
    val dimens = PulseTheme.dimens
    val type = PulseTheme.type

    val countLabel = when (checkInCount) {
        0 -> stringResource(R.string.today_empty)
        1 -> "1 check-in"
        else -> "$checkInCount check-ins"
    }
    val trailingTime = if (checkInCount > 0 && latestCheckInTime != null) {
        "Last at ${latestCheckInTime.format(TIME_FORMAT)}"
    } else {
        null
    }
    val toggleGlyph = if (hasHistory) {
        if (isExpanded) "−" else "+"
    } else {
        null
    }

    val interaction = remember { MutableInteractionSource() }
    val isFocused by interaction.collectIsFocusedAsState()

    val baseModifier = modifier
        .heightIn(min = dimens.minTouch)
        .then(
            if (isFocused) {
                Modifier.border(2.dp, colors.textPrimary)
            } else {
                Modifier
            },
        )
        .then(
            if (hasHistory) {
                Modifier
                    .semantics {
                        stateDescription = if (isExpanded) "Expanded" else "Collapsed"
                    }
                    .clickable(
                        interactionSource = interaction,
                        indication = LocalIndication.current,
                        onClickLabel = if (isExpanded) "Collapse history" else "Expand history",
                        role = Role.Button,
                        onClick = onClick,
                    )
            } else {
                Modifier
            },
        )
        .padding(vertical = 12.dp)

    FlowRow(
        modifier = baseModifier,
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalArrangement = Arrangement.spacedBy(4.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = countLabel,
            style = type.secondary,
            color = colors.textSecondary,
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (trailingTime != null) {
                Text(
                    text = trailingTime,
                    style = type.secondary,
                    color = colors.textSecondary,
                )
            }
            if (toggleGlyph != null) {
                Text(
                    text = toggleGlyph,
                    style = type.body,
                    color = colors.textPrimary,
                )
            }
        }
    }
}

@Composable
private fun DailyRecordsAction(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = PulseTheme.colors
    val dimens = PulseTheme.dimens
    val type = PulseTheme.type
    val interaction = remember { MutableInteractionSource() }
    val isFocused by interaction.collectIsFocusedAsState()

    Box(
        modifier = modifier
            .heightIn(min = dimens.minTouch)
            .then(
                if (isFocused) {
                    Modifier.border(2.dp, colors.textPrimary)
                } else {
                    Modifier
                },
            )
            .clickable(
                interactionSource = interaction,
                indication = LocalIndication.current,
                role = Role.Button,
                onClick = onClick,
            )
            .padding(horizontal = 4.dp, vertical = 12.dp)
            .testTag("today-daily-records"),
        contentAlignment = Alignment.CenterEnd,
    ) {
        Text(
            text = "Daily records",
            style = type.secondary,
            color = colors.textPrimary,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HistoryRow(entry: TodayHistoryEntry, definitions: List<MetricDefinition>?) {
    val colors = PulseTheme.colors
    val type = PulseTheme.type

    val timeLabel = if (entry.showOffset) {
        "${entry.localTime.format(TIME_FORMAT)} (${formatUtcOffset(entry.offsetMinutes)})"
    } else {
        entry.localTime.format(TIME_FORMAT)
    }

    val summaryText = when (entry) {
        is TodayHistoryEntry.CheckIn -> buildList {
            definitions?.definitionFor(Metric.MOOD)?.let { definition ->
                entry.mood?.let { add("${definition.name} $it") }
            }
            definitions?.definitionFor(Metric.ENERGY)?.let { definition ->
                entry.energy?.let { add("${definition.name} $it") }
            }
            definitions?.definitionFor(Metric.LIBIDO)?.let { definition ->
                entry.libido?.let { add("${definition.name} $it") }
            }
        }.joinToString(" · ")

        is TodayHistoryEntry.Event -> entry.eventTypeName
    }

    FlowRow(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            text = timeLabel,
            style = type.secondary,
            color = colors.textSecondary,
            modifier = Modifier.padding(end = 12.dp),
        )
        Text(
            text = summaryText,
            style = type.secondary,
            color = colors.textPrimary,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SavedFeedbackBar(
    savedAt: LocalTime,
    onDismiss: () -> Unit,
) {
    val colors = PulseTheme.colors
    val dimens = PulseTheme.dimens
    val type = PulseTheme.type

    FlowRow(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.primaryAction)
            .padding(horizontal = dimens.gutter, vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalArrangement = Arrangement.spacedBy(4.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "Check-in saved · ${savedAt.format(TIME_FORMAT)}",
            style = type.secondary,
            color = colors.textInverse,
            modifier = Modifier
                .padding(vertical = 10.dp)
                .semantics { liveRegion = LiveRegionMode.Polite },
        )
        Box(
            modifier = Modifier
                .widthIn(min = dimens.minTouch)
                .heightIn(min = dimens.minTouch)
                .clickable(role = Role.Button, onClick = onDismiss)
                .padding(horizontal = 8.dp, vertical = 10.dp),
            contentAlignment = Alignment.CenterEnd,
        ) {
            Text(
                text = stringResource(R.string.close),
                style = type.secondary,
                color = colors.textInverse,
            )
        }
    }
}

private fun formatUtcOffset(offsetMinutes: Int): String {
    val sign = if (offsetMinutes >= 0) "+" else "-"
    val totalMinutes = abs(offsetMinutes)
    val hours = totalMinutes / 60
    val minutes = totalMinutes % 60
    return String.format(Locale.ROOT, "%s%02d:%02d", sign, hours, minutes)
}
