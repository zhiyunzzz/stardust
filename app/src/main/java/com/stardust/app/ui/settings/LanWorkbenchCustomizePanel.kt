package com.stardust.app.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.stardust.app.core.theme.DormancyMode
import com.stardust.app.core.theme.StarLinePattern
import com.stardust.app.ui.starmap.ActionButton
import com.stardust.app.ui.starmap.ChoiceChip
import com.stardust.app.ui.theme.StardustTheme
import com.stardust.app.ui.theme.StardustType
import com.stardust.app.ui.theme.stardustHairline
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * Mobile-side deep customization panel for the embedded LAN workbench UI.
 * All controls are >=48dp, flat high-contrast, zero blur/glow/emoji with
 * tabular numerals. Persistence goes through the ThemeValidator +
 * ThemeRepository seams in [LanWorkbenchCustomizeSection].
 */
@Composable
internal fun LanWorkbenchCustomizePanel(
    draft: LanWorkbenchCustomDraft,
    onDraftChange: (LanWorkbenchCustomDraft) -> Unit,
    onValidate: (LanWorkbenchCustomDraft) -> String?,
    onApply: suspend (LanWorkbenchCustomDraft) -> String?,
    onReset: suspend () -> String?,
    modifier: Modifier = Modifier,
) {
    val colors = StardustTheme.colors
    val scope = rememberCoroutineScope()
    var feedback by remember { mutableStateOf<String?>(null) }
    var isError by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(colors.surfaceSheet, RoundedCornerShape(6.dp))
            .border(stardustHairline(), colors.hairlineStrong, RoundedCornerShape(6.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        CustomizeRowHeader(
            title = "布局密度",
            meta = draft.density.label,
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            WorkbenchDensity.entries.forEach { option ->
                ChoiceChip(
                    label = option.label,
                    selected = draft.density == option,
                    onClick = {
                        onDraftChange(draft.copy(density = option))
                        feedback = null
                    },
                )
            }
        }

        HorizontalDivider(thickness = stardustHairline(), color = colors.hairline)

        CustomizeRowHeader(
            title = "胶片颗粒",
            meta = String.format(Locale.ROOT, "%.3f", draft.grainOpacityPreview),
        )
        StrengthTierRow(
            selected = draft.grainTier,
            onSelect = {
                onDraftChange(draft.copy(grainTier = it))
                feedback = null
            },
        )

        CustomizeRowHeader(
            title = "暗星密度",
            meta = String.format(Locale.ROOT, "%.2f", draft.l1DensityPreview),
        )
        StrengthTierRow(
            selected = draft.darkStarTier,
            onSelect = {
                onDraftChange(draft.copy(darkStarTier = it))
                feedback = null
            },
        )

        CustomizeRowHeader(
            title = "视差强度",
            meta = String.format(Locale.ROOT, "%.2f", draft.parallaxPreview),
        )
        StrengthTierRow(
            selected = draft.parallaxTier,
            onSelect = {
                onDraftChange(draft.copy(parallaxTier = it))
                feedback = null
            },
        )

        HorizontalDivider(thickness = stardustHairline(), color = colors.hairline)

        CustomizeRowHeader(
            title = "轨道与连线",
            meta = linePatternLabel(draft.linePattern),
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            StarLinePattern.entries.forEach { pattern ->
                ChoiceChip(
                    label = linePatternLabel(pattern),
                    selected = draft.linePattern == pattern,
                    onClick = {
                        onDraftChange(draft.copy(linePattern = pattern))
                        feedback = null
                    },
                )
            }
        }

        CustomizeRowHeader(
            title = "星点字形",
            meta = draft.glyphPreset.label,
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            GlyphPreset.entries.forEach { preset ->
                ChoiceChip(
                    label = preset.label,
                    selected = draft.glyphPreset == preset,
                    onClick = {
                        onDraftChange(draft.copy(glyphPreset = preset))
                        feedback = null
                    },
                )
            }
        }

        HorizontalDivider(thickness = stardustHairline(), color = colors.hairline)

        CustomizeRowHeader(
            title = "休眠暗化",
            meta = "${dormancyModeLabel(draft.dormancyMode)} · ${draft.dormancyDays}d",
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            DormancyMode.entries.forEach { mode ->
                ChoiceChip(
                    label = dormancyModeLabel(mode),
                    selected = draft.dormancyMode == mode,
                    onClick = {
                        onDraftChange(draft.copy(dormancyMode = mode))
                        feedback = null
                    },
                )
            }
            // Theme schema locks `starfield.dormancy.windowDays` to a 30-day const.
            listOf(30).forEach { days ->
                ChoiceChip(
                    label = "${days}d",
                    selected = draft.dormancyDays == days,
                    onClick = {
                        onDraftChange(draft.copy(dormancyDays = days))
                        feedback = null
                    },
                )
            }
        }

        CustomizeRowHeader(
            title = "色度护栏",
            meta = if (draft.chromaGuardEnabled) "开启" else "关闭",
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ChoiceChip(
                label = "开启",
                selected = draft.chromaGuardEnabled,
                onClick = {
                    onDraftChange(draft.copy(chromaGuardEnabled = true))
                    feedback = null
                },
            )
            ChoiceChip(
                label = "关闭",
                selected = !draft.chromaGuardEnabled,
                onClick = {
                    onDraftChange(draft.copy(chromaGuardEnabled = false))
                    feedback = null
                },
            )
        }

        HorizontalDivider(thickness = stardustHairline(), color = colors.hairline)

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ActionButton(
                text = "恢复默认",
                onClick = {
                    if (busy) return@ActionButton
                    busy = true
                    scope.launch {
                        val error = onReset()
                        busy = false
                        isError = error != null
                        feedback = error ?: "已恢复默认并同步到局域网工作台"
                    }
                },
            )
            Spacer(Modifier.weight(1f))
            ActionButton(
                text = "校验并应用",
                onClick = {
                    if (busy) return@ActionButton
                    val validationError = onValidate(draft)
                    if (validationError != null) {
                        isError = true
                        feedback = validationError
                    } else {
                        busy = true
                        scope.launch {
                            val applyError = onApply(draft)
                            busy = false
                            isError = applyError != null
                            feedback = applyError ?: "已生效并同步到局域网工作台"
                        }
                    }
                },
            )
        }
        if (busy) {
            Text(
                text = "正在保存…",
                style = StardustType.numericMeta,
                color = colors.textMuted,
            )
        }
        if (feedback != null) {
            Text(
                text = feedback!!,
                style = StardustType.numericMeta,
                color = if (isError) colors.dangerText else colors.textSecondary,
            )
        }
    }
}

@Composable
private fun CustomizeRowHeader(
    title: String,
    meta: String,
) {
    val colors = StardustTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = StardustType.bodyCompact,
            color = colors.textPrimary,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = meta,
            style = StardustType.numericMeta,
            color = colors.textMuted,
        )
    }
}

@Composable
private fun StrengthTierRow(
    selected: StrengthTier,
    onSelect: (StrengthTier) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        StrengthTier.entries.forEach { tier ->
            ChoiceChip(
                label = tier.label,
                selected = selected == tier,
                onClick = { onSelect(tier) },
            )
        }
    }
}

private fun linePatternLabel(pattern: StarLinePattern): String = when (pattern) {
    StarLinePattern.SOLID -> "实线"
    StarLinePattern.DASHED -> "虚线"
    StarLinePattern.DASH_DOT -> "点划线"
}

private fun dormancyModeLabel(mode: DormancyMode): String = when (mode) {
    DormancyMode.THRESHOLD -> "阈值"
    DormancyMode.RAMP -> "渐变"
}
