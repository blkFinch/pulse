package com.blkfinch.pulse.ui.capture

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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.blkfinch.pulse.R
import com.blkfinch.pulse.domain.Metric
import com.blkfinch.pulse.domain.MetricDefinition
import com.blkfinch.pulse.domain.definitionFor
import com.blkfinch.pulse.ui.theme.PulseTheme
import java.time.LocalTime
import java.time.format.DateTimeFormatter

private val SAVE_TIME_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CaptureForm(
    state: CaptureUiState,
    currentTime: LocalTime,
    onToggleRating: (Metric, Int) -> Unit,
    onClearRating: (Metric) -> Unit,
    onSave: () -> Unit,
    modifier: Modifier = Modifier,
    eventContent: @Composable () -> Unit = {},
) {
    val colors = PulseTheme.colors
    val dimens = PulseTheme.dimens
    val type = PulseTheme.type

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(colors.capture)
            .padding(vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Metric.entries.forEach { metric ->
            val definition = state.metricDefinitions?.definitionFor(metric) ?: return@forEach
            RatingRow(
                metric = metric,
                definition = definition,
                selectedScore = state.draft.ratingFor(metric),
                enabled = state.canEditRatings,
                onToggle = { score -> onToggleRating(metric, score) },
                onClear = { onClearRating(metric) },
            )
        }

        val saveInteraction = remember { MutableInteractionSource() }
        val saveFocused by saveInteraction.collectIsFocusedAsState()
        val saveBackground = if (state.canSave) colors.primaryAction else colors.disabledAction
        val saveContentColor = if (state.canSave) colors.textInverse else colors.textDisabled
        val saveLabel = stringResource(
            if (state.isSaving) R.string.saving_check_in else R.string.save_check_in,
        )

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = dimens.minTouch)
                .background(saveBackground)
                .testTag("capture-save")
                .then(
                    if (saveFocused) {
                        Modifier.border(2.dp, colors.textPrimary)
                    } else {
                        Modifier
                    },
                )
                .clickable(
                    interactionSource = saveInteraction,
                    indication = LocalIndication.current,
                    enabled = state.canSave,
                    role = Role.Button,
                    onClick = onSave,
                )
                .padding(horizontal = dimens.gutter, vertical = 12.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = saveLabel,
                    style = type.action,
                    color = saveContentColor,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = currentTime.format(SAVE_TIME_FORMAT),
                    style = type.action.copy(fontWeight = FontWeight.Medium),
                    color = saveContentColor,
                )
            }
        }

        if (state.errorMessage != null) {
            Text(
                text = state.errorMessage,
                style = type.secondary,
                color = colors.textPrimary,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = dimens.gutter)
                    .semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
        eventContent()
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RatingRow(
    metric: Metric,
    definition: MetricDefinition,
    selectedScore: Int?,
    enabled: Boolean,
    onToggle: (Int) -> Unit,
    onClear: () -> Unit,
) {
    val colors = PulseTheme.colors
    val dimens = PulseTheme.dimens
    val type = PulseTheme.type

    Column(modifier = Modifier.fillMaxWidth()) {
        FlowRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = dimens.gutter)
                .heightIn(min = 20.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = definition.name,
                style = type.body.copy(fontWeight = FontWeight.SemiBold),
                color = colors.textPrimary,
            )
            if (selectedScore != null) {
                Text(
                    text = "$selectedScore · ${definition.descriptorFor(selectedScore)}",
                    style = type.secondary,
                    color = colors.textPrimary,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
            }
        }

        Spacer(modifier = Modifier.height(7.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(dimens.keyGap),
        ) {
            for (score in 1..5) {
                val isSelected = selectedScore == score
                val isDimmed = selectedScore != null && !isSelected
                val descriptor = definition.descriptorFor(score)
                val blockColor = colors.ratingColor(metric, score)
                val interaction = remember(metric, score) { MutableInteractionSource() }
                val isFocused by interaction.collectIsFocusedAsState()

                val description = if (isSelected) {
                    "${definition.name}, $score of 5, $descriptor, selected"
                } else {
                    "${definition.name}, $score of 5, $descriptor"
                }
                val clickLabel = if (isSelected) {
                    "Clear ${definition.name} rating"
                } else {
                    "Select ${definition.name} $score of 5, $descriptor"
                }
                val clearActionLabel = "Clear ${definition.name}"

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(dimens.ratingHeight)
                        .semantics {
                            contentDescription = description
                            selected = isSelected
                            if (isSelected) {
                                customActions = listOf(
                                    CustomAccessibilityAction(label = clearActionLabel) {
                                        if (enabled) onClear()
                                        enabled
                                    },
                                )
                            }
                        }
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
                            enabled = enabled,
                            onClickLabel = clickLabel,
                            role = Role.Button,
                            onClick = { onToggle(score) },
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(dimens.ratingHeight)
                            .padding(vertical = if (isDimmed) dimens.ratingInset else 0.dp)
                            .alpha(if (isDimmed) 0.48f else 1f)
                            .background(blockColor),
                    )
                }
            }
        }
    }
}
