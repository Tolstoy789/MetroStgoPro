package com.metrostgo.app.presentation.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

// Roboto del sistema con cifras tabulares ("tnum"): 08:41 y 08:44 ocupan el mismo ancho y los
// números no "bailan" al recalcular. Escala del sistema Andén claro.
private const val TABULAR = "tnum"

private fun style(size: Int, line: Int, weight: FontWeight, spacing: Double = 0.0) = TextStyle(
    fontFamily = FontFamily.Default,
    fontSize = size.sp,
    lineHeight = line.sp,
    fontWeight = weight,
    letterSpacing = spacing.sp,
    fontFeatureSettings = TABULAR,
)

val MetroTypography = Typography(
    // Cifra: el tiempo total del viaje.
    displayLarge = style(57, 64, FontWeight.Bold, -0.5),
    displayMedium = style(48, 52, FontWeight.Bold, -0.5),
    displaySmall = style(44, 44, FontWeight.Bold, -0.8),
    headlineLarge = style(32, 40, FontWeight.Bold),
    headlineMedium = style(28, 34, FontWeight.Bold),
    // Hora de llegada.
    headlineSmall = style(22, 28, FontWeight.Bold),
    // Títulos de pantalla.
    titleLarge = style(20, 26, FontWeight.Bold),
    // Nombre de estación.
    titleMedium = style(16, 22, FontWeight.SemiBold),
    titleSmall = style(14, 20, FontWeight.SemiBold),
    bodyLarge = style(16, 24, FontWeight.Normal),
    // Cuerpo.
    bodyMedium = style(15, 22, FontWeight.Normal),
    // Detalle: estaciones, minutos, frecuencia.
    bodySmall = style(13, 18, FontWeight.Normal),
    labelLarge = style(14, 20, FontWeight.SemiBold),
    // Nota: lo mínimo; nada imprescindible para viajar va más chico.
    labelMedium = style(12, 17, FontWeight.Medium),
    // Rótulos de sección (RECIENTES, ORDENAR POR) en mayúsculas.
    labelSmall = style(12, 16, FontWeight.SemiBold, 0.6),
)
