package com.blkfinch.pulse.ui.settings

import com.blkfinch.pulse.domain.Metric
import com.blkfinch.pulse.domain.MetricDefinition
import com.blkfinch.pulse.domain.MetricDefinitionField
import com.blkfinch.pulse.domain.MetricDefinitionValidationException
import com.blkfinch.pulse.domain.MetricDefinitionValidator

/** Result of validating every editor field independently so no input is lost on failure. */
internal data class MetricEditorValidation(
    val definition: MetricDefinition? = null,
    val errors: Map<MetricDefinitionField, String> = emptyMap(),
)

internal fun validateMetricEditorFields(
    metric: Metric,
    name: String,
    descriptors: List<String>,
): MetricEditorValidation {
    require(descriptors.size == MetricDefinitionValidator.SCORE_COUNT) {
        "A metric definition needs exactly " + MetricDefinitionValidator.SCORE_COUNT + " descriptors."
    }
    val errors = linkedMapOf<MetricDefinitionField, String>()

    fun check(field: MetricDefinitionField, raw: String): String? = try {
        MetricDefinitionValidator.validateField(field, raw)
    } catch (invalid: MetricDefinitionValidationException) {
        errors[field] = invalid.message ?: "Invalid value."
        null
    }

    val normalizedName = check(MetricDefinitionField.NAME, name)
    val normalizedDescriptors = descriptors.mapIndexed { index, raw ->
        check(MetricDefinitionField.descriptor(index + 1), raw)
    }
    if (errors.isNotEmpty() || normalizedName == null || normalizedDescriptors.any { it == null }) {
        return MetricEditorValidation(errors = errors)
    }
    return MetricEditorValidation(
        definition = MetricDefinition(
            metric = metric,
            name = normalizedName,
            descriptors = normalizedDescriptors.filterNotNull(),
        ),
    )
}

internal fun fieldErrorFor(
    invalid: MetricDefinitionValidationException,
): Pair<MetricDefinitionField, String>? = when (invalid) {
    is MetricDefinitionValidationException.Blank -> invalid.field
    is MetricDefinitionValidationException.InvalidCharacters -> invalid.field
    is MetricDefinitionValidationException.TooLong -> invalid.field
    is MetricDefinitionValidationException.DescriptorCount -> null
}?.let { field -> field to (invalid.message ?: "Invalid value.") }

internal fun metricSlotNumber(metric: Metric): Int = Metric.entries.indexOf(metric) + 1
