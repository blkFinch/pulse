package com.blkfinch.pulse.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.blkfinch.pulse.domain.Metric

@Immutable
data class PulseColorRoles(
    val menu: Color = Color.Black,
    val panel: Color = Color.Black,
    val capture: Color = Color.Black,
    val chart: Color = Color(0xFF161818),
    val key: Color = Color(0xFF363737),
    val primaryAction: Color = Color(0xFFEDECE3),
    val disabledAction: Color = Color(0xFF333434),
    val textPrimary: Color = Color(0xFFF4F2E9),
    val textSecondary: Color = Color(0xFFB6B7B2),
    val textInverse: Color = Color(0xFF171817),
    val textDisabled: Color = Color(0xFFAAAAAA),
    val noRecord: Color = Color(0xFF444444),
    val slash: Color = Color(0xFF888888),
    val future: Color = Color(0xFF171717),
    val eventCounts: List<Color> = listOf(
        Color(0xFF52585A),
        Color(0xFF717B7F),
        Color(0xFF939FA3),
        Color(0xFFBCC5C6),
        Color(0xFFEDECE3),
    ),
    val moodRatings: List<Color> = listOf(
        Color(0xFFA72B42),
        Color(0xFFDC7848),
        Color(0xFFD9BF71),
        Color(0xFFA4E18A),
        Color(0xFF9DFFDE),
    ),
    val energyRatings: List<Color> = listOf(
        Color(0xFF303C65),
        Color(0xFF465C9F),
        Color(0xFF7C8ECB),
        Color(0xFFC1C9FF),
        Color(0xFFE2FF64),
    ),
    val libidoRatings: List<Color> = listOf(
        Color(0xFF393343),
        Color(0xFF71465F),
        Color(0xFFAD5D87),
        Color(0xFFDF86B9),
        Color(0xFFFFB9DF),
    ),
    val moodSeries: Color = Color(0xFF3FC99A),
    val energySeries: Color = Color(0xFFA7B7FF),
    val libidoSeries: Color = Color(0xFFF18FC5),
) {
    fun ratingPalette(metric: Metric): List<Color> = when (metric) {
        Metric.MOOD -> moodRatings
        Metric.ENERGY -> energyRatings
        Metric.LIBIDO -> libidoRatings
    }

    fun ratingColor(metric: Metric, score: Int): Color {
        require(score in 1..5) { "Rating must be between 1 and 5." }
        return ratingPalette(metric)[score - 1]
    }
}

@Immutable
data class PulseDimensions(
    val gutter: Dp = 16.dp,
    val keyGap: Dp = 0.dp,
    val pixelGap: Dp = 3.dp,
    val chip: Dp = 12.dp,
    val minTouch: Dp = 48.dp,
    val ratingHeight: Dp = 53.dp,
    val ratingInset: Dp = 5.dp,
    val ruleWidth: Dp = 2.dp,
    val chartHeight: Dp = 310.dp,
    val lineWidth: Dp = 2.3.dp,
    val cornerRadius: Dp = 0.dp,
    val elevation: Dp = 0.dp,
)

@Immutable
data class PulseTypeRoles(
    val section: TextStyle = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Bold,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        letterSpacing = 1.15.sp,
    ),
    val tab: TextStyle = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Bold,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 1.25.sp,
    ),
    val secondary: TextStyle = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Medium,
        fontSize = 13.sp,
        lineHeight = 18.sp,
        fontFeatureSettings = "tnum",
    ),
    val event: TextStyle = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 18.sp,
    ),
    val body: TextStyle = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Medium,
        fontSize = 15.sp,
        lineHeight = 20.sp,
        fontFeatureSettings = "tnum",
    ),
    val action: TextStyle = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Bold,
        fontSize = 15.sp,
        lineHeight = 20.sp,
        fontFeatureSettings = "tnum",
    ),
    val interval: TextStyle = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Bold,
        fontSize = 21.sp,
        lineHeight = 26.sp,
        fontFeatureSettings = "tnum",
    ),
    val brand: TextStyle = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 25.sp,
        lineHeight = 32.sp,
    ),
    val reading: TextStyle = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Bold,
        fontSize = 34.sp,
        lineHeight = 38.sp,
        fontFeatureSettings = "tnum",
    ),
    val average: TextStyle = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Bold,
        fontSize = 40.sp,
        lineHeight = 44.sp,
        fontFeatureSettings = "tnum",
    ),
)

private val LocalPulseColors = staticCompositionLocalOf { PulseColorRoles() }
private val LocalPulseDimensions = staticCompositionLocalOf { PulseDimensions() }
private val LocalPulseType = staticCompositionLocalOf { PulseTypeRoles() }

object PulseTheme {
    val colors: PulseColorRoles
        @Composable
        @ReadOnlyComposable
        get() = LocalPulseColors.current

    val dimens: PulseDimensions
        @Composable
        @ReadOnlyComposable
        get() = LocalPulseDimensions.current

    val type: PulseTypeRoles
        @Composable
        @ReadOnlyComposable
        get() = LocalPulseType.current
}

private val DefaultPulseColors = PulseColorRoles()
private val DefaultPulseType = PulseTypeRoles()

private val PulseMaterialColors = darkColorScheme(
    background = DefaultPulseColors.menu,
    onBackground = DefaultPulseColors.textPrimary,
    surface = DefaultPulseColors.panel,
    onSurface = DefaultPulseColors.textPrimary,
    surfaceVariant = DefaultPulseColors.capture,
    onSurfaceVariant = DefaultPulseColors.textSecondary,
    primary = DefaultPulseColors.primaryAction,
    onPrimary = DefaultPulseColors.textInverse,
)

private val PulseShapes = Shapes(
    extraSmall = RoundedCornerShape(0.dp),
    small = RoundedCornerShape(0.dp),
    medium = RoundedCornerShape(0.dp),
    large = RoundedCornerShape(0.dp),
    extraLarge = RoundedCornerShape(0.dp),
)

private val PulseTypography = Typography(
    titleLarge = DefaultPulseType.brand,
    titleMedium = DefaultPulseType.action,
    bodyMedium = DefaultPulseType.secondary,
    bodyLarge = DefaultPulseType.body,
    labelMedium = DefaultPulseType.tab,
    labelSmall = DefaultPulseType.section,
)

@Composable
fun PulseTheme(content: @Composable () -> Unit) {
    CompositionLocalProvider(
        LocalPulseColors provides DefaultPulseColors,
        LocalPulseDimensions provides PulseDimensions(),
        LocalPulseType provides DefaultPulseType,
    ) {
        MaterialTheme(
            colorScheme = PulseMaterialColors,
            typography = PulseTypography,
            shapes = PulseShapes,
            content = content,
        )
    }
}
