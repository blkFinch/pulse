package com.blkfinch.pulse.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.blkfinch.pulse.PulseApplication
import com.blkfinch.pulse.R
import com.blkfinch.pulse.data.PulseRepository
import com.blkfinch.pulse.data.export.SnapshotExporter
import com.blkfinch.pulse.time.PulseClock
import com.blkfinch.pulse.time.PulseClockEffect
import com.blkfinch.pulse.ui.capture.CaptureEvents
import com.blkfinch.pulse.ui.capture.CaptureViewModel
import com.blkfinch.pulse.ui.events.ManageEventTypesScreen
import com.blkfinch.pulse.ui.records.DailyRecordsScreen
import com.blkfinch.pulse.ui.settings.MetricsSettingsScreen
import com.blkfinch.pulse.ui.settings.SettingsScreen
import com.blkfinch.pulse.ui.theme.PulseTheme
import com.blkfinch.pulse.ui.today.TodayScreen
import com.blkfinch.pulse.ui.today.TodayViewModel
import java.time.format.DateTimeFormatter
import java.util.Locale

private val PULSE_DATE_FORMAT: DateTimeFormatter =
    DateTimeFormatter.ofPattern("EEE, d MMM yyyy", Locale.US)

@Composable
fun PulseNav() {
    val application = LocalContext.current.applicationContext as PulseApplication
    PulseNav(application.repository, application.pulseClock)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PulseNav(repository: PulseRepository, pulseClock: PulseClock) {
    val todayViewModel: TodayViewModel = viewModel(
        factory = TodayViewModel.factory(repository, pulseClock),
    )
    val captureViewModel: CaptureViewModel = viewModel(
        factory = CaptureViewModel.factory(repository, closeOnSave = false),
    )
    val snapshotExporter = remember(repository) { SnapshotExporter(repository) }

    PulseClockEffect(pulseClock)

    val todayState by todayViewModel.uiState.collectAsStateWithLifecycle()
    val captureState by captureViewModel.uiState.collectAsStateWithLifecycle()
    val todayScroll = rememberScrollState()
    var destination by rememberSaveable { mutableStateOf(TodayDestination.Today) }
    val backToToday = { destination = TodayDestination.Today }
    BackHandler(destination != TodayDestination.Today, onBack = backToToday)

    when (destination) {
        TodayDestination.ManageEventTypes -> {
            ManageEventTypesScreen(repository, onBack = backToToday)
            return
        }
        TodayDestination.DailyRecords -> {
            DailyRecordsScreen(
                repository,
                todayState.date,
                onBack = backToToday,
                onEventMutationSucceeded = captureViewModel::onEventMutationSucceeded,
            )
            return
        }
        TodayDestination.Settings -> {
            SettingsScreen(
                exporter = snapshotExporter,
                onBack = backToToday,
                onOpenMetrics = { destination = TodayDestination.Metrics },
            )
            return
        }
        TodayDestination.Metrics -> {
            MetricsSettingsScreen(
                repository = repository,
                onBack = { destination = TodayDestination.Settings },
            )
            return
        }
        TodayDestination.Today -> Unit
    }
    val colors = PulseTheme.colors
    val dimens = PulseTheme.dimens
    val type = PulseTheme.type

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.menu)
            .safeDrawingPadding()
            .verticalScroll(todayScroll),
    ) {
        FlowRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = dimens.gutter)
                .padding(top = 14.dp, bottom = 17.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalArrangement = Arrangement.spacedBy(4.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.app_name).uppercase(Locale.ROOT),
                style = type.brand,
                color = colors.textPrimary,
                modifier = Modifier.semantics { heading() },
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = todayState.date.format(PULSE_DATE_FORMAT),
                    style = type.secondary,
                    color = colors.textSecondary,
                )
                Box(
                    modifier = Modifier
                        // Keep the header row no taller than the brand line so Today still fits
                        // through Save at default scale.
                        .heightIn(min = 32.dp)
                        .clickable(role = Role.Button, onClick = { destination = TodayDestination.Settings })
                        .padding(horizontal = 4.dp)
                        .testTag("settings-action"),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "SETTINGS",
                        style = type.section,
                        color = colors.textSecondary,
                    )
                }
            }
        }

        // Reveal Year and Rhythm tabs as those milestones ship.
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Bottom,
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = dimens.minTouch)
                    .background(colors.primaryAction)
                    .testTag("today-tab")
                    .semantics { selected = true }
                    .padding(horizontal = dimens.gutter, vertical = 12.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                Text(
                    text = stringResource(R.string.today_title).uppercase(Locale.ROOT),
                    style = type.tab,
                    color = colors.textInverse,
                )
            }
            Spacer(
                modifier = Modifier
                    .weight(2f)
                    .height(dimens.ruleWidth)
                    .background(colors.primaryAction),
            )
        }

        TodayScreen(
            todayState = todayState,
            captureState = captureState,
            onToggleHistory = todayViewModel::toggleHistory,
            onToggleRating = captureViewModel::toggleRating,
            onClearRating = captureViewModel::clearRating,
            onSave = captureViewModel::save,
            onDismissSavedFeedback = captureViewModel::dismissSavedFeedback,
            eventContent = {
                CaptureEvents(
                    state = captureState,
                    viewModel = captureViewModel,
                    onManage = { destination = TodayDestination.ManageEventTypes },
                )
                TextButton(
                    onClick = { destination = TodayDestination.DailyRecords },
                    modifier = Modifier
                        .padding(horizontal = dimens.gutter)
                        .heightIn(min = dimens.minTouch),
                ) { Text("Daily records") }
            },
        )
    }
}

private enum class TodayDestination { Today, ManageEventTypes, DailyRecords, Settings, Metrics }
