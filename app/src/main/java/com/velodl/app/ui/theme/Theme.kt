package com.velodl.app.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import com.velodl.app.R
import com.velodl.app.data.ThemeMode

val VeloGold = Color(0xFFFFC107)
val VeloGoldDeep = Color(0xFFFF9F00)
val VeloGoldOn = Color(0xFF14120A)
val VeloObsidianBg = Color(0xFF121214)
val VeloGlassDark = Color(0xFF1C1D22)
val VeloGlassBorderDark = Color(0x22FFFFFF)
val VeloGlassLight = Color(0xD9FFFFFF)
val VeloGlassBorderLight = Color(0x200F172A)

private val SnaptubeObsidianDark = darkColorScheme(
    primary = VeloGold,
    onPrimary = VeloGoldOn,
    primaryContainer = Color(0xFF332907),
    onPrimaryContainer = Color(0xFFFFE58F),
    secondary = Color(0xFF38BDF8),
    onSecondary = Color(0xFF002030),
    secondaryContainer = Color(0xFF1E2430),
    onSecondaryContainer = Color(0xFFE4EAFA),
    tertiary = Color(0xFF22C55E),
    onTertiary = Color(0xFF00210B),
    tertiaryContainer = Color(0xFF123020),
    onTertiaryContainer = Color(0xFF86EFAC),
    background = VeloObsidianBg,
    onBackground = Color(0xFFF4F4F6),
    surface = VeloObsidianBg,
    onSurface = Color(0xFFF4F4F6),
    surfaceVariant = VeloGlassDark,
    onSurfaceVariant = Color(0xFFA8AAB8),
    error = Color(0xFFFB7185),
    errorContainer = Color(0xFF3A1520),
    onErrorContainer = Color(0xFFFFCBD4)
)

private val FrostedIceLight = lightColorScheme(
    primary = Color(0xFFE09200),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFFFF0C2),
    onPrimaryContainer = Color(0xFF2E1C00),
    secondary = Color(0xFF0284C7),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE2ECF9),
    onSecondaryContainer = Color(0xFF0C223B),
    tertiary = Color(0xFF059669),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFD1FAE5),
    onTertiaryContainer = Color(0xFF022C22),
    background = Color(0xFFF3F5FA),
    onBackground = Color(0xFF111827),
    surface = Color(0xFFF3F5FA),
    onSurface = Color(0xFF111827),
    surfaceVariant = Color(0xFFFFFFFF),
    onSurfaceVariant = Color(0xFF4B5563)
)

// Tajawal: clean Arabic-first typeface baked into the APK (falls back to system font per-glyph).
private val VeloFontFamily = FontFamily(
    Font(R.font.tajawal_regular, FontWeight.Normal),
    Font(R.font.tajawal_medium, FontWeight.Medium),
    Font(R.font.tajawal_bold, FontWeight.Bold)
)

private val VeloTypography: Typography = Typography().let { d ->
    Typography(
        displayLarge = d.displayLarge.copy(fontFamily = VeloFontFamily),
        displayMedium = d.displayMedium.copy(fontFamily = VeloFontFamily),
        displaySmall = d.displaySmall.copy(fontFamily = VeloFontFamily),
        headlineLarge = d.headlineLarge.copy(fontFamily = VeloFontFamily),
        headlineMedium = d.headlineMedium.copy(fontFamily = VeloFontFamily),
        headlineSmall = d.headlineSmall.copy(fontFamily = VeloFontFamily),
        titleLarge = d.titleLarge.copy(fontFamily = VeloFontFamily),
        titleMedium = d.titleMedium.copy(fontFamily = VeloFontFamily),
        titleSmall = d.titleSmall.copy(fontFamily = VeloFontFamily),
        bodyLarge = d.bodyLarge.copy(fontFamily = VeloFontFamily),
        bodyMedium = d.bodyMedium.copy(fontFamily = VeloFontFamily),
        bodySmall = d.bodySmall.copy(fontFamily = VeloFontFamily),
        labelLarge = d.labelLarge.copy(fontFamily = VeloFontFamily),
        labelMedium = d.labelMedium.copy(fontFamily = VeloFontFamily),
        labelSmall = d.labelSmall.copy(fontFamily = VeloFontFamily)
    )
}

@Composable
fun VeloDLTheme(
    themeMode: ThemeMode = ThemeMode.DARK,
    dynamicColor: Boolean = false,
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
        darkTheme -> SnaptubeObsidianDark
        else -> FrostedIceLight
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = VeloTypography,
        content = content
    )
}
