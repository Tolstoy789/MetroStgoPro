package com.metrostgo.app.presentation.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

// Tarjetas, menús y diálogos en blanco sobre el fondo gris claro: el contraste lo dan las
// superficies, casi nunca las líneas divisorias.
private val LightColors = lightColorScheme(
    primary = Ink,
    onPrimary = Color.White,
    primaryContainer = Surface2Light,
    onPrimaryContainer = Ink,
    inversePrimary = InkDark,
    secondary = InkSecondary,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE4E7EC),
    onSecondaryContainer = Ink,
    tertiary = LightExtras.success,
    onTertiary = Color.White,
    tertiaryContainer = LightExtras.successContainer,
    onTertiaryContainer = LightExtras.onSuccessContainer,
    error = Color(0xFFB42318),
    onError = Color.White,
    errorContainer = LightExtras.dangerContainer,
    onErrorContainer = LightExtras.onDangerContainer,
    background = PageLight,
    onBackground = Ink,
    surface = SurfaceLight,
    onSurface = Ink,
    surfaceVariant = Surface2Light,
    onSurfaceVariant = InkSecondary,
    surfaceTint = SurfaceLight,
    inverseSurface = Ink,
    inverseOnSurface = InkDark,
    outline = OutlineLight,
    outlineVariant = BorderLight,
    scrim = Color.Black,
    surfaceBright = SurfaceLight,
    surfaceDim = Color(0xFFE6E8EC),
    surfaceContainerLowest = SurfaceLight,
    surfaceContainerLow = SurfaceLight,
    surfaceContainer = SurfaceLight,
    surfaceContainerHigh = SurfaceLight,
    surfaceContainerHighest = SurfaceLight,
)

private val DarkColors = darkColorScheme(
    primary = InkDark,
    onPrimary = Ink,
    primaryContainer = Surface2Dark,
    onPrimaryContainer = InkDark,
    inversePrimary = Ink,
    secondary = InkSecondaryDark,
    onSecondary = Ink,
    secondaryContainer = Color(0xFF2A303B),
    onSecondaryContainer = InkDark,
    tertiary = DarkExtras.success,
    onTertiary = Color(0xFF052B16),
    tertiaryContainer = DarkExtras.successContainer,
    onTertiaryContainer = DarkExtras.onSuccessContainer,
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = DarkExtras.dangerContainer,
    onErrorContainer = DarkExtras.onDangerContainer,
    background = PageDark,
    onBackground = InkDark,
    surface = SurfaceDark,
    onSurface = InkDark,
    surfaceVariant = Surface2Dark,
    onSurfaceVariant = InkSecondaryDark,
    surfaceTint = SurfaceDark,
    inverseSurface = InkDark,
    inverseOnSurface = Ink,
    outline = OutlineDark,
    outlineVariant = BorderDark,
    scrim = Color.Black,
    surfaceBright = Color(0xFF242934),
    surfaceDim = PageDark,
    surfaceContainerLowest = PageDark,
    surfaceContainerLow = SurfaceDark,
    surfaceContainer = SurfaceDark,
    surfaceContainerHigh = Color(0xFF1C2029),
    surfaceContainerHighest = Color(0xFF1C2029),
)

private val LocalMetroExtras = staticCompositionLocalOf { LightExtras }

/** Acceso a los colores propios del sistema (estados y Ruta Expresa). */
object MetroTheme {
    val extras: MetroExtraColors
        @Composable @ReadOnlyComposable get() = LocalMetroExtras.current
}

/**
 * Tema de la app (sistema "Andén claro") con modo claro y oscuro. [dynamicColor] usa Material You
 * (Android 12+); está desactivado por defecto para que el color quede reservado a las líneas.
 */
@Composable
fun MetroStgoTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit,
) {
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> DarkColors
        else -> LightColors
    }
    CompositionLocalProvider(LocalMetroExtras provides if (darkTheme) DarkExtras else LightExtras) {
        MaterialTheme(colorScheme = colorScheme, typography = MetroTypography, shapes = MetroShapes, content = content)
    }
}
