package com.elegantplayer.app.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext

private val LightColorScheme = lightColorScheme(
    primary = AppleBlue,
    onPrimary = AppleSystemBackground,
    secondary = ElegantAccent,
    onSecondary = AppleSystemBackground,
    background = AppleSystemBackground,
    onBackground = AppleLabel,
    surface = AppleSystemBackground,
    onSurface = AppleLabel,
    surfaceVariant = AppleSecondaryBackground,
    onSurfaceVariant = AppleSecondaryLabel,
    outline = AppleSeparator
)

private val DarkColorScheme = darkColorScheme(
    primary = AppleBlueDark,
    onPrimary = AppleLabelDark,
    secondary = ElegantAccentLight,
    onSecondary = AppleLabelDark,
    background = AppleSystemBackgroundDark,
    onBackground = AppleLabelDark,
    surface = AppleSystemBackgroundDark,
    onSurface = AppleLabelDark,
    surfaceVariant = AppleSecondaryBackgroundDark,
    onSurfaceVariant = AppleSecondaryLabelDark,
    outline = AppleSeparatorDark
)

@Composable
fun ElegantPlayerTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = false, // Keep pure iOS-like look, disable dynamic by default
    content: @Composable () -> Unit
) {
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> DarkColorScheme
        else -> LightColorScheme
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        content = content
    )
}
