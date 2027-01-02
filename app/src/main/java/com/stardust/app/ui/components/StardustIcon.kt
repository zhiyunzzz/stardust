package com.stardust.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.stardust.app.ui.theme.StardustTheme
import com.stardust.app.ui.theme.pressFill

/** Visual icon size: 22dp, inside the 20-22dp design range. */
val StardustIconVisualSize: Dp = 22.dp

/** Minimum interactive target for any icon-only control (Material a11y floor). */
val StardustTouchTarget: Dp = 48.dp

/**
 * A tinted 1.25dp line icon. Does not enlarge its touch target by itself;
 * use [StardustIconButton] for interactive icons.
 */
@Composable
fun StardustIcon(
    imageVector: ImageVector,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    tint: Color = StardustTheme.colors.textSecondary,
    size: Dp = StardustIconVisualSize,
) {
    Icon(
        imageVector = imageVector,
        contentDescription = contentDescription,
        modifier = modifier.size(size),
        tint = tint,
    )
}

/**
 * An icon button with a 48dp circular hit area and a 22dp visual icon.
 * Adjacent icon buttons use zero extra spacing so their 48dp targets tile
 * cleanly along the top bar. Uses a flat neutral press tint so every
 * icon control gives immediate tactile/visual feedback without glow or blur.
 */
@Composable
fun StardustIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = StardustTheme.colors.textSecondary,
    enabled: Boolean = true,
) {
    val colors = StardustTheme.colors
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val effectiveFill = if (enabled && pressed) colors.pressFill else Color.Transparent
    val effectiveTint = when {
        !enabled -> colors.textMuted
        pressed -> colors.textPrimary
        else -> tint
    }
    Box(
        modifier = modifier
            .size(StardustTouchTarget)
            .clip(CircleShape)
            .background(effectiveFill, CircleShape)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        StardustIcon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = effectiveTint,
        )
    }
}
