package com.stardust.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import com.stardust.app.ui.theme.StardustPalette
import com.stardust.app.ui.theme.filmGrain

/**
 * The shared L0 sky: vertical deep-space gradient, two very faint nebula
 * washes, then the tiled 256px nearest-neighbour grain on top.
 */
@Composable
fun Modifier.stardustSkyBackground(colors: StardustPalette): Modifier = this
    .background(
        Brush.verticalGradient(
            0f to colors.backgroundTop,
            0.46f to colors.backgroundMid,
            1f to colors.backgroundBottom,
        )
    )
    .drawBehind {
        // Cool wash drifting in from the upper right.
        drawRect(
            brush = Brush.radialGradient(
                colors = listOf(colors.nebulaCool, colors.nebulaCool.copy(alpha = 0f)),
                center = Offset(size.width * 0.82f, size.height * 0.10f),
                radius = size.width * 0.86f,
            )
        )
        // Warm wash low on the left, like distant starlight on dust.
        drawRect(
            brush = Brush.radialGradient(
                colors = listOf(colors.nebulaWarm, colors.nebulaWarm.copy(alpha = 0f)),
                center = Offset(size.width * 0.10f, size.height * 0.80f),
                radius = size.width * 0.78f,
            )
        )
    }
    .filmGrain()
