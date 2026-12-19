package com.metrostgo.app.presentation.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

// Sistema visual "Andén claro": neutros fríos y luminosos; el color se reserva para las líneas
// del Metro. La acción principal va en tinta. El rojo del ícono (#B3261E) vive solo en la marca.

val Ink = Color(0xFF0E1116) // 18,9:1 sobre blanco
val InkSecondary = Color(0xFF4A5361) // 7,8:1
val InkMuted = Color(0xFF5B6472) // 6,0:1
val PageLight = Color(0xFFF4F5F7)
val SurfaceLight = Color(0xFFFFFFFF)
val Surface2Light = Color(0xFFEEF0F3)
val BorderLight = Color(0xFFE2E5EA)
val OutlineLight = Color(0xFF737C8A)
val BrandRed = Color(0xFFB3261E)

val PageDark = Color(0xFF0E1116)
val SurfaceDark = Color(0xFF171A21)
val Surface2Dark = Color(0xFF232833)
val BorderDark = Color(0xFF2C313A)
val OutlineDark = Color(0xFF7D8592)
val InkDark = Color(0xFFE8EAED)
val InkSecondaryDark = Color(0xFFB4BAC4)
val InkMutedDark = Color(0xFF9AA2AE)

/** Colores de estado y de Ruta Expresa que Material 3 no trae. */
@Immutable
data class MetroExtraColors(
    val muted: Color,
    val border: Color,
    val surface2: Color,
    val success: Color,
    val successContainer: Color,
    val onSuccessContainer: Color,
    val warningContainer: Color,
    val onWarningContainer: Color,
    val dangerContainer: Color,
    val onDangerContainer: Color,
    /** Letra R sobre este fondo: 5,9:1 con blanco. */
    val expressRed: Color,
    /** Letra V sobre este fondo: 4,6:1 con blanco. */
    val expressGreen: Color,
    val expressCommon: Color,
)

val LightExtras = MetroExtraColors(
    muted = InkMuted,
    border = BorderLight,
    surface2 = Surface2Light,
    success = Color(0xFF137A3F),
    successContainer = Color(0xFFDDF1E5),
    onSuccessContainer = Color(0xFF0B5B2E),
    warningContainer = Color(0xFFFFF4E0),
    onWarningContainer = Color(0xFF5C3200),
    dangerContainer = Color(0xFFFDE8E6),
    onDangerContainer = Color(0xFF8C1D18),
    expressRed = Color(0xFFC8102E),
    expressGreen = Color(0xFF00875A),
    expressCommon = InkMuted,
)

val DarkExtras = MetroExtraColors(
    muted = InkMutedDark,
    border = BorderDark,
    surface2 = Surface2Dark,
    success = Color(0xFF5BC489),
    successContainer = Color(0xFF133D26),
    onSuccessContainer = Color(0xFFBFEBD0),
    warningContainer = Color(0xFF3D2A0A),
    onWarningContainer = Color(0xFFFFDCA8),
    dangerContainer = Color(0xFF4A1612),
    onDangerContainer = Color(0xFFFFDAD5),
    expressRed = Color(0xFFC8102E),
    expressGreen = Color(0xFF00875A),
    expressCommon = Color(0xFF5B6472),
)
