package dev.oukitelmon.app.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * Colors named by role, in the spirit of iOS semantic colors. Each hue has a fill for shapes and a
 * darker (or, in the dark theme, lighter) text shade that keeps at least 4.5:1 on [cell] and [background].
 */
@Immutable
class AppColors(
    val background: Color,
    val cell: Color,
    /** Surfaces floating above the content: tab bar, alerts, snackbar. */
    val elevated: Color,
    val label: Color,
    val secondaryLabel: Color,
    val separator: Color,
    val fill: Color,
    val accentFill: Color,
    val accentText: Color,
    val green: Color,
    val greenText: Color,
    val amber: Color,
    val amberText: Color,
    val red: Color,
    val redText: Color,
)

private val LightColors = AppColors(
    background = Color(0xFFF2F2F7),
    cell = Color.White,
    elevated = Color.White,
    label = Color.Black,
    secondaryLabel = Color(0xBD3C3C43),
    separator = Color(0x4A3C3C43),
    fill = Color(0x29787880),
    accentFill = Color(0xFF0071EC),
    accentText = Color(0xFF0062CE),
    green = Color(0xFF34C759),
    greenText = Color(0xFF1A7434),
    amber = Color(0xFFFF9500),
    amberText = Color(0xFF955000),
    red = Color(0xFFFF3B30),
    redText = Color(0xFFC5000F),
)

private val DarkColors = AppColors(
    background = Color.Black,
    cell = Color(0xFF1C1C1E),
    elevated = Color(0xFF2C2C2E),
    label = Color.White,
    secondaryLabel = Color(0x99EBEBF5),
    separator = Color(0xA6545458),
    fill = Color(0x3D787880),
    accentFill = Color(0xFF0974DF),
    accentText = Color(0xFF63B0FF),
    green = Color(0xFF30D158),
    greenText = Color(0xFF30D158),
    amber = Color(0xFFFF9F0A),
    amberText = Color(0xFFFF9F0A),
    red = Color(0xFFFF453A),
    redText = Color(0xFFFF8A83),
)

private val LocalAppColors = staticCompositionLocalOf { LightColors }

/** The iOS text styles at the default size; sp keeps them following the phone's font size. */
object AppType {
    val largeTitle = TextStyle(fontSize = 34.sp, lineHeight = 41.sp, fontWeight = FontWeight.Bold)
    val title1 = TextStyle(fontSize = 28.sp, lineHeight = 34.sp, fontWeight = FontWeight.Bold)
    val title3 = TextStyle(fontSize = 20.sp, lineHeight = 25.sp, fontWeight = FontWeight.SemiBold)
    val headline = TextStyle(fontSize = 17.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold)
    val body = TextStyle(fontSize = 17.sp, lineHeight = 22.sp)
    val subhead = TextStyle(fontSize = 15.sp, lineHeight = 20.sp)
    val footnote = TextStyle(fontSize = 13.sp, lineHeight = 18.sp)
    val caption = TextStyle(fontSize = 11.sp, lineHeight = 13.sp, fontWeight = FontWeight.Medium)
}

object AppTheme {
    val colors: AppColors
        @Composable get() = LocalAppColors.current
}

@Composable
fun OukitelTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val c = if (dark) DarkColors else LightColors
    // Material components still in use (progress, sheet, snackbar) take their colors from here.
    val scheme = (if (dark) darkColorScheme() else lightColorScheme()).copy(
        primary = c.accentFill,
        onPrimary = Color.White,
        background = c.background,
        onBackground = c.label,
        surface = c.background,
        onSurface = c.label,
        onSurfaceVariant = c.secondaryLabel,
        surfaceContainerLow = c.background,
        error = c.redText,
        outline = c.separator,
        outlineVariant = c.separator,
    )
    CompositionLocalProvider(LocalAppColors provides c) {
        MaterialTheme(colorScheme = scheme, typography = Typography(bodyLarge = AppType.body), content = content)
    }
}
