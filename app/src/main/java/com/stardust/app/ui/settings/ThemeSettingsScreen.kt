package com.stardust.app.ui.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.stardust.app.BuildConfig
import com.stardust.app.ui.components.StardustIconButton
import com.stardust.app.ui.icons.StardustIcons
import com.stardust.app.ui.starmap.SectionLabel
import com.stardust.app.ui.theme.StardustTheme
import com.stardust.app.ui.theme.StardustType
import com.stardust.app.ui.theme.stardustHairline

/**
 * Secondary settings page owning theme presets, theme-pack import/export and
 * reset-to-default so the main settings list stays concise.
 */
@Composable
internal fun ThemeSettingsScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = onBack)
    val colors = StardustTheme.colors
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.backgroundTop)
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
                .padding(start = 8.dp, end = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            StardustIconButton(
                icon = StardustIcons.Back,
                contentDescription = "返回设置",
                onClick = onBack,
                tint = colors.textPrimary,
            )
            Spacer(Modifier.width(4.dp))
            Text(
                text = "主题与外观",
                style = StardustType.pageTitle,
                color = colors.textPrimary,
            )
            Spacer(Modifier.weight(1f))
            Text(
                text = "星记 ${BuildConfig.VERSION_NAME}",
                style = StardustType.numericMeta,
                color = colors.textMuted,
            )
        }
        HorizontalDivider(thickness = stardustHairline(), color = colors.hairline)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 14.dp),
        ) {
            SectionLabel("主题预设与主题包")
            ThemeSettingsBlock()
            SectionLabel("局域网工作台编辑")
            LanWorkbenchControlCard(
                heading = "局域网工作台 · 光学暗房编辑",
                startLabel = "启动局域网工作台",
                compactEditGate = true,
                modifier = Modifier.padding(top = 6.dp),
            )
            Spacer(Modifier.height(24.dp))
        }
    }
}
