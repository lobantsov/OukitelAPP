package dev.oukitelmon.app.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import android.os.Build

val Green = Color(0xFF2EB872)
val Amber = Color(0xFFF2A93B)
val Red = Color(0xFFE5484D)

/** [Green], [Amber] and [Red] for small icons: darker in the light theme, where the bright ones fade into the background. */
@Composable
fun iconShade(color: Color): Color = when {
    isSystemInDarkTheme() -> color
    color == Green -> Color(0xFF1B7F4B)
    color == Amber -> Color(0xFF9A5B00)
    color == Red -> Color(0xFFC4262E)
    else -> color
}

/** Side-by-side blocks stack above this font scale, so large text is not squeezed. */
@Composable
fun isLargeText(): Boolean = LocalDensity.current.fontScale > 1.3f

@Composable
fun OukitelTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val ctx = LocalContext.current
    val scheme = when {
        Build.VERSION.SDK_INT >= 31 -> if (dark) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
        dark -> darkColorScheme()
        else -> lightColorScheme()
    }
    MaterialTheme(colorScheme = scheme, content = content)
}
