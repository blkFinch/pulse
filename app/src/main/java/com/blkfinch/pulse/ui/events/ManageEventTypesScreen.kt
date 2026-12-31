package com.blkfinch.pulse.ui.events

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.blkfinch.pulse.data.EventTypeEntity
import com.blkfinch.pulse.data.EventTypeNameException
import com.blkfinch.pulse.data.PulseRepository
import com.blkfinch.pulse.ui.theme.PulseTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ManageEventTypesScreen(repository: PulseRepository, onBack: () -> Unit) {
    val model: ManageEventTypesViewModel = viewModel(
        factory = viewModelFactory { initializer { ManageEventTypesViewModel(repository) } },
    )
    val types by model.types.collectAsStateWithLifecycle()
    val state by model.state.collectAsStateWithLifecycle()
    val active = types.filterNot { it.archived }
    val archived = types.filter { it.archived }
    val colors = PulseTheme.colors
    val dimens = PulseTheme.dimens
    val type = PulseTheme.type
    BackHandler(state.busy) {}
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.menu)
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(dimens.gutter),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        TextButton(onClick = onBack, enabled = !state.busy, modifier = Modifier.heightIn(min = dimens.minTouch)) {
            Text("Back")
        }
        Text("Event types", style = type.brand, modifier = Modifier.semantics { heading() })
        TextButton(
            onClick = { model.openNameEditor(null) },
            enabled = !state.busy,
            modifier = Modifier.heightIn(min = dimens.minTouch),
        ) { Text("Add event type") }
        if (active.isEmpty()) Text("No active event types", style = type.secondary)
        active.forEachIndexed { index, eventType ->
            key(eventType.id) {
                EventTypeRow(eventType, index > 0, index < active.lastIndex, state, model)
            }
        }
        if (archived.isNotEmpty()) {
            Text("ARCHIVED", style = type.section, modifier = Modifier.semantics { heading() })
        }
        archived.forEach { eventType ->
            key(eventType.id) { EventTypeRow(eventType, false, false, state, model) }
        }
    }
    if (state.editingName) {
        AlertDialog(
            onDismissRequest = model::dismissNameEditor,
            title = { Text(if (state.typeId == null) "Add event type" else "Rename event type") },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    OutlinedTextField(
                        value = state.name,
                        onValueChange = model::changeName,
                        label = { Text("Name") },
                        singleLine = true,
                        enabled = !state.busy,
                        isError = state.error != null,
                        modifier = Modifier.fillMaxWidth().testTag("event-type-name"),
                    )
                    state.error?.let { EventTypeError(it) }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = model::saveName,
                    enabled = !state.busy,
                    modifier = Modifier.heightIn(min = dimens.minTouch),
                ) { Text("Save name") }
            },
            dismissButton = {
                TextButton(
                    onClick = model::dismissNameEditor,
                    enabled = !state.busy,
                    modifier = Modifier.heightIn(min = dimens.minTouch),
                ) { Text("Cancel") }
            },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EventTypeRow(
    eventType: EventTypeEntity,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    state: EventTypeEditState,
    model: ManageEventTypesViewModel,
) {
    val minTouch = PulseTheme.dimens.minTouch
    Column(Modifier.fillMaxWidth().testTag("event-type-${eventType.id}")) {
        Text(
            eventType.displayName,
            style = PulseTheme.type.event,
            color = PulseTheme.colors.textPrimary
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            TextButton(
                onClick = { model.openNameEditor(eventType) },
                enabled = !state.busy,
                modifier = Modifier.heightIn(min = minTouch),
            ) { Text("Rename") }
            TextButton(
                onClick = { model.toggleArchived(eventType) },
                enabled = !state.busy,
                modifier = Modifier.heightIn(min = minTouch),
            ) { Text(if (eventType.archived) "Reactivate" else "Archive") }
            if (!eventType.archived) {
                TextButton(
                    onClick = { model.move(eventType.id, -1) },
                    enabled = !state.busy && canMoveUp,
                    modifier = Modifier.heightIn(min = minTouch),
                ) { Text("Move up") }
                TextButton(
                    onClick = { model.move(eventType.id, 1) },
                    enabled = !state.busy && canMoveDown,
                    modifier = Modifier.heightIn(min = minTouch),
                ) { Text("Move down") }
            }
        }
        if (!state.editingName && state.typeId == eventType.id) {
            state.error?.let { EventTypeError(it) }
        }
        HorizontalDivider(modifier = Modifier.padding(bottom = 4.dp), color = PulseTheme.colors.key)
    }
}

@Composable
private fun EventTypeError(error: String) {
    Text(error, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
}

private data class EventTypeEditState(
    val editingName: Boolean = false,
    val typeId: String? = null,
    val name: String = "",
    val busy: Boolean = false,
    val error: String? = null,
)

private class ManageEventTypesViewModel(private val repository: PulseRepository) : ViewModel() {
    val types = repository.observeEventTypes()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val state = MutableStateFlow(EventTypeEditState())

    fun openNameEditor(eventType: EventTypeEntity?) {
        state.value = EventTypeEditState(true, eventType?.id, eventType?.displayName.orEmpty())
    }

    fun changeName(name: String) {
        state.value = state.value.copy(name = name, error = null)
    }

    fun dismissNameEditor() {
        if (!state.value.busy) state.value = EventTypeEditState()
    }

    fun saveName() {
        val editor = state.value
        mutate(editor) {
            val id = editor.typeId
            if (id == null) repository.createEventType(editor.name)
            else repository.renameEventType(id, editor.name)
        }
    }

    fun toggleArchived(type: EventTypeEntity) = mutate(EventTypeEditState(typeId = type.id)) {
        repository.setEventTypeArchived(type.id, !type.archived)
    }

    fun move(id: String, direction: Int) = mutate(EventTypeEditState(typeId = id)) {
        repository.moveEventType(id, direction)
    }

    private fun mutate(editor: EventTypeEditState, write: suspend () -> Unit) {
        if (state.value.busy) return
        state.value = editor.copy(busy = true, error = null)
        viewModelScope.launch {
            try {
                write()
                state.value = EventTypeEditState()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (invalid: EventTypeNameException) {
                state.value = editor.copy(error = invalid.message)
            } catch (_: Exception) {
                state.value = editor.copy(error = "Could not update event type. Try again.")
            }
        }
    }
}
