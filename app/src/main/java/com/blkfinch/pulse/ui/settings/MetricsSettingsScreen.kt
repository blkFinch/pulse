package com.blkfinch.pulse.ui.settings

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
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.blkfinch.pulse.data.MetricDefinitionConfirmation
import com.blkfinch.pulse.data.MetricDefinitionUpdateException
import com.blkfinch.pulse.data.MetricDefinitionUpdateResult
import com.blkfinch.pulse.data.PulseRepository
import com.blkfinch.pulse.domain.DefaultMetricCatalog
import com.blkfinch.pulse.domain.Metric
import com.blkfinch.pulse.domain.MetricDefinition
import com.blkfinch.pulse.domain.MetricDefinitionField
import com.blkfinch.pulse.domain.MetricDefinitionValidationException
import com.blkfinch.pulse.domain.definitionFor
import com.blkfinch.pulse.ui.theme.PulseTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal data class MetricEditorState(
    val metric: Metric,
    val current: MetricDefinition,
    val name: String,
    val descriptors: List<String>,
    val errors: Map<MetricDefinitionField, String> = emptyMap(),
    val generalError: String? = null,
    val busy: Boolean = false,
)

internal data class MetricConfirmationState(
    val confirmation: MetricDefinitionConfirmation,
    val isReset: Boolean,
    val busy: Boolean = false,
    val error: String? = null,
)

internal data class MetricsSettingsUiState(
    val editor: MetricEditorState? = null,
    val confirmation: MetricConfirmationState? = null,
    val busyMetric: Metric? = null,
    val message: String? = null,
    val messageIsError: Boolean = false,
)

@Composable
internal fun MetricsSettingsScreen(repository: PulseRepository, onBack: () -> Unit) {
    val model: MetricsSettingsViewModel = viewModel(
        key = "metrics-settings-" + System.identityHashCode(repository),
        factory = viewModelFactory { initializer { MetricsSettingsViewModel(repository) } },
    )
    val definitions by model.definitions.collectAsStateWithLifecycle()
    val state by model.ui.collectAsStateWithLifecycle()
    val modalOpen = state.editor != null || state.confirmation != null
    val busy = state.busyMetric != null || state.editor?.busy == true || state.confirmation?.busy == true
    val colors = PulseTheme.colors
    val dimens = PulseTheme.dimens
    val type = PulseTheme.type

    BackHandler(enabled = !modalOpen && !busy) { onBack() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.menu)
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(dimens.gutter),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        TextButton(
            onClick = onBack,
            enabled = !busy && !modalOpen,
            modifier = Modifier.heightIn(min = dimens.minTouch),
        ) { Text("Back") }
        Text("Metrics", style = type.brand, modifier = Modifier.semantics { heading() })
        Text(
            "Change each slot name and its five score descriptions. Scores stay 1 to 5.",
            style = type.secondary,
            color = colors.textSecondary,
        )
        if (definitions == null) {
            Text("Loading metrics…", style = type.secondary, color = colors.textSecondary)
        } else {
            definitions.orEmpty().forEach { definition ->
                MetricSlotRow(
                    definition = definition,
                    enabled = !busy && !modalOpen,
                    onEdit = { model.openEditor(definition.metric) },
                    onReset = { model.requestReset(definition.metric, fromEditor = false) },
                )
            }
        }
        state.message?.let { message ->
            Text(
                text = message,
                style = type.secondary,
                color = if (state.messageIsError) colors.textPrimary else colors.textSecondary,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("metrics-status")
                    .semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
    }

    state.confirmation?.let { confirmation ->
        ConfirmationDialog(
            state = confirmation,
            onCancel = model::cancelConfirmation,
            onApply = model::applyConfirmation,
        )
    } ?: state.editor?.let { editor ->
        EditorDialog(
            state = editor,
            onNameChange = model::changeName,
            onDescriptorChange = model::changeDescriptor,
            onCancel = model::cancelEditor,
            onSave = model::saveEditor,
            onReset = { model.requestReset(editor.metric, fromEditor = true) },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MetricSlotRow(
    definition: MetricDefinition,
    enabled: Boolean,
    onEdit: () -> Unit,
    onReset: () -> Unit,
) {
    val colors = PulseTheme.colors
    val dimens = PulseTheme.dimens
    val type = PulseTheme.type
    val wireKey = definition.metric.wireKey
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("metric-slot-" + wireKey),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            text = definition.name,
            style = type.body,
            color = colors.textPrimary,
            modifier = Modifier.semantics { heading() },
        )
        for (score in 1..5) {
            Text(
                text = score.toString() + " · " + definition.descriptorFor(score),
                style = type.secondary,
                color = colors.textSecondary,
                modifier = Modifier.testTag("metric-slot-" + wireKey + "-descriptor-" + score),
            )
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            TextButton(
                onClick = onEdit,
                enabled = enabled,
                modifier = Modifier
                    .heightIn(min = dimens.minTouch)
                    .testTag("metric-edit-" + wireKey)
                    .semantics { contentDescription = "Edit " + definition.name },
            ) { Text("Edit") }
            TextButton(
                onClick = onReset,
                enabled = enabled,
                modifier = Modifier
                    .heightIn(min = dimens.minTouch)
                    .testTag("metric-reset-" + wireKey)
                    .semantics { contentDescription = "Reset " + definition.name + " to defaults" },
            ) { Text("Reset to defaults") }
        }
        HorizontalDivider(color = colors.key)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EditorDialog(
    state: MetricEditorState,
    onNameChange: (String) -> Unit,
    onDescriptorChange: (Int, String) -> Unit,
    onCancel: () -> Unit,
    onSave: () -> Unit,
    onReset: () -> Unit,
) {
    val colors = PulseTheme.colors
    val dimens = PulseTheme.dimens
    val type = PulseTheme.type
    val focusManager = LocalFocusManager.current
    val focusRequesters = remember(state.metric) { List(6) { FocusRequester() } }

    LaunchedEffect(state.metric) {
        withFrameNanos { }
        runCatching { focusRequesters[0].requestFocus() }
    }

    AlertDialog(
        onDismissRequest = { if (!state.busy) onCancel() },
        title = { Text("Edit " + state.current.name) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                MetricTextField(
                    value = state.name,
                    onValueChange = onNameChange,
                    label = "Name",
                    error = state.errors[MetricDefinitionField.NAME],
                    enabled = !state.busy,
                    tag = "metric-name",
                    errorTag = "metric-name-error",
                    focusRequester = focusRequesters[0],
                    imeAction = ImeAction.Next,
                    onImeAction = { focusRequesters[1].requestFocus() },
                )
                for (score in 1..5) {
                    val field = MetricDefinitionField.descriptor(score)
                    MetricTextField(
                        value = state.descriptors[score - 1],
                        onValueChange = { value -> onDescriptorChange(score - 1, value) },
                        label = "Score " + score + " descriptor",
                        error = state.errors[field],
                        enabled = !state.busy,
                        tag = "metric-descriptor-" + score,
                        errorTag = "metric-descriptor-" + score + "-error",
                        focusRequester = focusRequesters[score],
                        imeAction = if (score < 5) ImeAction.Next else ImeAction.Done,
                        onImeAction = {
                            if (score < 5) {
                                focusRequesters[score + 1].requestFocus()
                            } else {
                                focusManager.clearFocus()
                            }
                        },
                    )
                }
                state.generalError?.let { error ->
                    Text(
                        text = error,
                        style = type.secondary,
                        color = colors.textPrimary,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("metric-editor-error")
                            .semantics { liveRegion = LiveRegionMode.Polite },
                    )
                }
            }
        },
        confirmButton = {
            FlowRow(horizontalArrangement = Arrangement.End) {
                TextButton(
                    onClick = onCancel,
                    enabled = !state.busy,
                    modifier = Modifier
                        .heightIn(min = dimens.minTouch)
                        .testTag("metric-cancel-editor"),
                ) { Text("Cancel") }
                TextButton(
                    onClick = onReset,
                    enabled = !state.busy,
                    modifier = Modifier
                        .heightIn(min = dimens.minTouch)
                        .testTag("metric-reset-editor"),
                ) { Text("Reset to defaults") }
                TextButton(
                    onClick = onSave,
                    enabled = !state.busy,
                    modifier = Modifier
                        .heightIn(min = dimens.minTouch)
                        .testTag("metric-save"),
                ) { Text("Save") }
            }
        },
    )
}

@Composable
private fun MetricTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    error: String?,
    enabled: Boolean,
    tag: String,
    errorTag: String,
    focusRequester: FocusRequester,
    imeAction: ImeAction,
    onImeAction: () -> Unit,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        singleLine = true,
        enabled = enabled,
        isError = error != null,
        supportingText = error?.let {
            {
                Text(
                    text = it,
                    modifier = Modifier
                        .testTag(errorTag)
                        .semantics { liveRegion = LiveRegionMode.Polite },
                )
            }
        },
        keyboardOptions = KeyboardOptions(imeAction = imeAction),
        keyboardActions = KeyboardActions(
            onNext = { onImeAction() },
            onDone = { onImeAction() },
        ),
        modifier = Modifier
            .fillMaxWidth()
            .focusRequester(focusRequester)
            .testTag(tag + "-field"),
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ConfirmationDialog(
    state: MetricConfirmationState,
    onCancel: () -> Unit,
    onApply: () -> Unit,
) {
    val colors = PulseTheme.colors
    val dimens = PulseTheme.dimens
    val type = PulseTheme.type
    val review = state.confirmation

    AlertDialog(
        onDismissRequest = { if (!state.busy) onCancel() },
        title = { Text(if (state.isReset) "Reset to defaults?" else "Change metric labels?") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    "Current",
                    style = type.section,
                    color = colors.textSecondary,
                    modifier = Modifier.semantics { heading() },
                )
                DefinitionLabels(review.current, "confirm-current")
                Text(
                    "Proposed",
                    style = type.section,
                    color = colors.textSecondary,
                    modifier = Modifier.semantics { heading() },
                )
                DefinitionLabels(review.proposed, "confirm-proposed")
                Text(
                    "Past records for this slot will use the new name and descriptors. " +
                        "Recorded scores stay the same.",
                    style = type.secondary,
                    color = colors.textPrimary,
                )
                state.error?.let { error ->
                    Text(
                        text = error,
                        style = type.secondary,
                        color = colors.textPrimary,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("confirm-error")
                            .semantics { liveRegion = LiveRegionMode.Polite },
                    )
                }
            }
        },
        confirmButton = {
            FlowRow(horizontalArrangement = Arrangement.End) {
                TextButton(
                    onClick = onCancel,
                    enabled = !state.busy,
                    modifier = Modifier
                        .heightIn(min = dimens.minTouch)
                        .testTag("confirm-cancel"),
                ) { Text("Cancel") }
                TextButton(
                    onClick = onApply,
                    enabled = !state.busy,
                    modifier = Modifier
                        .heightIn(min = dimens.minTouch)
                        .testTag("confirm-apply"),
                ) { Text("Apply") }
            }
        },
    )
}

@Composable
private fun DefinitionLabels(definition: MetricDefinition, tagPrefix: String) {
    val colors = PulseTheme.colors
    val type = PulseTheme.type
    Text(
        text = definition.name,
        style = type.body,
        color = colors.textPrimary,
        modifier = Modifier.testTag(tagPrefix + "-name"),
    )
    for (score in 1..5) {
        Text(
            text = score.toString() + " · " + definition.descriptorFor(score),
            style = type.secondary,
            color = colors.textSecondary,
            modifier = Modifier.testTag(tagPrefix + "-" + score),
        )
    }
}

internal class MetricsSettingsViewModel(private val repository: PulseRepository) : ViewModel() {
    val definitions: StateFlow<List<MetricDefinition>?> = repository.observeMetricDefinitions()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val _ui = MutableStateFlow(MetricsSettingsUiState())
    val ui: StateFlow<MetricsSettingsUiState> = _ui.asStateFlow()

    fun openEditor(metric: Metric) {
        if (_ui.value.confirmation != null || _ui.value.busyMetric != null) return
        val current = definitions.value?.definitionFor(metric) ?: return
        _ui.update {
            it.copy(
                editor = MetricEditorState(
                    metric = metric,
                    current = current,
                    name = current.name,
                    descriptors = current.descriptors,
                ),
                message = null,
                messageIsError = false,
            )
        }
    }

    fun changeName(name: String) {
        _ui.update { state ->
            val editor = state.editor ?: return@update state
            state.copy(
                editor = editor.copy(
                    name = name,
                    errors = editor.errors - MetricDefinitionField.NAME,
                    generalError = null,
                ),
            )
        }
    }

    fun changeDescriptor(index: Int, value: String) {
        val field = MetricDefinitionField.descriptor(index + 1)
        _ui.update { state ->
            val editor = state.editor ?: return@update state
            val descriptors = editor.descriptors.toMutableList().also { it[index] = value }
            state.copy(
                editor = editor.copy(
                    descriptors = descriptors,
                    errors = editor.errors - field,
                    generalError = null,
                ),
            )
        }
    }

    fun cancelEditor() {
        _ui.update { state ->
            if (state.editor?.busy == true) state
            else state.copy(editor = null, message = null, messageIsError = false)
        }
    }

    fun saveEditor() {
        val editor = _ui.value.editor ?: return
        if (editor.busy || _ui.value.confirmation != null) return
        val validation = validateMetricEditorFields(editor.metric, editor.name, editor.descriptors)
        if (validation.definition == null) {
            _ui.update { it.copy(editor = editor.copy(errors = validation.errors)) }
            return
        }
        val duplicate = definitions.value.orEmpty()
            .firstOrNull { it.metric != editor.metric && it.nameKey == validation.definition.nameKey }
        if (duplicate != null) {
            _ui.update {
                it.copy(
                    editor = editor.copy(
                        errors = mapOf(
                            MetricDefinitionField.NAME to
                                "Slot " + metricSlotNumber(duplicate.metric) + " already uses that name.",
                        ),
                    ),
                )
            }
            return
        }
        _ui.update {
            it.copy(
                editor = editor.copy(errors = emptyMap(), generalError = null, busy = true),
                message = null,
                messageIsError = false,
            )
        }
        viewModelScope.launch {
            try {
                val result = repository.updateMetricDefinition(
                    metric = editor.metric,
                    expectedCurrent = editor.current,
                    name = editor.name,
                    descriptors = editor.descriptors,
                )
                onWriteResult(editor.metric, result, fromEditor = true, isReset = false)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (invalid: MetricDefinitionValidationException) {
                val fieldError = fieldErrorFor(invalid)
                updateEditor(editor.metric) { current ->
                    current.copy(
                        busy = false,
                        errors = fieldError?.let { (field, message) -> mapOf(field to message) }.orEmpty(),
                        generalError = if (fieldError == null) invalid.message else null,
                    )
                }
            } catch (duplicate: MetricDefinitionUpdateException.DuplicateName) {
                updateEditor(editor.metric) { current ->
                    current.copy(
                        busy = false,
                        errors = mapOf(
                            MetricDefinitionField.NAME to
                                "Slot " + metricSlotNumber(duplicate.conflictingMetric) + " already uses that name.",
                        ),
                    )
                }
            } catch (stale: MetricDefinitionUpdateException.Stale) {
                closeAfterStaleChange()
            } catch (_: Exception) {
                updateEditor(editor.metric) { current ->
                    current.copy(
                        busy = false,
                        generalError = "Could not save metric labels. Your input is kept. Try again.",
                    )
                }
            }
        }
    }

    fun requestReset(metric: Metric, fromEditor: Boolean) {
        val state = _ui.value
        if (state.confirmation != null || state.busyMetric != null) return
        val current = if (fromEditor) {
            val editor = state.editor
            if (editor == null || editor.metric != metric) return
            editor.current
        } else {
            definitions.value?.definitionFor(metric) ?: return
        }
        val default = DefaultMetricCatalog.forMetric(metric)
        if (current == default) {
            _ui.update { currentState ->
                currentState.copy(
                    editor = if (fromEditor) null else currentState.editor,
                    message = "Already uses the default labels.",
                    messageIsError = false,
                )
            }
            return
        }
        _ui.update { state ->
            if (fromEditor) {
                state.copy(
                    editor = state.editor?.copy(busy = true),
                    message = null,
                    messageIsError = false,
                )
            } else {
                state.copy(busyMetric = metric, message = null, messageIsError = false)
            }
        }
        viewModelScope.launch {
            try {
                val result = repository.resetMetricDefinition(metric, current)
                onWriteResult(metric, result, fromEditor = fromEditor, isReset = true)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (duplicate: MetricDefinitionUpdateException.DuplicateName) {
                val message = resetConflictMessage(duplicate.conflictingMetric)
                if (fromEditor) {
                    updateEditor(metric) { it.copy(busy = false, generalError = message) }
                } else {
                    _ui.update {
                        it.copy(busyMetric = null, message = message, messageIsError = true)
                    }
                }
            } catch (stale: MetricDefinitionUpdateException.Stale) {
                closeAfterStaleChange()
            } catch (_: Exception) {
                val message = "Could not reset labels. Try again."
                if (fromEditor) {
                    updateEditor(metric) { it.copy(busy = false, generalError = message) }
                } else {
                    _ui.update {
                        it.copy(busyMetric = null, message = message, messageIsError = true)
                    }
                }
            }
        }
    }

    fun applyConfirmation() {
        val state = _ui.value.confirmation ?: return
        if (state.busy) return
        val review = state.confirmation
        val fromEditor = _ui.value.editor?.metric == review.metric
        _ui.update {
            it.copy(confirmation = state.copy(busy = true, error = null))
        }
        viewModelScope.launch {
            try {
                val result = if (state.isReset) {
                    repository.resetMetricDefinition(
                        metric = review.metric,
                        expectedCurrent = review.current,
                        confirmation = review,
                    )
                } else {
                    repository.updateMetricDefinition(
                        metric = review.metric,
                        expectedCurrent = review.current,
                        name = review.proposed.name,
                        descriptors = review.proposed.descriptors,
                        confirmation = review,
                    )
                }
                onWriteResult(review.metric, result, fromEditor = fromEditor, isReset = state.isReset)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (duplicate: MetricDefinitionUpdateException.DuplicateName) {
                val message = if (state.isReset) {
                    resetConflictMessage(duplicate.conflictingMetric)
                } else {
                    "Slot " + metricSlotNumber(duplicate.conflictingMetric) + " already uses that name."
                }
                _ui.update { current ->
                    val editor = current.editor?.takeIf { it.metric == review.metric }
                    if (editor != null) {
                        current.copy(
                            confirmation = null,
                            editor = editor.copy(
                                busy = false,
                                errors = if (state.isReset) emptyMap() else
                                    mapOf(MetricDefinitionField.NAME to message),
                                generalError = if (state.isReset) message else null,
                            ),
                            message = null,
                            messageIsError = false,
                        )
                    } else {
                        current.copy(
                            confirmation = null,
                            message = message,
                            messageIsError = true,
                        )
                    }
                }
            } catch (_: MetricDefinitionUpdateException.Stale) {
                closeAfterStaleChange()
            } catch (_: MetricDefinitionUpdateException.StaleConfirmation) {
                closeAfterStaleChange()
            } catch (_: Exception) {
                _ui.update { current ->
                    val confirmation = current.confirmation
                    if (confirmation == null) current
                    else current.copy(
                        confirmation = confirmation.copy(
                            busy = false,
                            error = "Could not save labels. Try again.",
                        ),
                    )
                }
            }
        }
    }

    fun cancelConfirmation() {
        _ui.update { state ->
            if (state.confirmation?.busy == true) state
            else state.copy(confirmation = null)
        }
    }

    private suspend fun onWriteResult(
        metric: Metric,
        result: MetricDefinitionUpdateResult,
        fromEditor: Boolean,
        isReset: Boolean,
    ) {
        _ui.update { state ->
            when (result) {
                is MetricDefinitionUpdateResult.Unchanged -> state.copy(
                    editor = if (fromEditor) null else state.editor,
                    confirmation = null,
                    busyMetric = null,
                    message = if (isReset) "Already uses the default labels." else "No changes to save.",
                    messageIsError = false,
                )
                is MetricDefinitionUpdateResult.Updated -> state.copy(
                    editor = if (fromEditor) null else state.editor,
                    confirmation = null,
                    busyMetric = null,
                    message = if (isReset) {
                        "Reset " + result.definition.name + " to defaults."
                    } else {
                        "Saved " + result.definition.name + " labels."
                    },
                    messageIsError = false,
                )
                is MetricDefinitionUpdateResult.ConfirmationRequired -> state.copy(
                    editor = if (fromEditor) state.editor?.copy(busy = false) else state.editor,
                    confirmation = MetricConfirmationState(result.confirmation, isReset),
                    busyMetric = null,
                    message = null,
                    messageIsError = false,
                )
            }
        }
    }

    private fun updateEditor(
        metric: Metric,
        transform: (MetricEditorState) -> MetricEditorState,
    ) {
        _ui.update { state ->
            val editor = state.editor?.takeIf { it.metric == metric } ?: return@update state
            state.copy(editor = transform(editor))
        }
    }

    private fun closeAfterStaleChange() {
        _ui.update {
            it.copy(
                editor = null,
                confirmation = null,
                busyMetric = null,
                message = "The definition changed. Reopen the editor to review the latest values.",
                messageIsError = true,
            )
        }
    }

    private fun resetConflictMessage(conflictingMetric: Metric): String {
        val other = definitions.value.orEmpty().definitionFor(conflictingMetric)
            ?: DefaultMetricCatalog.forMetric(conflictingMetric)
        return "Cannot reset to defaults: slot " + metricSlotNumber(conflictingMetric) +
            " is already named \"" + other.name + "\". Rename that slot first."
    }
}
