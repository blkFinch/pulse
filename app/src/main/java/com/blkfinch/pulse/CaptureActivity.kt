package com.blkfinch.pulse

import android.os.Bundle
import androidx.activity.compose.BackHandler
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.blkfinch.pulse.data.PulseRepository
import com.blkfinch.pulse.time.PulseClock
import com.blkfinch.pulse.time.PulseClockEffect
import com.blkfinch.pulse.ui.capture.CaptureEvents
import com.blkfinch.pulse.ui.capture.CaptureScreen
import com.blkfinch.pulse.ui.capture.CaptureViewModel
import com.blkfinch.pulse.ui.events.ManageEventTypesScreen
import com.blkfinch.pulse.ui.theme.PulseTheme

class CaptureActivity : ComponentActivity() {
    private val viewModel: CaptureViewModel by viewModels {
        val repository = (application as PulseApplication).repository
        CaptureViewModel.factory(repository = repository, closeOnSave = true)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        setContent {
            val app = application as PulseApplication
            DedicatedCapture(app.pulseClock, viewModel, app.repository) { saved ->
                setResult(if (saved) RESULT_OK else RESULT_CANCELED)
                finish()
            }
        }
    }
}

@Composable
internal fun DedicatedCapture(
    pulseClock: PulseClock,
    viewModel: CaptureViewModel,
    repository: PulseRepository? = null,
    onClose: (saved: Boolean) -> Unit,
) {
    PulseClockEffect(pulseClock)
    val moment by pulseClock.moment.collectAsStateWithLifecycle()
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val writing = state.isSaving || state.pendingEventWrites > 0 || state.undoInProgress
    val readyToClose = state.shouldClose && !writing && state.eventFailure == null
    val closeEnabled = !writing && !state.shouldClose
    val scrollState = rememberScrollState()
    var managing by rememberSaveable { mutableStateOf(false) }
    BackHandler(managing) { managing = false }
    BackHandler(!closeEnabled && !managing) {}
    LaunchedEffect(readyToClose) {
        if (readyToClose) {
            viewModel.onCloseHandled()
            onClose(true)
        }
    }
    PulseTheme {
        if (managing && repository != null) {
            ManageEventTypesScreen(repository, onBack = { managing = false })
        } else CaptureScreen(
            date = moment.date,
            currentTime = moment.time,
            state = state,
            onToggleRating = viewModel::toggleRating,
            onClearRating = viewModel::clearRating,
            onSave = viewModel::save,
            onClose = { onClose(false) },
            closeEnabled = closeEnabled,
            scrollState = scrollState,
            eventContent = {
                if (repository != null) {
                    CaptureEvents(
                        state = state,
                        viewModel = viewModel,
                        onManage = { managing = true },
                        enabled = !state.isSaving,
                    )
                }
            },
        )
    }
}
