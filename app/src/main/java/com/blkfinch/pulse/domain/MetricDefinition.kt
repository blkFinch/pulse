package com.blkfinch.pulse.domain

import java.text.Normalizer
import java.util.Locale

/** One current, user-visible definition for a fixed metric slot. */
data class MetricDefinition(
    val metric: Metric,
    val name: String,
    val descriptors: List<String>,
) {
    init {
        require(descriptors.size == MetricDefinitionValidator.SCORE_COUNT) {
            "A metric definition needs exactly ${MetricDefinitionValidator.SCORE_COUNT} descriptors."
        }
    }

    /** Locale-independent, normalized key used to enforce unique slot names. */
    val nameKey: String get() = MetricDefinitionValidator.nameKey(name)

    fun descriptorFor(score: Int): String {
        require(score in 1..5) { "Rating must be between 1 and 5." }
        return descriptors[score - 1]
    }
}

/**
 * The immutable factory definitions for the three fixed slots.
 *
 * This catalog is the source of truth for fresh installs, the 2→3 seed and slot resets. It is
 * never rewritten after seeding.
 */
fun List<MetricDefinition>.definitionFor(metric: Metric): MetricDefinition? =
    firstOrNull { it.metric == metric }

object DefaultMetricCatalog {
    val definitions: List<MetricDefinition> = listOf(
        MetricDefinition(
            metric = Metric.MOOD,
            name = "Mood",
            descriptors = listOf("Very low", "Low", "Neutral", "Good", "Excellent"),
        ),
        MetricDefinition(
            metric = Metric.ENERGY,
            name = "Energy",
            descriptors = listOf("Exhausted", "Low", "Moderate", "High", "Very high"),
        ),
        MetricDefinition(
            metric = Metric.LIBIDO,
            name = "Libido",
            descriptors = listOf("Absent", "Low", "Moderate", "High", "Very high"),
        ),
    )

    fun forMetric(metric: Metric): MetricDefinition = definitions.first { it.metric == metric }
}

enum class MetricDefinitionField(val score: Int?) {
    NAME(null),
    DESCRIPTOR_1(1),
    DESCRIPTOR_2(2),
    DESCRIPTOR_3(3),
    DESCRIPTOR_4(4),
    DESCRIPTOR_5(5);

    companion object {
        fun descriptor(score: Int): MetricDefinitionField = when (score) {
            1 -> DESCRIPTOR_1
            2 -> DESCRIPTOR_2
            3 -> DESCRIPTOR_3
            4 -> DESCRIPTOR_4
            5 -> DESCRIPTOR_5
            else -> throw IllegalArgumentException("Score must be between 1 and 5.")
        }
    }
}

sealed class MetricDefinitionValidationException(message: String) : IllegalArgumentException(message) {
    class Blank(val field: MetricDefinitionField) :
        MetricDefinitionValidationException("${field.displayName} must not be blank.")

    class InvalidCharacters(val field: MetricDefinitionField) :
        MetricDefinitionValidationException("${field.displayName} must be a single line without control characters.")

    class TooLong(val field: MetricDefinitionField, val maxCodePoints: Int) :
        MetricDefinitionValidationException(
            "${field.displayName} must be at most $maxCodePoints Unicode code points.",
        )

    class DescriptorCount(val actual: Int) :
        MetricDefinitionValidationException(
            "A metric definition needs exactly ${MetricDefinitionValidator.SCORE_COUNT} descriptors, got $actual.",
        )
}

private val MetricDefinitionField.displayName: String
    get() = when (this) {
        MetricDefinitionField.NAME -> "Metric name"
        else -> "Descriptor ${score ?: ""}".trim()
    }

/** Validation, normalization and score indexing for metric definitions. */
object MetricDefinitionValidator {
    const val SCORE_COUNT = 5
    const val MAX_NAME_CODE_POINTS = 16
    const val MAX_DESCRIPTOR_CODE_POINTS = 32

    /** Trim surrounding whitespace and normalize to Unicode NFC. */
    fun normalizeLabel(raw: String): String =
        Normalizer.normalize(raw.trim(), Normalizer.Form.NFC)

    /** Normalized, locale-independent lowercase comparison key for a slot name. */
    fun nameKey(name: String): String = normalizeLabel(name).lowercase(Locale.ROOT)

    fun validate(metric: Metric, rawName: String, rawDescriptors: List<String>): MetricDefinition {
        if (rawDescriptors.size != SCORE_COUNT) {
            throw MetricDefinitionValidationException.DescriptorCount(rawDescriptors.size)
        }
        val name = normalizeAndValidate(rawName, MetricDefinitionField.NAME, MAX_NAME_CODE_POINTS)
        val descriptors = rawDescriptors.mapIndexed { index, raw ->
            normalizeAndValidate(
                raw,
                MetricDefinitionField.descriptor(index + 1),
                MAX_DESCRIPTOR_CODE_POINTS,
            )
        }
        return MetricDefinition(metric, name, descriptors)
    }

    /** Validate and normalize one label so editors can report errors independently per field. */
    fun validateField(field: MetricDefinitionField, raw: String): String = normalizeAndValidate(
        raw,
        field,
        if (field == MetricDefinitionField.NAME) MAX_NAME_CODE_POINTS else MAX_DESCRIPTOR_CODE_POINTS,
    )

    private fun normalizeAndValidate(
        raw: String,
        field: MetricDefinitionField,
        maxCodePoints: Int,
    ): String {
        val normalized = normalizeLabel(raw)
        if (normalized.isEmpty()) throw MetricDefinitionValidationException.Blank(field)
        if (normalized.any(::isDisallowedCharacter)) {
            throw MetricDefinitionValidationException.InvalidCharacters(field)
        }
        if (normalized.codePointCount(0, normalized.length) > maxCodePoints) {
            throw MetricDefinitionValidationException.TooLong(field, maxCodePoints)
        }
        return normalized
    }

    private fun isDisallowedCharacter(character: Char): Boolean =
        Character.isISOControl(character) ||
            Character.getType(character) == Character.LINE_SEPARATOR.toInt() ||
            Character.getType(character) == Character.PARAGRAPH_SEPARATOR.toInt()
}
