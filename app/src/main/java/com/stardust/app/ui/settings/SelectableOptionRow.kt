package com.stardust.app.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.stardust.app.ui.theme.StardustTheme
import com.stardust.app.ui.theme.StardustType
import com.stardust.app.ui.theme.pressFill
import com.stardust.app.ui.theme.pressOutline
import com.stardust.app.ui.theme.selectionFill
import com.stardust.app.ui.theme.selectionIndicatorBar
import com.stardust.app.ui.theme.selectionOutline

/**
 * Shared whole-row radio card for settings and theme presets.
 *
 * Selected: pale neutral fill + 1dp selectionOutline + inset 2dp flat indicator bar.
 * Pressed (unselected): quiet pressFill + same outline weight. Unselected: transparent
 * so the card surface shows through; callers draw the 0.5dp hairline separators.
 * The row keeps its visual selected state when re-clicked; the caller makes the click a no-op.
 */
@Composable
internal fun SelectableOptionRow(
    title: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    meta: String = if (selected) "当前" else "可选",
    leadingIcon: (@Composable (Color) -> Unit)? = null,
) {
    val colors = StardustTheme.colors
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val active = selected || pressed
    val shape = RoundedCornerShape(6.dp)
    val fill = when {
        selected -> colors.selectionFill
        pressed -> colors.pressFill
        else -> Color.Transparent
    }
    val outline = if (selected) colors.selectionOutline else colors.pressOutline
    val contentColor = if (active) colors.textPrimary else colors.textSecondary

    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clip(shape)
            .background(fill, shape)
            .then(if (active) Modifier.border(1.dp, outline, shape) else Modifier)
            .selectable(
                selected = selected,
                interactionSource = interactionSource,
                indication = null,
                role = Role.RadioButton,
                onClick = onClick,
            )
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (selected) {
            Box(
                modifier = Modifier
                    .width(2.dp)
                    .height(28.dp)
                    .background(colors.selectionIndicatorBar),
            )
            Spacer(Modifier.width(10.dp))
        }
        if (leadingIcon != null) {
            leadingIcon(contentColor)
            Spacer(Modifier.width(12.dp))
        }
        Text(
            text = title,
            style = if (active) {
                StardustType.body.copy(fontWeight = FontWeight.Medium)
            } else {
                StardustType.body
            },
            color = contentColor,
            maxLines = 1,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = meta,
            style = StardustType.numericMeta,
            color = colors.textSecondary,
            maxLines = 1,
        )
    }
}
