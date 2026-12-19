package com.example.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat

private val WaslDarkColorScheme = darkColorScheme(
    primary = Mint400,
    onPrimary = Emerald950,
    primaryContainer = Emerald800,
    onPrimaryContainer = Mint100,
    secondary = Gold300,
    onSecondary = Color(0xFF2B1F03),
    secondaryContainer = Color(0xFF473712),
    onSecondaryContainer = Gold100,
    tertiary = SlateRead,
    onTertiary = Color(0xFF062536),
    background = ObsidianBg,
    onBackground = DarkTextPrimary,
    surface = ObsidianSurface,
    onSurface = DarkTextPrimary,
    surfaceVariant = ObsidianCard,
    onSurfaceVariant = DarkTextSecondary,
    surfaceContainerLowest = ObsidianBg,
    surfaceContainerLow = ObsidianSurface,
    surfaceContainer = ObsidianCard,
    surfaceContainerHigh = ObsidianElevated,
    surfaceContainerHighest = Color(0xFF233F42),
    outline = ObsidianOutline,
    outlineVariant = Color(0xFF1E3538),
    error = RoseMissed,
    onError = Color.White,
    errorContainer = Color(0xFF4D1D1D),
    onErrorContainer = RoseSoft,
)

private val WaslLightColorScheme = lightColorScheme(
    primary = Emerald900,
    onPrimary = Color.White,
    primaryContainer = Mint100,
    onPrimaryContainer = Emerald950,
    secondary = Gold600,
    onSecondary = Color.White,
    secondaryContainer = Gold100,
    onSecondaryContainer = Color(0xFF3E2C06),
    tertiary = Emerald500,
    onTertiary = Color.White,
    background = WarmIvory,
    onBackground = InkPrimary,
    surface = PearlWhite,
    onSurface = InkPrimary,
    surfaceVariant = SoftSage,
    onSurfaceVariant = InkSecondary,
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = PearlWhite,
    surfaceContainer = WarmIvory,
    surfaceContainerHigh = SoftSage,
    surfaceContainerHighest = Color(0xFFDDE3DF),
    outline = SageOutline,
    outlineVariant = Color(0xFFE5EAE6),
    error = RoseMissed,
    onError = Color.White,
    errorContainer = RoseSoft,
    onErrorContainer = Color(0xFF7A1C1C),
)

val WaslShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun WaslTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val colorScheme = if (darkTheme) WaslDarkColorScheme else WaslLightColorScheme
    val view = LocalView.current
    if (!view.isInEditMode) {
        androidx.compose.runtime.LaunchedEffect(view, darkTheme) {
            val window = (view.context as? Activity)?.window ?: return@LaunchedEffect
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !darkTheme
                isAppearanceLightNavigationBars = !darkTheme
            }
        }
    }

    // Arabic-first RTL layout across the entire Wasl app
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = Typography,
            shapes = WaslShapes,
            content = content,
        )
    }
}
