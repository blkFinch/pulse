package com.blkfinch.pulse.ui.capture

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.ScrollState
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.blkfinch.pulse.R
import com.blkfinch.pulse.domain.Metric
import com.blkfinch.pulse.ui.theme.PulseTheme
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

private val HEADER_DATE_FORMAT: DateTimeFormatter =
    DateTimeFormatter.ofPattern("EEE, d MMM yyyy", Locale.US)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CaptureScreen(
    date: LocalDate,
    currentTime: LocalTime,
    state: CaptureUiState,
    onToggleRating: (Metric, Int) -> Unit,
    onClearRating: (Metric) -> Unit,
    onSave: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    closeEnabled: Boolean = true,
    scrollState: ScrollState = rememberScrollState(),
    eventContent: @Composable () -> Unit = {},
) {
    val colors = PulseTheme.colors
    val dimens = PulseTheme.dimens
    val type = PulseTheme.type

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.menu)
            .safeDrawingPadding()
            .verticalScroll(scrollState),
    ) {
        FlowRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = dimens.gutter, vertical = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalArrangement = Arrangement.spacedBy(8.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            Column {
                Text(
                    text = stringResource(R.string.app_name).uppercase(Locale.ROOT),
                    style = type.brand,
                    color = colors.textPrimary,
                    modifier = Modifier.semantics { heading() },
                )
                Text(
                    text = date.format(HEADER_DATE_FORMAT),
                    style = type.secondary,
                    color = colors.textSecondary,
                )
            }

            val closeInteraction = remember { MutableInteractionSource() }
            val closeFocused by closeInteraction.collectIsFocusedAsState()
            Box(
                modifier = Modifier
                    .heightIn(min = dimens.minTouch)
                    .then(
                        if (closeFocused) {
                            Modifier.border(2.dp, colors.textPrimary)
                        } else {
                            Modifier
                        },
                    )
                    .clickable(
                        interactionSource = closeInteraction,
                        indication = LocalIndication.current,
                        enabled = closeEnabled,
                        role = Role.Button,
                        onClick = onClose,
                    )
                    .padding(horizontal = 12.dp, vertical = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(R.string.close),
                    style = type.secondary,
                    color = if (closeEnabled) colors.textSecondary else colors.textDisabled,
                )
            }
        }

        CaptureForm(
            state = state,
            currentTime = currentTime,
            onToggleRating = onToggleRating,
            onClearRating = onClearRating,
            onSave = onSave,
            eventContent = eventContent,
        )
    }
}
