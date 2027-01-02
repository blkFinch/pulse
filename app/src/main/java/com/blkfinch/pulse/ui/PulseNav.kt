package com.blkfinch.pulse.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import com.blkfinch.pulse.ui.inspect.InspectScreen
import com.blkfinch.pulse.ui.inspect.InspectViewModel
import com.blkfinch.pulse.ui.records.DailyRecordsScreen
import com.blkfinch.pulse.ui.settings.MetricsSettingsScreen
import com.blkfinch.pulse.ui.settings.SettingsScreen
import com.blkfinch.pulse.ui.theme.PulseTheme
import com.blkfinch.pulse.ui.today.TodayScreen
import com.blkfinch.pulse.ui.today.TodayViewModel
import com.blkfinch.pulse.ui.year.YearScreen
import com.blkfinch.pulse.ui.year.YearViewModel
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private val PULSE_DATE_FORMAT: DateTimeFormatter =
    DateTimeFormatter.ofPattern("EEE, d MMM yyyy", Locale.US)

@Composable
fun PulseNav() {
    val application = LocalContext.current.applicationContext as PulseApplication
    PulseNav(application.repository, application.pulseClock)
}

@Composable
internal fun PulseNav(repository: PulseRepository, pulseClock: PulseClock) {
    val todayViewModel: TodayViewModel = viewModel(
        factory = TodayViewModel.factory(repository, pulseClock),
    )
    val captureViewModel: CaptureViewModel = viewModel(
        factory = CaptureViewModel.factory(repository, closeOnSave = false),
    )
    val yearViewModel: YearViewModel = viewModel(
        factory = YearViewModel.factory(repository, pulseClock),
    )
    val snapshotExporter = remember(repository) { SnapshotExporter(repository) }

    PulseClockEffect(pulseClock)

    val todayState by todayViewModel.uiState.collectAsStateWithLifecycle()
    val captureState by captureViewModel.uiState.collectAsStateWithLifecycle()
    val yearState by yearViewModel.uiState.collectAsStateWithLifecycle()
    val todayScroll = rememberScrollState()
    val yearScroll = rememberScrollState()
    var destination by rememberSaveable { mutableStateOf(TodayDestination.Today) }
    var selectedTab by rememberSaveable { mutableStateOf(MainTab.Today) }
    var inspectDate by rememberSaveable { mutableStateOf<String?>(null) }
    var inspectEventTypeId by rememberSaveable { mutableStateOf<String?>(null) }
    var inspectNavigationId by rememberSaveable { androidx.compose.runtime.mutableIntStateOf(0) }
    val backToToday = { destination = TodayDestination.Today }
    BackHandler(destination != TodayDestination.Today || inspectDate != null) {
        if (inspectDate != null) {
            inspectDate = null
            inspectEventTypeId = null
            selectedTab = MainTab.Year
        } else {
            if (destination == TodayDestination.ManageEventTypes) {
                destination = TodayDestination.Settings
            } else {
                backToToday()
            }
        }
    }

    inspectDate?.let { dateValue ->
        val date = LocalDate.parse(dateValue)
        val inspectViewModel: InspectViewModel = viewModel(
            key = "inspect-$inspectNavigationId-$dateValue-${inspectEventTypeId.orEmpty()}",
            factory = InspectViewModel.factory(repository, date, inspectEventTypeId),
        )
        InspectScreen(
            viewModel = inspectViewModel,
            onBack = {
                inspectDate = null
                inspectEventTypeId = null
                selectedTab = MainTab.Year
            },
            onEventMutationSucceeded = captureViewModel::onEventMutationSucceeded,
        )
        return
    }

    when (destination) {
        TodayDestination.ManageEventTypes -> {
            ManageEventTypesScreen(
                repository,
                onBack = { destination = TodayDestination.Settings },
            )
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
                onOpenEventTypes = { destination = TodayDestination.ManageEventTypes },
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
            .verticalScroll(if (selectedTab == MainTab.Today) todayScroll else yearScroll),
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

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Bottom,
        ) {
            TabButton(
                label = stringResource(R.string.today_title),
                tag = "today-tab",
                selected = selectedTab == MainTab.Today,
                onClick = { selectedTab = MainTab.Today },
                modifier = Modifier.weight(1f),
            )
            TabButton(
                label = stringResource(R.string.year_title),
                tag = "year-tab",
                selected = selectedTab == MainTab.Year,
                onClick = { selectedTab = MainTab.Year },
                modifier = Modifier.weight(1f),
            )
            Spacer(
                modifier = Modifier
                    .weight(1f)
            )
        }

        Spacer(
            modifier = Modifier
                .fillMaxWidth()
                .height(dimens.ruleWidth)
                .background(colors.primaryAction),
        )

        when (selectedTab) {
            MainTab.Today -> TodayScreen(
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
                    )
                    TextButton(
                        onClick = { destination = TodayDestination.DailyRecords },
                        modifier = Modifier
                            .padding(horizontal = dimens.gutter)
                            .heightIn(min = dimens.minTouch),
                    ) { Text("Daily records") }
                },
            )

            MainTab.Year -> {
                YearScreen(
                    state = yearState,
                    onPreviousYear = yearViewModel::previousYear,
                    onNextYear = yearViewModel::nextYear,
                    onSelectMode = yearViewModel::selectMode,
                    onSelectMetric = yearViewModel::selectMetric,
                    onSelectEventType = yearViewModel::selectEventType,
                    onSelectLayout = yearViewModel::selectLayout,
                    onSelectDate = yearViewModel::selectDate,
                    onPreviousDay = yearViewModel::previousDay,
                    onNextDay = yearViewModel::nextDay,
                    onOpenDay = { date, eventTypeId ->
                        inspectNavigationId += 1
                        inspectEventTypeId = eventTypeId
                        inspectDate = date.toString()
                    },
                )
            }
        }
    }
}

@Composable
private fun TabButton(
    label: String,
    tag: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = PulseTheme.colors
    val dimens = PulseTheme.dimens
    val type = PulseTheme.type
    Box(
        modifier = modifier
            .heightIn(min = dimens.minTouch)
            .background(if (selected) colors.primaryAction else colors.menu)
            .clickable(role = Role.Button, onClick = onClick)
            .testTag(tag)
            .semantics { this.selected = selected }
            .padding(horizontal = dimens.gutter, vertical = 12.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Text(
            text = label.uppercase(Locale.ROOT),
            style = type.tab,
            color = if (selected) colors.textInverse else colors.textSecondary,
        )
    }
}

private enum class TodayDestination { Today, ManageEventTypes, DailyRecords, Settings, Metrics }

private enum class MainTab { Today, Year }
