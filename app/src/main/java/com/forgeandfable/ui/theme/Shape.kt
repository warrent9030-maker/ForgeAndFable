package com.forgeandfable.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.dp

/*
 * Corner radii mapped from the Tailwind config:
 *   DEFAULT  : 0.25rem ≈ 4.dp
 *   lg       : 0.5rem  ≈ 8.dp
 *   xl       : 0.75rem ≈ 12.dp
 *   full     : 9999px  (circular)
 */
val ForgeAndFableShapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small      = RoundedCornerShape(8.dp),
    medium     = RoundedCornerShape(12.dp),
    large      = RoundedCornerShape(12.dp),
    extraLarge = RoundedCornerShape(16.dp),
)
