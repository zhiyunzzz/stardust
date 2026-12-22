package com.stardust.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.stardust.app.ui.components.StardustIcon
import com.stardust.app.ui.components.StardustIconButton
import com.stardust.app.ui.icons.StardustIcons
import com.stardust.app.ui.theme.StardustTheme
import com.stardust.app.ui.theme.StardustType
import com.stardust.app.ui.theme.filmGrain
import com.stardust.app.ui.theme.stardustHairline

/**
 * S1a foundation preview: the real Deep Space visual base (gradient, two very
 * faint nebula washes, tiled 256px film grain, 56dp top bar, empty state and
 * a bottom-centre add button) built only from Stardust design tokens.
 *
 * Pass [nightVision] = true for the dark-red L3 palette. Night vision is a
 * preview-only toggle in S1a; it must never become a default L0 page control.
 */
@Composable
fun FoundationPreview(
    modifier: Modifier = Modifier,
    nightVision: Boolean = false,
) {
    StardustTheme(nightVision = nightVision) {
        StardustFoundationScreen(modifier = modifier)
    }
}

@Composable
private fun StardustFoundationScreen(modifier: Modifier = Modifier) {
    val colors = StardustTheme.colors
    Box(
        modifier = modifier
            .fillMaxSize()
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
            .filmGrain(),
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            StardustTopBar()
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .height(stardustHairline())
                    .background(colors.hairline)
            )
            StardustEmptyState(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
            )
        }

        StardustAddStarButton(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 18.dp),
            onClick = {},
        )
    }
}

@Composable
private fun StardustTopBar() {
    val colors = StardustTheme.colors
    val hairline = stardustHairline()
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .height(56.dp)
                .padding(start = 20.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "星屑",
                style = StardustType.brandWordmark,
                color = colors.textPrimary,
            )
            Spacer(Modifier.width(12.dp))
            Box(
                modifier = Modifier
                    .width(hairline)
                    .height(12.dp)
                    .background(colors.hairlineStrong)
            )
            Spacer(Modifier.width(12.dp))
            Text(
                text = "0 颗星",
                style = StardustType.numericMeta,
                color = colors.textSecondary,
            )
            Spacer(Modifier.weight(1f))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.End,
            ) {
                StardustIconButton(
                    icon = StardustIcons.ViewSwitch,
                    contentDescription = "切换星图与列表",
                    onClick = {},
                    tint = colors.textSecondary,
                )
                StardustIconButton(
                    icon = StardustIcons.Search,
                    contentDescription = "搜索星屑",
                    onClick = {},
                    tint = colors.textSecondary,
                )
                StardustIconButton(
                    icon = StardustIcons.Focus,
                    contentDescription = "进入专注",
                    onClick = {},
                    tint = colors.textSecondary,
                )
                StardustIconButton(
                    icon = StardustIcons.More,
                    contentDescription = "更多",
                    onClick = {},
                    tint = colors.textSecondary,
                )
            }
        }
    }
}

@Composable
private fun StardustEmptyState(modifier: Modifier = Modifier) {
    val colors = StardustTheme.colors
    Box(
        modifier = modifier,
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            StardustIcon(
                imageVector = StardustIcons.Reignite,
                contentDescription = null,
                tint = colors.tickMuted.copy(alpha = 0.72f),
                size = 24.dp,
            )
            Spacer(Modifier.height(16.dp))
            Text(
                text = "轻点底栏落星",
                style = StardustType.bodyCompact,
                color = colors.textMuted,
            )
        }
    }
}

@Composable
private fun StardustAddStarButton(
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val colors = StardustTheme.colors
    Box(
        modifier = modifier
            .size(56.dp)
            .border(
                width = stardustHairline(),
                color = colors.hairlineStrong,
                shape = CircleShape,
            )
            .clip(CircleShape)
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        StardustIcon(
            imageVector = StardustIcons.Plus,
            contentDescription = "记录一颗星",
            tint = colors.accentPrimary,
            size = 52.dp,
        )
    }
}

@Preview(
    name = "Foundation - Deep Space",
    showBackground = true,
    backgroundColor = 0xFF070A10,
    widthDp = 360,
    heightDp = 760,
)
@Composable
private fun FoundationDeepSpacePreview() {
    FoundationPreview()
}

@Preview(
    name = "Foundation - Night Vision",
    showBackground = true,
    backgroundColor = 0xFF0A0404,
    widthDp = 360,
    heightDp = 760,
)
@Composable
private fun FoundationNightVisionPreview() {
    FoundationPreview(nightVision = true)
}
