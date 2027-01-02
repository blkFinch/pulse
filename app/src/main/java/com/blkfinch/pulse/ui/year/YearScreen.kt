package com.blkfinch.pulse.ui.year

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.blkfinch.pulse.domain.Metric
import com.blkfinch.pulse.ui.theme.PulseTheme
import java.time.LocalDate
import java.time.Month
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle as JavaTextStyle
import java.util.Locale

private val SELECTED_DATE_FORMAT: DateTimeFormatter =
    DateTimeFormatter.ofPattern("MMMM d, yyyy", Locale.US)
private val MONTH_NAMES: List<String> =
    (1..12).map { Month.of(it).getDisplayName(JavaTextStyle.FULL, Locale.US) }
private val MONTH_ABBREVIATIONS: List<String> =
    (1..12).map { Month.of(it).getDisplayName(JavaTextStyle.SHORT, Locale.US).uppercase(Locale.ROOT) }
private val MONTH_NUMBERS: List<String> = (1..12).map { it.toString() }

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun YearScreen(
    state: YearUiState,
    onPreviousYear: () -> Unit,
    onNextYear: () -> Unit,
    onSelectMode: (YearMode) -> Unit,
    onSelectMetric: (Metric) -> Unit,
    onSelectEventType: (String) -> Unit,
    onSelectLayout: (YearLayout) -> Unit,
    onSelectDate: (LocalDate) -> Unit,
    onPreviousDay: () -> Unit,
    onNextDay: () -> Unit,
    onOpenDay: (LocalDate, String?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = PulseTheme.colors
    val dimens = PulseTheme.dimens

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(colors.menu)
            .padding(horizontal = dimens.gutter)
            .padding(top = 14.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        YearNavigationRow(
            year = state.year,
            layout = state.layout,
            onPreviousYear = onPreviousYear,
            onNextYear = onNextYear,
            onToggleLayout = {
                onSelectLayout(
                    if (state.layout == YearLayout.COMPACT) {
                        YearLayout.MONTHS
                    } else {
                        YearLayout.COMPACT
                    },
                )
            },
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ChoiceChip(
                label = "METRICS",
                selected = state.mode == YearMode.METRICS,
                onClick = { onSelectMode(YearMode.METRICS) },
                modifier = Modifier
                    .weight(1f)
                    .testTag("year-mode-metrics"),
            )
            ChoiceChip(
                label = "EVENTS",
                selected = state.mode == YearMode.EVENTS,
                onClick = { onSelectMode(YearMode.EVENTS) },
                modifier = Modifier
                    .weight(1f)
                    .testTag("year-mode-events"),
            )
        }

        SelectorRow(
            state = state,
            onSelectMetric = onSelectMetric,
            onSelectEventType = onSelectEventType,
        )

        when (state.layout) {
            YearLayout.MONTHS -> {
                YearLegendAndTotals(state)
                MonthsGrid(
                    state = state,
                    onSelectDate = onSelectDate,
                    onOpenDay = onOpenDay,
                )
            }

            YearLayout.COMPACT -> CompactGrid(
                state = state,
                onSelectDate = onSelectDate,
                onOpenDay = onOpenDay,
            )
        }

        DateNavigationRow(
            state = state,
            onPreviousDay = onPreviousDay,
            onNextDay = onNextDay,
            onOpenDay = onOpenDay,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun YearNavigationRow(
    year: Int,
    layout: YearLayout,
    onPreviousYear: () -> Unit,
    onNextYear: () -> Unit,
    onToggleLayout: () -> Unit,
) {
    val colors = PulseTheme.colors
    val type = PulseTheme.type
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalArrangement = Arrangement.spacedBy(8.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ActionButton(
                label = "‹",
                description = "Previous year",
                tag = "year-previous",
                onClick = onPreviousYear,
            )
            Text(
                text = year.toString(),
                style = type.interval,
                color = colors.textPrimary,
                modifier = Modifier
                    .testTag("year-label")
                    .semantics { heading() },
            )
            ActionButton(
                label = "›",
                description = "Next year",
                tag = "year-next",
                onClick = onNextYear,
            )
        }
        LayoutToggleButton(layout = layout, onClick = onToggleLayout)
    }
}

@Composable
private fun LayoutToggleButton(
    layout: YearLayout,
    onClick: () -> Unit,
) {
    val colors = PulseTheme.colors
    val dimens = PulseTheme.dimens
    val type = PulseTheme.type
    val interaction = remember { MutableInteractionSource() }
    val isFocused by interaction.collectIsFocusedAsState()
    val destinationLabel = if (layout == YearLayout.COMPACT) "Show months" else "Compact view"
    val currentLayout = if (layout == YearLayout.COMPACT) "Compact" else "Months"

    Box(
        modifier = Modifier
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
            .semantics(mergeDescendants = true) { stateDescription = currentLayout }
            .padding(horizontal = 4.dp, vertical = 12.dp)
            .testTag("year-layout-toggle"),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = destinationLabel,
            style = type.secondary,
            color = colors.textPrimary,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SelectorRow(
    state: YearUiState,
    onSelectMetric: (Metric) -> Unit,
    onSelectEventType: (String) -> Unit,
) {
    val colors = PulseTheme.colors
    val type = PulseTheme.type
    when (state.mode) {
        YearMode.METRICS -> Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Metric.entries.forEach { metric ->
                ChoiceChip(
                    label = state.metricDefinitions
                        .firstOrNull { it.metric == metric }?.name ?: metric.wireKey,
                    selected = state.selectedMetric == metric,
                    onClick = { onSelectMetric(metric) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("year-metric-${metric.wireKey}"),
                )
            }
        }

        YearMode.EVENTS -> {
            if (state.eventTypes.isEmpty()) {
                Text(
                    text = "No event types",
                    style = type.secondary,
                    color = colors.textSecondary,
                )
            } else {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    state.eventTypes.forEach { eventType ->
                        ChoiceChip(
                            label = eventType.displayName,
                            selected = state.selectedEventTypeId == eventType.id,
                            onClick = { onSelectEventType(eventType.id) },
                            description = if (eventType.archived) {
                                "${eventType.displayName}, archived"
                            } else {
                                null
                            },
                            modifier = Modifier.testTag("year-event-${eventType.id}"),
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun YearLegendAndTotals(state: YearUiState) {
    val colors = PulseTheme.colors
    val type = PulseTheme.type
    val definition = state.selectedMetricDefinition

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = state.selectionName.uppercase(Locale.ROOT),
            style = type.section,
            color = colors.textSecondary,
            modifier = Modifier
                .testTag("year-legend-title")
                .semantics { heading() },
        )

        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            when (state.mode) {
                YearMode.METRICS -> {
                    for (score in 1..5) {
                        LegendItem(
                            color = colors.ratingColor(state.selectedMetric, score),
                            label = score.toString(),
                            description = "Rating $score, ${definition.descriptorFor(score)}",
                            tag = "year-legend-rating-$score",
                        )
                    }
                }

                YearMode.EVENTS -> {
                    for (category in 1..5) {
                        val label = if (category == 5) "5+" else category.toString()
                        val description = if (category == 5) {
                            "5 or more occurrences"
                        } else {
                            "$category occurrence${if (category == 1) "" else "s"}"
                        }
                        LegendItem(
                            color = colors.eventCounts[category - 1],
                            label = label,
                            description = description,
                            tag = "year-legend-count-$category",
                        )
                    }
                }
            }
            LegendItem(
                color = colors.noRecord,
                label = "No data",
                description = "No data",
                tag = "year-legend-missing",
                slash = true,
            )
            LegendItem(
                color = colors.future,
                label = "Future",
                description = "Future",
                tag = "year-legend-future",
                outlined = true,
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(28.dp),
        ) {
            when (state.mode) {
                YearMode.METRICS -> {
                    SummaryValue(
                        label = "Included days",
                        value = dayCountLabel(state.selectedMetricSummary.includedDays),
                        labelTag = "year-total-days-label",
                        valueTag = "year-total-days",
                    )
                    SummaryValue(
                        label = "Annual mean",
                        value = state.annualMeanText,
                        labelTag = "year-total-value-label",
                        valueTag = "year-total-value",
                    )
                }

                YearMode.EVENTS -> {
                    SummaryValue(
                        label = "Distinct days",
                        value = dayCountLabel(state.selectedEventSummary.recordedDays),
                        labelTag = "year-total-days-label",
                        valueTag = "year-total-days",
                    )
                    SummaryValue(
                        label = "Occurrences",
                        value = state.selectedEventSummary.totalOccurrences.toString(),
                        labelTag = "year-total-value-label",
                        valueTag = "year-total-value",
                    )
                }
            }
        }
    }
}

private fun dayCountLabel(count: Int): String = if (count == 1) "1 day" else "$count days"

@Composable
private fun SummaryValue(
    label: String,
    value: String,
    labelTag: String,
    valueTag: String,
) {
    val colors = PulseTheme.colors
    val type = PulseTheme.type
    Column {
        Text(
            text = label,
            style = type.section,
            color = colors.textSecondary,
            modifier = Modifier.testTag(labelTag),
        )
        Text(
            text = value,
            style = type.body,
            color = colors.textPrimary,
            modifier = Modifier.testTag(valueTag),
        )
    }
}

@Composable
private fun LegendItem(
    color: Color,
    label: String,
    description: String,
    tag: String,
    slash: Boolean = false,
    outlined: Boolean = false,
) {
    val colors = PulseTheme.colors
    val type = PulseTheme.type
    Row(
        modifier = Modifier
            .testTag(tag)
            .semantics(mergeDescendants = true) { contentDescription = description },
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (slash) {
            Canvas(modifier = Modifier.size(10.dp)) {
                drawRect(color = color)
                drawLine(
                    color = colors.slash,
                    start = Offset(0f, size.height),
                    end = Offset(size.width, 0f),
                    strokeWidth = 1.2.dp.toPx(),
                )
            }
        } else {
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .background(color)
                    .then(if (outlined) Modifier.border(1.dp, colors.key) else Modifier),
            )
        }
        Text(
            text = label,
            style = type.secondary,
            color = colors.textSecondary,
        )
    }
}

private enum class MonthHeaderMode { FULL, NUMERIC, STACKED }

private data class MonthHeaderLayout(
    val mode: MonthHeaderMode,
    val gap: Dp,
    val columnWidth: Dp,
)

@Composable
private fun MonthsGrid(
    state: YearUiState,
    onSelectDate: (LocalDate) -> Unit,
    onOpenDay: (LocalDate, String?) -> Unit,
) {
    val colors = PulseTheme.colors
    val dimens = PulseTheme.dimens
    val type = PulseTheme.type
    val density = LocalDensity.current
    val textMeasurer = rememberTextMeasurer()
    val monthHeaderStyle = type.section
    val dayLabelStyle = remember(type.section) {
        type.section.copy(fontSize = 9.sp, lineHeight = 11.sp, letterSpacing = 0.sp)
    }
    val gapCandidates = remember(dimens.pixelGap) {
        (dimens.pixelGap.value.toInt() downTo 0).map { it.dp }.distinct()
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("year-grid-months"),
    ) {
        val availableWidth = maxWidth
        val gutterWidth = remember(dayLabelStyle, density) {
            (1..31).maxOf { day ->
                measuredWidth(textMeasurer, day.toString(), dayLabelStyle, density)
            }
        }
        val layout = remember(availableWidth, gutterWidth, monthHeaderStyle, density, gapCandidates) {
            chooseMonthHeaderLayout(
                availableWidth = availableWidth,
                gutterWidth = gutterWidth,
                gapCandidates = gapCandidates,
                style = monthHeaderStyle,
                textMeasurer = textMeasurer,
                density = density,
            )
        }
        val gap = layout.gap

        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(gap),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("year-month-header-row"),
                horizontalArrangement = Arrangement.spacedBy(gap),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Spacer(modifier = Modifier.width(gutterWidth))
                for (month in 1..12) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = layout.columnWidth)
                            .testTag("year-month-header-${month}")
                            .semantics(mergeDescendants = true) {
                                contentDescription = MONTH_NAMES[month - 1]
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = monthLabel(layout.mode, month),
                            style = monthHeaderStyle,
                            color = colors.textSecondary,
                            maxLines = if (layout.mode == MonthHeaderMode.STACKED) 2 else 1,
                            softWrap = layout.mode == MonthHeaderMode.STACKED,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
            for (day in 1..31) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("year-month-day-row-${day}"),
                    horizontalArrangement = Arrangement.spacedBy(gap),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier.width(gutterWidth),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        Text(
                            text = day.toString(),
                            style = dayLabelStyle,
                            color = colors.textSecondary,
                            maxLines = 1,
                            modifier = Modifier.testTag("year-day-label-${day}"),
                        )
                    }
                    for (month in 1..12) {
                        // Check the month length before constructing a date for this coordinate.
                        if (YearMonth.of(state.year, month).lengthOfMonth() < day) {
                            // Impossible dates stay as blank equal-width spacers with no semantics.
                            Spacer(
                                modifier = Modifier
                                    .weight(1f)
                                    .aspectRatio(1f),
                            )
                        } else {
                            val date = LocalDate.of(state.year, month, day)
                            YearDayCell(
                                date = date,
                                state = state,
                                onSelectDate = onSelectDate,
                                onOpenDay = onOpenDay,
                                modifier = Modifier
                                    .weight(1f)
                                    .aspectRatio(1f),
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun monthLabel(mode: MonthHeaderMode, month: Int): String = when (mode) {
    MonthHeaderMode.FULL -> MONTH_ABBREVIATIONS[month - 1]
    MonthHeaderMode.NUMERIC -> MONTH_NUMBERS[month - 1]
    MonthHeaderMode.STACKED -> MONTH_NUMBERS[month - 1]
        .map { digit -> digit.toString() }
        .joinToString("\n")
}

private fun measuredWidth(
    textMeasurer: TextMeasurer,
    text: String,
    style: TextStyle,
    density: Density,
): Dp = with(density) {
    textMeasurer.measure(
        text = text,
        style = style,
        maxLines = 1,
        softWrap = false,
    ).size.width.toDp()
}

private fun measuredMaxLineWidth(
    textMeasurer: TextMeasurer,
    text: String,
    style: TextStyle,
    density: Density,
): Dp = with(density) {
    textMeasurer.measure(
        text = text,
        style = style,
        softWrap = false,
    ).size.width.toDp()
}

private fun chooseMonthHeaderLayout(
    availableWidth: Dp,
    gutterWidth: Dp,
    gapCandidates: List<Dp>,
    style: TextStyle,
    textMeasurer: TextMeasurer,
    density: Density,
): MonthHeaderLayout {
    for (mode in MonthHeaderMode.entries) {
        for (gap in gapCandidates) {
            val remaining = availableWidth - gutterWidth - gap * 12
            if (remaining <= 0.dp) continue
            val columnWidth = remaining / 12
            val widestLabel = (1..12).maxOf { month ->
                measuredMaxLineWidth(
                    textMeasurer,
                    monthLabel(mode, month),
                    style,
                    density,
                )
            }
            if (widestLabel <= columnWidth) {
                return MonthHeaderLayout(mode = mode, gap = gap, columnWidth = columnWidth)
            }
        }
    }
    val fallbackGap = gapCandidates.lastOrNull() ?: 0.dp
    val remaining = (availableWidth - gutterWidth - fallbackGap * 12).coerceAtLeast(0.dp)
    return MonthHeaderLayout(
        mode = MonthHeaderMode.STACKED,
        gap = fallbackGap,
        columnWidth = remaining / 12,
    )
}

@Composable
private fun CompactGrid(
    state: YearUiState,
    onSelectDate: (LocalDate) -> Unit,
    onOpenDay: (LocalDate, String?) -> Unit,
) {
    val dimens = PulseTheme.dimens
    val gap = dimens.pixelGap
    val columns = 14
    val dates = remember(state.year) {
        (1..state.dayCount).map { dayOfYear -> LocalDate.ofYearDay(state.year, dayOfYear) }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("year-grid-compact"),
        verticalArrangement = Arrangement.spacedBy(gap),
    ) {
        dates.chunked(columns).forEach { rowDates ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(gap),
            ) {
                rowDates.forEach { date ->
                    YearDayCell(
                        date = date,
                        state = state,
                        onSelectDate = onSelectDate,
                        onOpenDay = onOpenDay,
                        modifier = Modifier
                            .weight(1f)
                            .aspectRatio(1f),
                    )
                }
                repeat(columns - rowDates.size) {
                    Spacer(
                        modifier = Modifier
                            .weight(1f)
                            .aspectRatio(1f),
                    )
                }
            }
        }
    }
}

@Composable
private fun YearDayCell(
    date: LocalDate,
    state: YearUiState,
    onSelectDate: (LocalDate) -> Unit,
    onOpenDay: (LocalDate, String?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = PulseTheme.colors
    val status = state.statusFor(date)
    val category = state.pixelCategoryFor(date)
    val fill = when (status) {
        YearDayStatus.FUTURE -> colors.future
        YearDayStatus.MISSING -> colors.noRecord
        YearDayStatus.RECORDED -> when (state.mode) {
            YearMode.METRICS -> colors.ratingColor(state.selectedMetric, category ?: 1)
            YearMode.EVENTS -> colors.eventCounts[((category ?: 1) - 1).coerceIn(0, 4)]
        }

        YearDayStatus.INVALID -> colors.menu
    }
    Canvas(
        modifier = modifier
            .testTag("year-cell-$date")
            .clickable(role = Role.Button, onClickLabel = "Open day") {
                onSelectDate(date)
                onOpenDay(date, state.selectedEventTypeId.takeIf { state.mode == YearMode.EVENTS })
            }
            .semantics { contentDescription = state.dayDescription(date) },
    ) {
        drawRect(color = fill)
        if (status == YearDayStatus.MISSING) {
            drawLine(
                color = colors.slash,
                start = Offset(0f, size.height),
                end = Offset(size.width, 0f),
                strokeWidth = 1.5.dp.toPx(),
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DateNavigationRow(
    state: YearUiState,
    onPreviousDay: () -> Unit,
    onNextDay: () -> Unit,
    onOpenDay: (LocalDate, String?) -> Unit,
) {
    val colors = PulseTheme.colors
    val type = PulseTheme.type
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        ActionButton(
            label = "‹",
            description = "Previous day",
            tag = "year-previous-day",
            onClick = onPreviousDay,
        )
        ActionButton(
            label = "›",
            description = "Next day",
            tag = "year-next-day",
            onClick = onNextDay,
        )
        Text(
            text = state.selectedDate.format(SELECTED_DATE_FORMAT),
            style = type.secondary,
            color = colors.textPrimary,
            modifier = Modifier.testTag("year-selected-date"),
        )
        ActionButton(
            label = "OPEN DAY",
            description = "Open day",
            tag = "year-open-day",
            onClick = { onOpenDay(state.selectedDate, state.selectedEventTypeId.takeIf { state.mode == YearMode.EVENTS }) },
        )
    }
}

@Composable
private fun ChoiceChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    description: String? = null,
) {
    val colors = PulseTheme.colors
    val dimens = PulseTheme.dimens
    val type = PulseTheme.type
    Box(
        modifier = modifier
            .heightIn(min = dimens.minTouch)
            .background(if (selected) colors.primaryAction else Color.Transparent)
            .border(1.dp, if (selected) colors.primaryAction else colors.key)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics {
                this.selected = selected
                if (description != null) contentDescription = description
            }
            .padding(horizontal = 10.dp, vertical = 4.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = type.section,
            color = if (selected) colors.textInverse else colors.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun ActionButton(
    label: String,
    description: String,
    tag: String,
    onClick: () -> Unit,
) {
    val colors = PulseTheme.colors
    val dimens = PulseTheme.dimens
    val type = PulseTheme.type
    Box(
        modifier = Modifier
            .heightIn(min = dimens.minTouch)
            .border(1.dp, colors.key)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description }
            .testTag(tag)
            .padding(horizontal = 12.dp, vertical = 4.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = type.section,
            color = colors.textPrimary,
            maxLines = 1,
        )
    }
}
