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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.stardust.app.ui.components.StardustIconButton
import com.stardust.app.ui.icons.StardustIcons
import com.stardust.app.ui.theme.StardustTheme
import com.stardust.app.ui.theme.StardustType
import com.stardust.app.ui.theme.stardustHairline

/**
 * Minimal S2b settings skeleton reached from the top bar's `...` action.
 *
 * Full grouped contract for later slices (not all controls are implemented yet):
 *  - 星图与视觉：30 天暗化（S2b 生效）、星座注记（S2b 生效）、短标题截断（S2b 生效）、显示已落地星点（S6 计划）
 *  - 动效与手势：跟随系统减动效（S2b 生效）、长按拖星 + 4 秒撤销（S2b 生效）、手势灵敏度（S2b 计划）
 *  - 分类与删星偏好：分类管理与排序（S3 计划）、删除二次确认固定三选一（S2b 生效）、默认删星方式（不提供默认，必须每次选择）
 *  - Focus / 暗红夜视 / 防烧屏：暗红夜视（S5 计划）、DND 接管与自愈（S5 计划）、OLED 防烧屏微移（S5 计划）
 *  - 本地备份与导出：MD / JSON / 离线 HTML 导出（S6 计划）、JSON 导入冲突策略（S6 计划）
 *  - LAN 工作台与 PIN：启动工作台（S7 计划）、重置 PIN / 吊销会话（S7 计划）
 *  - 诊断与关于：版本信息（S2b 已显示）、诊断日志（S7 之后计划）
 *
 * Unimplemented rows are visibly marked with their planned slice; no row is
 * a fake switch. No blur / emoji / neon; all hit targets are >= 48dp.
 */
@Composable
fun StardustSettingsScreen(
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
                contentDescription = "返回星图",
                onClick = onBack,
                tint = colors.textPrimary,
            )
            Spacer(Modifier.padding(start = 4.dp))
            Text(text = "设置", style = StardustType.pageTitle, color = colors.textPrimary)
            Spacer(Modifier.weight(1f))
            Text(text = "星屑 0.1", style = StardustType.numericMeta, color = colors.textMuted)
        }
        HorizontalDivider(thickness = stardustHairline(), color = colors.hairline)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 14.dp),
        ) {
            for (section in SETTINGS_SECTIONS) {
                Text(
                    text = section.title,
                    style = StardustType.constellationLabel,
                    color = colors.textMuted,
                    modifier = Modifier.padding(top = 16.dp, bottom = 4.dp),
                )
                for (row in section.rows) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = row.title,
                            style = StardustType.body,
                            color = colors.textPrimary,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            text = row.state,
                            style = StardustType.numericMeta,
                            color = if (row.live) colors.textSecondary else colors.textMuted,
                        )
                    }
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

private data class SettingsRow(val title: String, val state: String, val live: Boolean = false)

private data class SettingsSection(val title: String, val rows: List<SettingsRow>)

private val SETTINGS_SECTIONS = listOf(
    SettingsSection(
        "星图与视觉",
        listOf(
            SettingsRow("30 天旧碎片暗化", "已生效 · S2b", live = true),
            SettingsRow("星座注记（后代 ≥ 3 且已命名）", "已生效 · S2b", live = true),
            SettingsRow("短标题：首行 13 码点截断", "已生效 · S2b", live = true),
            SettingsRow("显示已落地星点", "计划 · S6"),
        ),
    ),
    SettingsSection(
        "动效与手势",
        listOf(
            SettingsRow("跟随系统减动效 / 省电冻结", "已生效 · S2b", live = true),
            SettingsRow("长按拖星 · 4 秒撤销", "已生效 · S2b", live = true),
            SettingsRow("手势灵敏度", "计划 · S2b 后续"),
        ),
    ),
    SettingsSection(
        "分类与删星偏好",
        listOf(
            SettingsRow("分类管理与排序", "计划 · S3"),
            SettingsRow("删除二次确认（上挂 / 整树 / 取消）", "已生效 · S2b", live = true),
            SettingsRow("默认删星方式", "不提供默认 · 每次必须选择", live = true),
        ),
    ),
    SettingsSection(
        "Focus / 暗红夜视 / 防烧屏",
        listOf(
            SettingsRow("暗红夜视", "计划 · S5"),
            SettingsRow("专注 DND 接管与自愈", "计划 · S5"),
            SettingsRow("OLED 防烧屏微移", "计划 · S5"),
        ),
    ),
    SettingsSection(
        "本地备份与导出",
        listOf(
            SettingsRow("Markdown / JSON / 离线 HTML 导出", "计划 · S6"),
            SettingsRow("JSON 导入预览与冲突策略", "计划 · S6"),
        ),
    ),
    SettingsSection(
        "LAN 工作台与 PIN",
        listOf(
            SettingsRow("启动局域网工作台", "计划 · S7"),
            SettingsRow("重置 PIN / 吊销会话", "计划 · S7"),
        ),
    ),
    SettingsSection(
        "诊断与关于",
        listOf(
            SettingsRow("版本信息", "星屑 0.1 · 已显示", live = true),
            SettingsRow("诊断日志", "计划 · S7 之后"),
        ),
    ),
)
