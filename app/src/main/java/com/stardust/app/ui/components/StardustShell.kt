package com.stardust.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.annotation.DrawableRes
import com.stardust.app.R
import com.stardust.app.ui.icons.StardustIcons
import com.stardust.app.ui.theme.StardustTheme
import com.stardust.app.ui.theme.StardustType
import com.stardust.app.ui.theme.stardustHairline

/**
 * L0 top bar shared by the star map and the foundation preview.
 *
 * 56dp bar plus status-bar inset; brand + tabular total on the left, exactly
 * four 48dp icon targets on the right with zero gap (4 × 48dp = 192dp).
 */
@Composable
fun StardustTopBar(
    totalCount: Int,
    modifier: Modifier = Modifier,
    onViewSwitch: () -> Unit = {},
    onSearch: () -> Unit = {},
    onFocus: () -> Unit = {},
    onMore: () -> Unit = {},
) {
    val colors = StardustTheme.colors
    val hairline = stardustHairline()
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .height(56.dp)
                .padding(start = 20.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "星记",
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
                text = "$totalCount 颗星",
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
                    onClick = onViewSwitch,
                    tint = colors.textSecondary,
                )
                StardustIconButton(
                    icon = StardustIcons.Search,
                    contentDescription = "搜索星记",
                    onClick = onSearch,
                    tint = colors.textSecondary,
                )
                StardustIconButton(
                    icon = StardustIcons.Focus,
                    contentDescription = "进入专注",
                    onClick = onFocus,
                    tint = colors.textSecondary,
                )
                StardustIconButton(
                    icon = StardustIcons.More,
                    contentDescription = "更多",
                    onClick = onMore,
                    tint = colors.textSecondary,
                )
            }
        }
    }
}

/**
 * Quiet empty state: one muted spark and a single instructional line. No
 * slogans, no cards, no illustrations.
 */
@Composable
fun StardustEmptyHint(
    modifier: Modifier = Modifier,
    @DrawableRes drawableRes: Int = R.drawable.ic_empty_reticle,
) {
    val colors = StardustTheme.colors
    Box(
        modifier = modifier,
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(
                painter = painterResource(drawableRes),
                contentDescription = null,
                modifier = Modifier.size(56.dp),
                tint = colors.tickMuted.copy(alpha = 0.72f),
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

/**
 * The single L0 primary action: a 56dp hit area carrying a 52dp thin-line
 * circle-plus and a physical 1px `hairlineStrong` ring. Centred at the bottom
 * and horizontally aligned with Fit All.
 */
@Composable
fun StardustAddStarButton(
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
