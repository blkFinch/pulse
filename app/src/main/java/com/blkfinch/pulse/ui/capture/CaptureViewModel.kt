package com.blkfinch.pulse.ui.capture

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.blkfinch.pulse.data.CheckInEntity
import com.blkfinch.pulse.data.EventEntity
import com.blkfinch.pulse.data.EventTypeEntity
import com.blkfinch.pulse.data.PulseRepository
import com.blkfinch.pulse.domain.Metric
import com.blkfinch.pulse.domain.MetricDefinition
import java.time.LocalTime
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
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
    val pendingEventWrites: Int = 0,
    val undoInProgress: Boolean = false,
    val loggedEvent: LoggedEvent? = null,
    val eventFailure: EventFailure? = null,
    val metricDefinitions: List<MetricDefinition>? = null,
) {
    val canEditRatings: Boolean get() = !isSaving && !shouldClose
    val canSave: Boolean get() = draft.hasSelection && canEditRatings
}

data class LoggedEvent(val id: String, val name: String, val time: LocalTime)

sealed interface EventFailure {
    data class Log(val type: EventTypeEntity) : EventFailure
    data class Undo(val event: LoggedEvent) : EventFailure
}

class CaptureViewModel(
    private val saver: CheckInSaver,
    private val closeOnSave: Boolean = false,
    private val repository: PulseRepository? = null,
    private val eventWriter: (suspend (String) -> EventEntity)? = repository?.let { it::logEvent },
    private val eventDeleter: (suspend (String) -> Unit)? = repository?.let { it::deleteEvent },
    metricDefinitionsFlow: Flow<List<MetricDefinition>>? = repository?.observeMetricDefinitions(),
) : ViewModel() {
    private val _uiState = MutableStateFlow(CaptureUiState())
    val uiState: StateFlow<CaptureUiState> = _uiState.asStateFlow()
    val eventTypes: StateFlow<List<EventTypeEntity>?> = repository?.observeEventTypes()
        ?.map<List<EventTypeEntity>, List<EventTypeEntity>?> { it }
        ?.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
        ?: MutableStateFlow<List<EventTypeEntity>?>(emptyList())

    init {
        metricDefinitionsFlow?.let { flow ->
            viewModelScope.launch {
                flow.collect { definitions ->
                    _uiState.update { it.copy(metricDefinitions = definitions) }
                }
            }
        }
    }

    fun retryEventFailure(failure: EventFailure) {
        when (failure) {
            is EventFailure.Log -> logEvent(failure.type, retry = failure)
            is EventFailure.Undo -> undoEvent(failure.event, retry = failure)
        }
    }

    fun logEvent(type: EventTypeEntity) = logEvent(type, retry = null)

    private fun logEvent(type: EventTypeEntity, retry: EventFailure.Log?) {
        val write = eventWriter ?: return
        _uiState.update { state ->
            if (retry != null && state.eventFailure !== retry) return
            state.copy(
                pendingEventWrites = state.pendingEventWrites + 1,
                eventFailure = state.eventFailure.takeUnless { it == EventFailure.Log(type) },
            )
        }
        viewModelScope.launch {
            try {
                val event = write(type.id)
                _uiState.update {
                    it.copy(loggedEvent = LoggedEvent(event.id, type.displayName, event.observation.localTime))
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                _uiState.update { it.copy(eventFailure = EventFailure.Log(type)) }
            } finally {
                _uiState.update { it.copy(pendingEventWrites = it.pendingEventWrites - 1) }
            }
        }
    }

    fun undoEvent(event: LoggedEvent) = undoEvent(event, retry = null)

    private fun undoEvent(event: LoggedEvent, retry: EventFailure.Undo?) {
        val delete = eventDeleter ?: return
        _uiState.update { state ->
            if (state.undoInProgress || (retry != null && state.eventFailure !== retry)) return
            state.copy(
                undoInProgress = true,
                eventFailure = state.eventFailure.takeUnless { it == EventFailure.Undo(event) },
            )
        }
        viewModelScope.launch {
            try {
                delete(event.id)
                onEventMutationSucceeded(event.id)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                _uiState.update { it.copy(eventFailure = EventFailure.Undo(event)) }
            } finally {
                _uiState.update { it.copy(undoInProgress = false) }
            }
        }
    }

    fun dismissEventFailure() {
        _uiState.update { it.copy(eventFailure = null) }
    }

    internal fun onEventMutationSucceeded(id: String) {
        _uiState.update { state ->
            state.copy(
                loggedEvent = state.loggedEvent?.takeUnless { it.id == id },
                eventFailure = state.eventFailure?.takeUnless { it is EventFailure.Undo && it.event.id == id },
            )
        }
    }

    fun toggleRating(metric: Metric, score: Int) {
        require(score in 1..5) { "Rating must be between 1 and 5." }
        _uiState.update { state ->
            if (!state.canEditRatings) {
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
            if (!state.canEditRatings) {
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

    fun dismissEventFeedback(eventId: String) {
        _uiState.update { state ->
            if (state.loggedEvent?.id == eventId)
                state.copy(loggedEvent = null)
            else state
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
                return CaptureViewModel(saver = saver, closeOnSave = closeOnSave, repository = repository) as T
            }
        }
    }
}
