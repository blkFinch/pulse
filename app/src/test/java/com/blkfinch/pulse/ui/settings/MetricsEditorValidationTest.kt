package com.blkfinch.pulse.ui.settings

import com.blkfinch.pulse.domain.Metric
import com.blkfinch.pulse.domain.MetricDefinitionField
import com.blkfinch.pulse.domain.MetricDefinitionValidator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MetricsEditorValidationTest {
    @Test
    fun validLabelsNormalizeWithFieldValidation() {
        val result = validateMetricEditorFields(
            Metric.LIBIDO,
            "  Pain  ",
            listOf(" None ", "Mild", "Moderate", "Severe", "Extreme "),
        )
        assertTrue(result.errors.isEmpty())
        assertEquals(emptyMap<MetricDefinitionField, String>(), result.errors)
        assertNotNull(result.definition)
        assertEquals("Pain", result.definition!!.name)
        assertEquals(listOf("None", "Mild", "Moderate", "Severe", "Extreme"), result.definition!!.descriptors)
    }

    @Test
    fun independentFieldsReportEveryErrorWithoutDroppingInput() {
        val streaks = "x".repeat(MetricDefinitionValidator.MAX_DESCRIPTOR_CODE_POINTS + 1)
        val result = validateMetricEditorFields(
            Metric.MOOD,
            "   ",
            listOf("One", "", "Bad\tline", streaks, "Five"),
        )
        assertNull(result.definition)
        assertEquals(
            setOf(
                MetricDefinitionField.NAME,
                MetricDefinitionField.DESCRIPTOR_2,
                MetricDefinitionField.DESCRIPTOR_3,
                MetricDefinitionField.DESCRIPTOR_4,
            ),
            result.errors.keys,
        )
        assertEquals("Metric name must not be blank.", result.errors[MetricDefinitionField.NAME])
        assertEquals("Descriptor 2 must not be blank.", result.errors[MetricDefinitionField.DESCRIPTOR_2])
        assertEquals(
            "Descriptor 3 must be a single line without control characters.",
            result.errors[MetricDefinitionField.DESCRIPTOR_3],
        )
        assertEquals(
            "Descriptor 4 must be at most 32 Unicode code points.",
            result.errors[MetricDefinitionField.DESCRIPTOR_4],
        )
    }

    @Test
    fun validateFieldUsesNameAndDescriptorLimitsWithSupplementaryCodePoints() {
        val accepted = "😀".repeat(16)
        assertEquals(accepted, MetricDefinitionValidator.validateField(MetricDefinitionField.NAME, accepted))
        val rejected = runCatching {
            MetricDefinitionValidator.validateField(MetricDefinitionField.NAME, "😀".repeat(17))
        }.exceptionOrNull()
        assertNotNull(rejected)
        val descriptor = "😀".repeat(32)
        assertEquals(
            descriptor,
            MetricDefinitionValidator.validateField(MetricDefinitionField.DESCRIPTOR_5, descriptor),
        )
        assertEquals(1, metricSlotNumber(Metric.MOOD))
        assertEquals(3, metricSlotNumber(Metric.LIBIDO))
    }
}
