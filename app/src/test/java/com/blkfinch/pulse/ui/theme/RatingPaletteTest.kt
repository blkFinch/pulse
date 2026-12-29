package com.blkfinch.pulse.ui.theme

import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RatingPaletteTest {
    @Test
    fun higherRatingsAreLighterForEveryMetric() {
        val colors = PulseColorRoles()
        val palettes = mapOf(
            "Mood" to colors.moodRatings,
            "Energy" to colors.energyRatings,
            "Libido" to colors.libidoRatings,
        )
        for ((metric, palette) in palettes) {
            assertEquals(metric, 5, palette.size)
            palette.zipWithNext().forEachIndexed { index, (lower, higher) ->
                assertTrue(
                    "$metric score ${index + 2} must be lighter than ${index + 1}",
                    lower.luminance() < higher.luminance(),
                )
            }
        }
    }
}
