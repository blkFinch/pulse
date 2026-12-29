package com.blkfinch.pulse

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.blkfinch.pulse.ui.capture.CaptureScreen
import com.blkfinch.pulse.ui.capture.CaptureViewModel
import com.blkfinch.pulse.ui.theme.PulseTheme
import java.time.LocalDate
import java.time.LocalTime

class CaptureActivity : ComponentActivity() {
    private val viewModel: CaptureViewModel by viewModels {
        val repository = (application as PulseApplication).repository
        CaptureViewModel.factory(repository = repository, closeOnSave = true)
    }

    private var currentDate by mutableStateOf(LocalDate.now())
    private var currentTime by mutableStateOf(LocalTime.now())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        setContent {
            val state by viewModel.uiState.collectAsStateWithLifecycle()
            LaunchedEffect(state.shouldClose) {
                if (state.shouldClose) {
                    viewModel.onCloseHandled()
                    setResult(RESULT_OK)
                    finish()
                }
            }
            PulseTheme {
                CaptureScreen(
                    date = currentDate,
                    currentTime = currentTime,
                    state = state,
                    onToggleRating = viewModel::toggleRating,
                    onClearRating = viewModel::clearRating,
                    onSave = viewModel::save,
                    onClose = {
                        setResult(RESULT_CANCELED)
                        finish()
                    },
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        currentDate = LocalDate.now()
        currentTime = LocalTime.now()
    }
}
