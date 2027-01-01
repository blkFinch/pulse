package com.blkfinch.pulse.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class MetricDefinitionTest {
    @Test
    fun defaultCatalogPinsAllEighteenStringsAndSlotMappings() {
        assertEquals(listOf("mood", "energy", "libido"), Metric.entries.map { it.wireKey })
        assertEquals(
            listOf("Mood", "Energy", "Libido"),
            DefaultMetricCatalog.definitions.map { it.name },
        )
        assertEquals(
            listOf(
                "Mood", "Very low", "Low", "Neutral", "Good", "Excellent",
                "Energy", "Exhausted", "Low", "Moderate", "High", "Very high",
                "Libido", "Absent", "Low", "Moderate", "High", "Very high",
            ),
            DefaultMetricCatalog.definitions.flatMap { listOf(it.name) + it.descriptors },
        )
        assertEquals(3, DefaultMetricCatalog.definitions.size)
        assertEquals(Metric.entries, DefaultMetricCatalog.definitions.map { it.metric })
        assertEquals(Metric.MOOD, Metric.fromWireKey("mood"))
        assertEquals(Metric.ENERGY, Metric.fromWireKey("energy"))
        assertEquals(Metric.LIBIDO, Metric.fromWireKey("libido"))
        assertNull(Metric.fromWireKey("pain"))
    }

    @Test
    fun scoreIndexingUsesOneBasedPositionsAndRejectsOutOfRange() {
        Metric.entries.forEach { metric ->
            val catalogDefinition = DefaultMetricCatalog.forMetric(metric)
            assertEquals(catalogDefinition.descriptors[0], catalogDefinition.descriptorFor(1))
            assertEquals(catalogDefinition.descriptors[4], catalogDefinition.descriptorFor(5))
            assertEquals(catalogDefinition.descriptors[2], catalogDefinition.descriptorFor(3))
            listOf(-1, 0, 6, 100).forEach { score ->
                assertThrows(IllegalArgumentException::class.java) {
                    catalogDefinition.descriptorFor(score)
                }
            }
        }
        val definition = DefaultMetricCatalog.forMetric(Metric.MOOD)
        assertEquals("Very low", definition.descriptorFor(1))
        assertEquals("Excellent", definition.descriptorFor(5))
        assertThrows(IllegalArgumentException::class.java) { definition.descriptorFor(0) }
        assertThrows(IllegalArgumentException::class.java) { definition.descriptorFor(6) }
    }

    @Test
    fun validationTrimsAndNormalizesNfcAndBuildsLocaleIndependentKeys() {
        val definition = MetricDefinitionValidator.validate(
            metric = Metric.MOOD,
            rawName = "  Cafe\u0301  ",
            rawDescriptors = listOf(" e\u0301 ", "Low", "Neutral", "Good", "Excellent"),
        )

        assertEquals("Café", definition.name)
        assertEquals("é", definition.descriptors[0])
        assertEquals("café", definition.nameKey)
        assertEquals("café", MetricDefinitionValidator.nameKey("  CAFÉ "))
        assertEquals(
            MetricDefinitionValidator.nameKey("Cafe\u0301"),
            MetricDefinitionValidator.nameKey("CAFÉ"),
        )
        assertEquals(
            definition,
            MetricDefinitionValidator.validate(
                Metric.MOOD,
                "Café",
                listOf("é", "Low", "Neutral", "Good", "Excellent"),
            ),
        )
        assertEquals(
            listOf("Same", "Same", "Same", "Same", "Same"),
            MetricDefinitionValidator.validate(
                Metric.LIBIDO,
                "Pain",
                listOf("Same", "Same", "Same", "Same", "Same"),
            ).descriptors,
        )
    }

    @Test
    fun validationEnforcesCodePointBoundariesWithSupplementaryCharacters() {
        val sixteen = "😀".repeat(16)
        val seventeen = "😀".repeat(17)
        val thirtyTwo = "😀".repeat(32)
        val thirtyThree = "😀".repeat(33)

        val acceptedName = MetricDefinitionValidator.validate(
            Metric.MOOD,
            sixteen,
            listOf("One", "Two", "Three", "Four", "Five"),
        )
        assertEquals(sixteen, acceptedName.name)
        assertEquals(16, acceptedName.name.codePointCount(0, acceptedName.name.length))

        val tooLongName = assertThrows(MetricDefinitionValidationException.TooLong::class.java) {
            MetricDefinitionValidator.validate(
                Metric.MOOD,
                seventeen,
                listOf("One", "Two", "Three", "Four", "Five"),
            )
        }
        assertEquals(MetricDefinitionField.NAME, tooLongName.field)
        assertEquals(16, tooLongName.maxCodePoints)

        val acceptedDescriptor = MetricDefinitionValidator.validate(
            Metric.MOOD,
            "Mood",
            listOf(thirtyTwo, "Two", "Three", "Four", "Five"),
        )
        assertEquals(thirtyTwo, acceptedDescriptor.descriptors[0])

        val tooLongDescriptor = assertThrows(MetricDefinitionValidationException.TooLong::class.java) {
            MetricDefinitionValidator.validate(
                Metric.MOOD,
                "Mood",
                listOf(thirtyThree, "Two", "Three", "Four", "Five"),
            )
        }
        assertEquals(MetricDefinitionField.DESCRIPTOR_1, tooLongDescriptor.field)
        assertEquals(32, tooLongDescriptor.maxCodePoints)
    }

    @Test
    fun validationRejectsBlankControlCharactersAndWrongDescriptorCounts() {
        val descriptors = listOf("One", "Two", "Three", "Four", "Five")

        assertEquals(
            MetricDefinitionField.NAME,
            assertThrows(MetricDefinitionValidationException.Blank::class.java) {
                MetricDefinitionValidator.validate(Metric.MOOD, "   ", descriptors)
            }.field,
        )
        assertEquals(
            MetricDefinitionField.DESCRIPTOR_2,
            assertThrows(MetricDefinitionValidationException.Blank::class.java) {
                MetricDefinitionValidator.validate(
                    Metric.MOOD,
                    "Mood",
                    listOf("One", " ", "Three", "Four", "Five"),
                )
            }.field,
        )
        listOf("Mo\nod", "Mo\tod", "Mo\u0000od", "Mo\u2028od").forEach { invalid ->
            assertEquals(
                MetricDefinitionField.NAME,
                assertThrows(MetricDefinitionValidationException.InvalidCharacters::class.java) {
                    MetricDefinitionValidator.validate(Metric.MOOD, invalid, descriptors)
                }.field,
            )
        }
        assertEquals(
            MetricDefinitionField.DESCRIPTOR_4,
            assertThrows(MetricDefinitionValidationException.InvalidCharacters::class.java) {
                MetricDefinitionValidator.validate(
                    Metric.MOOD,
                    "Mood",
                    listOf("One", "Two", "Three", "Fo\tur", "Five"),
                )
            }.field,
        )
        assertEquals(
            4,
            assertThrows(MetricDefinitionValidationException.DescriptorCount::class.java) {
                MetricDefinitionValidator.validate(
                    Metric.MOOD,
                    "Mood",
                    listOf("One", "Two", "Three", "Four"),
                )
            }.actual,
        )
        assertEquals(
            6,
            assertThrows(MetricDefinitionValidationException.DescriptorCount::class.java) {
                MetricDefinitionValidator.validate(
                    Metric.MOOD,
                    "Mood",
                    listOf("One", "Two", "Three", "Four", "Five", "Six"),
                )
            }.actual,
        )
    }
}
