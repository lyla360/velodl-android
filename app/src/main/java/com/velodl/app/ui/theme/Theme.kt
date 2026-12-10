package com.velodl.app.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import com.velodl.app.data.ThemeMode

private val LightColors = lightColorScheme(
    primary = Color(0xFF1A56DB),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDCE7FF),
    onPrimaryContainer = Color(0xFF001B4B),
    secondary = Color(0xFF4F5D75),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFDCE2F0),
    onSecondaryContainer = Color(0xFF151E2E),
    tertiary = Color(0xFF006B5B),
    onTertiary = Color.White,
    background = Color(0xFFF8F9FC),
    onBackground = Color(0xFF191C20),
    surface = Color(0xFFF8F9FC),
    onSurface = Color(0xFF191C20),
    surfaceVariant = Color(0xFFE3E7F0),
    onSurfaceVariant = Color(0xFF44474F)
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFFAEC6FF),
    onPrimary = Color(0xFF002D72),
    primaryContainer = Color(0xFF0F3E9E),
    onPrimaryContainer = Color(0xFFDCE7FF),
    secondary = Color(0xFFBCC6DC),
    onSecondary = Color(0xFF263042),
    secondaryContainer = Color(0xFF3C4759),
    onSecondaryContainer = Color(0xFFDCE2F0),
    tertiary = Color(0xFF6DDAC4),
    onTertiary = Color(0xFF00382F),
    background = Color(0xFF101318),
    onBackground = Color(0xFFE2E2E8),
    surface = Color(0xFF101318),
    onSurface = Color(0xFFE2E2E8),
    surfaceVariant = Color(0xFF262A33),
    onSurfaceVariant = Color(0xFFC4C6D0)
)

@Composable
fun VeloDLTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    dynamicColor: Boolean = true,
    content: @Composable () -> Unit
) {
    val darkTheme = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }

    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> DarkColors
        else -> LightColors
    }

    MaterialTheme(
        colorScheme = colorScheme,
        content = content
    )
}
