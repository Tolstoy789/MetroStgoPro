package com.metrostgo.app.presentation.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.dp

// Radios del sistema: 8 insignias, 14 avisos y selectores, 16 botones, 20 tarjetas.
val MetroShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

val ButtonShape = RoundedCornerShape(16.dp)
val NoticeShape = RoundedCornerShape(14.dp)
val BadgeShape = RoundedCornerShape(8.dp)
