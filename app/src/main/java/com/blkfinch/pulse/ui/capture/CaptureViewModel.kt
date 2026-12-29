package com.blkfinch.pulse.ui.capture

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.blkfinch.pulse.data.CheckInEntity
import com.blkfinch.pulse.data.PulseRepository
import com.blkfinch.pulse.domain.Metric
import java.time.LocalTime
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

fun interface CheckInSaver {
    suspend fun save(mood: Int?, energy: Int?, libido: Int?): CheckInEntity
}

data class CaptureDraft(
    val mood: Int? = null,
    val energy: Int? = null,
    val libido: Int? = null,
) {
    val hasSelection: Boolean get() = mood != null || energy != null || libido != null

    fun ratingFor(metric: Metric): Int? = when (metric) {
        Metric.MOOD -> mood
        Metric.ENERGY -> energy
        Metric.LIBIDO -> libido
    }

    fun withToggle(metric: Metric, score: Int): CaptureDraft {
        require(score in 1..5) { "Rating must be between 1 and 5." }
        val next = if (ratingFor(metric) == score) null else score
        return when (metric) {
            Metric.MOOD -> copy(mood = next)
            Metric.ENERGY -> copy(energy = next)
            Metric.LIBIDO -> copy(libido = next)
        }
    }

    fun withCleared(metric: Metric): CaptureDraft = when (metric) {
        Metric.MOOD -> copy(mood = null)
        Metric.ENERGY -> copy(energy = null)
        Metric.LIBIDO -> copy(libido = null)
    }
}

data class CaptureUiState(
    val draft: CaptureDraft = CaptureDraft(),
    val isSaving: Boolean = false,
    val errorMessage: String? = null,
    val savedCount: Int = 0,
    val lastSavedAt: LocalTime? = null,
    val shouldClose: Boolean = false,
) {
    val canSave: Boolean get() = draft.hasSelection && !isSaving
}

class CaptureViewModel(
    private val saver: CheckInSaver,
    private val closeOnSave: Boolean = false,
) : ViewModel() {
    private val _uiState = MutableStateFlow(CaptureUiState())
    val uiState: StateFlow<CaptureUiState> = _uiState.asStateFlow()

    fun toggleRating(metric: Metric, score: Int) {
        require(score in 1..5) { "Rating must be between 1 and 5." }
        _uiState.update { state ->
            if (state.isSaving) {
                state
            } else {
                state.copy(
                    draft = state.draft.withToggle(metric, score),
                    errorMessage = null,
                    lastSavedAt = null,
                )
            }
        }
    }

    fun clearRating(metric: Metric) {
        _uiState.update { state ->
            if (state.isSaving) {
                state
            } else {
                state.copy(
                    draft = state.draft.withCleared(metric),
                    errorMessage = null,
                )
            }
        }
    }

    fun save() {
        var snapshot: CaptureDraft? = null
        _uiState.update { state ->
            if (!state.canSave) {
                state
            } else {
                snapshot = state.draft
                state.copy(isSaving = true, errorMessage = null, lastSavedAt = null)
            }
        }
        val draftToSave = snapshot ?: return
        viewModelScope.launch {
            try {
                val saved = saver.save(draftToSave.mood, draftToSave.energy, draftToSave.libido)
                _uiState.update { state ->
                    state.copy(
                        draft = CaptureDraft(),
                        isSaving = false,
                        errorMessage = null,
                        savedCount = state.savedCount + 1,
                        lastSavedAt = saved.observation.localTime,
                        shouldClose = closeOnSave,
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                _uiState.update { state ->
                    state.copy(
                        isSaving = false,
                        errorMessage = SAVE_ERROR_MESSAGE,
                    )
                }
            }
        }
    }

    fun onCloseHandled() {
        _uiState.update { state ->
            if (state.shouldClose) state.copy(shouldClose = false) else state
        }
    }

    fun dismissSavedFeedback() {
        _uiState.update { state ->
            if (state.lastSavedAt != null) state.copy(lastSavedAt = null) else state
        }
    }

    companion object {
        const val SAVE_ERROR_MESSAGE =
            "Could not save check-in. Your selections are kept. Try again."

        fun factory(
            repository: PulseRepository,
            closeOnSave: Boolean,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                require(modelClass.isAssignableFrom(CaptureViewModel::class.java)) {
                    "Unsupported ViewModel class: ${modelClass.name}"
                }
                val saver = CheckInSaver { mood, energy, libido ->
                    repository.saveCheckIn(mood, energy, libido)
                }
                return CaptureViewModel(saver = saver, closeOnSave = closeOnSave) as T
            }
        }
    }
}
