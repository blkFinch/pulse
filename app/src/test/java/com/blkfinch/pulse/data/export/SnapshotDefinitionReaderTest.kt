package com.blkfinch.pulse.data.export

import com.blkfinch.pulse.domain.DefaultMetricCatalog
import com.blkfinch.pulse.domain.Metric
import com.blkfinch.pulse.domain.MetricDefinition
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class SnapshotDefinitionReaderTest {
    @Test
    fun v1FixtureSuppliesFrozenDefaultCatalogRegardlessOfDestination() {
        val backup = File(repoRoot(), "docs/examples/pulse-v1/backup.json").readText()
        assertTrue(!backup.contains("metric_definitions"))

        val definitions = SnapshotDefinitionReader.read(backup)

        assertEquals(DefaultMetricCatalog.definitions, definitions)
        assertEquals(listOf(Metric.MOOD, Metric.ENERGY, Metric.LIBIDO), definitions.map { it.metric })
        assertEquals(
            listOf("Mood", "Energy", "Libido"),
            definitions.map { it.name },
        )
    }

    @Test
    fun v2FixtureReadsPainDefinitionInSlotOrder() {
        val backup = File(repoRoot(), "docs/examples/pulse-v2/backup.json").readText()

        val definitions = SnapshotDefinitionReader.read(backup)

        val expected = listOf(
            DefaultMetricCatalog.forMetric(Metric.MOOD),
            DefaultMetricCatalog.forMetric(Metric.ENERGY),
            MetricDefinition(
                Metric.LIBIDO,
                "Pain",
                listOf("None", "Mild", "Moderate", "Severe", "Extreme"),
            ),
        )
        assertEquals(expected, definitions)
        assertEquals(listOf(Metric.MOOD, Metric.ENERGY, Metric.LIBIDO), definitions.map { it.metric })
    }

    @Test
    fun v2AcceptsSlotsInAnyOrderAndReturnsSlotOrder() {
        val reordered = """
            [
              {"metric_id":"libido","name":"Pain","descriptors":["None","Mild","Moderate","Severe","Extreme"]},
              {"metric_id":"mood","name":"Mood","descriptors":["Very low","Low","Neutral","Good","Excellent"]},
              {"metric_id":"energy","name":"Energy","descriptors":["Exhausted","Low","Moderate","High","Very high"]}
            ]
        """.trimIndent()

        val definitions = SnapshotDefinitionReader.read(payload(definitions = reordered))

        assertEquals(listOf("Mood", "Energy", "Pain"), definitions.map { it.name })
    }

    @Test
    fun v2RejectsUnknownVersions() {
        listOf("3", "0", "-1", "99").forEach { version ->
            assertRejected("version $version", payload(version = version))
        }
        listOf("\"2\"", "2.5", "null", "true").forEach { version ->
            assertRejected("non-integer version $version", payload(version = version))
        }
    }

    @Test
    fun v2RejectsMissingExtraAndDuplicateSlots() {
        assertRejected("missing metric_definitions", payload(definitions = null))
        assertRejected("metric_definitions not an array", payload(definitions = "{}"))
        assertRejected("definition entry not an object", payload(definitions = "[1]"))

        val missing = """[
            {"metric_id":"mood","name":"Mood","descriptors":["Very low","Low","Neutral","Good","Excellent"]},
            {"metric_id":"energy","name":"Energy","descriptors":["Exhausted","Low","Moderate","High","Very high"]}
        ]"""
        assertRejected("missing slot", payload(definitions = missing))

        val extra = """[
            {"metric_id":"mood","name":"Mood","descriptors":["Very low","Low","Neutral","Good","Excellent"]},
            {"metric_id":"energy","name":"Energy","descriptors":["Exhausted","Low","Moderate","High","Very high"]},
            {"metric_id":"libido","name":"Libido","descriptors":["Absent","Low","Moderate","High","Very high"]},
            {"metric_id":"pain","name":"Pain","descriptors":["None","Mild","Moderate","Severe","Extreme"]}
        ]"""
        assertRejected("extra unknown slot", payload(definitions = extra))

        val duplicateId = """[
            {"metric_id":"mood","name":"Mood","descriptors":["Very low","Low","Neutral","Good","Excellent"]},
            {"metric_id":"mood","name":"Mood","descriptors":["Very low","Low","Neutral","Good","Excellent"]},
            {"metric_id":"energy","name":"Energy","descriptors":["Exhausted","Low","Moderate","High","Very high"]}
        ]"""
        assertRejected("duplicate slot id", payload(definitions = duplicateId))
    }

    @Test
    fun v2RejectsDuplicateNamesAfterNormalization() {
        val duplicateNames = """[
            {"metric_id":"mood","name":"Mood","descriptors":["Very low","Low","Neutral","Good","Excellent"]},
            {"metric_id":"energy","name":"  mood  ","descriptors":["Exhausted","Low","Moderate","High","Very high"]},
            {"metric_id":"libido","name":"Libido","descriptors":["Absent","Low","Moderate","High","Very high"]}
        ]"""
        assertRejected("duplicate normalized name", payload(definitions = duplicateNames))
    }

    @Test
    fun v2RejectsInvalidLabels() {
        val blankName = """[
            {"metric_id":"mood","name":"   ","descriptors":["Very low","Low","Neutral","Good","Excellent"]},
            {"metric_id":"energy","name":"Energy","descriptors":["Exhausted","Low","Moderate","High","Very high"]},
            {"metric_id":"libido","name":"Libido","descriptors":["Absent","Low","Moderate","High","Very high"]}
        ]"""
        assertRejected("blank name", payload(definitions = blankName))

        val blankDescriptor = """[
            {"metric_id":"mood","name":"Mood","descriptors":["Very low","Low","   ","Good","Excellent"]},
            {"metric_id":"energy","name":"Energy","descriptors":["Exhausted","Low","Moderate","High","Very high"]},
            {"metric_id":"libido","name":"Libido","descriptors":["Absent","Low","Moderate","High","Very high"]}
        ]"""
        assertRejected("blank descriptor", payload(definitions = blankDescriptor))

        val controlCharacters = """[
            {"metric_id":"mood","name":"Mo\nod","descriptors":["Very low","Low","Neutral","Good","Excellent"]},
            {"metric_id":"energy","name":"Energy","descriptors":["Exhausted","Low","Moderate","High","Very high"]},
            {"metric_id":"libido","name":"Libido","descriptors":["Absent","Low","Moderate","High","Very high"]}
        ]"""
        assertRejected("control character", payload(definitions = controlCharacters))

        val tooLongName = "A".repeat(17)
        val longName = """[
            {"metric_id":"mood","name":"$tooLongName","descriptors":["Very low","Low","Neutral","Good","Excellent"]},
            {"metric_id":"energy","name":"Energy","descriptors":["Exhausted","Low","Moderate","High","Very high"]},
            {"metric_id":"libido","name":"Libido","descriptors":["Absent","Low","Moderate","High","Very high"]}
        ]"""
        assertRejected("name too long", payload(definitions = longName))

        val tooLongDescriptor = "B".repeat(33)
        val longDescriptor = """[
            {"metric_id":"mood","name":"Mood","descriptors":["$tooLongDescriptor","Low","Neutral","Good","Excellent"]},
            {"metric_id":"energy","name":"Energy","descriptors":["Exhausted","Low","Moderate","High","Very high"]},
            {"metric_id":"libido","name":"Libido","descriptors":["Absent","Low","Moderate","High","Very high"]}
        ]"""
        assertRejected("descriptor too long", payload(definitions = longDescriptor))
    }

    @Test
    fun v2RejectsWrongDescriptorCountsAndFieldTypes() {
        val fourDescriptors = """[
            {"metric_id":"mood","name":"Mood","descriptors":["Very low","Low","Neutral","Good"]},
            {"metric_id":"energy","name":"Energy","descriptors":["Exhausted","Low","Moderate","High","Very high"]},
            {"metric_id":"libido","name":"Libido","descriptors":["Absent","Low","Moderate","High","Very high"]}
        ]"""
        assertRejected("four descriptors", payload(definitions = fourDescriptors))

        val sixDescriptors = """[
            {"metric_id":"mood","name":"Mood","descriptors":["Very low","Low","Neutral","Good","Excellent","Extra"]},
            {"metric_id":"energy","name":"Energy","descriptors":["Exhausted","Low","Moderate","High","Very high"]},
            {"metric_id":"libido","name":"Libido","descriptors":["Absent","Low","Moderate","High","Very high"]}
        ]"""
        assertRejected("six descriptors", payload(definitions = sixDescriptors))

        val nonStringDescriptor = """[
            {"metric_id":"mood","name":"Mood","descriptors":["Very low",2,"Neutral","Good","Excellent"]},
            {"metric_id":"energy","name":"Energy","descriptors":["Exhausted","Low","Moderate","High","Very high"]},
            {"metric_id":"libido","name":"Libido","descriptors":["Absent","Low","Moderate","High","Very high"]}
        ]"""
        assertRejected("non-string descriptor", payload(definitions = nonStringDescriptor))

        val descriptorsNotArray = """[
            {"metric_id":"mood","name":"Mood","descriptors":"Very low"},
            {"metric_id":"energy","name":"Energy","descriptors":["Exhausted","Low","Moderate","High","Very high"]},
            {"metric_id":"libido","name":"Libido","descriptors":["Absent","Low","Moderate","High","Very high"]}
        ]"""
        assertRejected("descriptors not array", payload(definitions = descriptorsNotArray))

        val missingId = """[
            {"name":"Mood","descriptors":["Very low","Low","Neutral","Good","Excellent"]},
            {"metric_id":"energy","name":"Energy","descriptors":["Exhausted","Low","Moderate","High","Very high"]},
            {"metric_id":"libido","name":"Libido","descriptors":["Absent","Low","Moderate","High","Very high"]}
        ]"""
        assertRejected("missing metric_id", payload(definitions = missingId))

        val missingName = """[
            {"metric_id":"mood","descriptors":["Very low","Low","Neutral","Good","Excellent"]},
            {"metric_id":"energy","name":"Energy","descriptors":["Exhausted","Low","Moderate","High","Very high"]},
            {"metric_id":"libido","name":"Libido","descriptors":["Absent","Low","Moderate","High","Very high"]}
        ]"""
        assertRejected("missing name", payload(definitions = missingName))
    }

    @Test
    fun rejectsDuplicateJsonKeys() {
        val conflictingVersions =
            "{\"format_version\": 2, \"format_version\": 1, \"metric_definitions\": $DEFINITIONS}"
        assertRejected("duplicate format_version with conflicting values", conflictingVersions)

        val duplicateVersionAfterV1 =
            "{\"format_version\": 1, \"format_version\": 2, \"metric_definitions\": $DEFINITIONS}"
        assertRejected("duplicate format_version ending in v2", duplicateVersionAfterV1)

        val duplicateMetricId = """[
            {"metric_id":"mood","metric_id":"energy","name":"Mood","descriptors":["Very low","Low","Neutral","Good","Excellent"]},
            {"metric_id":"energy","name":"Energy","descriptors":["Exhausted","Low","Moderate","High","Very high"]},
            {"metric_id":"libido","name":"Libido","descriptors":["Absent","Low","Moderate","High","Very high"]}
        ]"""
        assertRejected("duplicate metric_id inside one definition", payload(definitions = duplicateMetricId))

        val duplicateKeyWithNullFirst = "{\"format_version\": 2, \"metric_definitions\": $DEFINITIONS, " +
            "\"extension\": null, \"extension\": 1}"
        assertRejected("duplicate key whose first value is null", duplicateKeyWithNullFirst)
    }

    @Test
    fun v2RejectsMalformedJson() {
        listOf("", "{", "not json", "[]", "{\"format_version\": 2, \"metric_definitions\": [").forEach { text ->
            assertRejected("malformed JSON", text)
        }
        assertRejected("missing format_version", "{\"metric_definitions\":${DEFINITIONS}}")
    }

    private fun payload(version: String = "2", definitions: String? = DEFINITIONS): String {
        val definitionsField = if (definitions == null) "" else ", \"metric_definitions\": $definitions"
        return "{\"format_version\": $version$definitionsField}"
    }

    private fun assertRejected(label: String, payload: String) {
        assertThrows(label, SnapshotDefinitionReadException::class.java) {
            SnapshotDefinitionReader.read(payload)
        }
    }

    private fun repoRoot(): File {
        var dir: File? = File("").absoluteFile
        while (dir != null) {
            if (File(dir, "settings.gradle.kts").isFile) return dir
            dir = dir.parentFile
        }
        error("Could not locate repository root from ${File("").absolutePath}")
    }

    private companion object {
        val DEFINITIONS = """[
            {"metric_id":"mood","name":"Mood","descriptors":["Very low","Low","Neutral","Good","Excellent"]},
            {"metric_id":"energy","name":"Energy","descriptors":["Exhausted","Low","Moderate","High","Very high"]},
            {"metric_id":"libido","name":"Libido","descriptors":["Absent","Low","Moderate","High","Very high"]}
        ]"""
    }
}
