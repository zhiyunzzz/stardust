package com.stardust.app.ui.starmap

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/**
 * Compact single-row role options shared by the quick-capture sheet and the
 * star detail drawer. Each chip toggles only its own role; no mutual exclusion
 * is implied. Both chips inherit ChoiceChip's 48dp minimum touch target,
 * 0.5dp hairline border, flat fill and zero glow.
 */
@Composable
internal fun StarRoleRow(
    motherSelected: Boolean,
    whisperSelected: Boolean,
    onMotherChange: () -> Unit,
    onWhisperChange: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ChoiceChip(
            label = "母星",
            selected = motherSelected,
            onClick = onMotherChange,
        )
        ChoiceChip(
            label = "碎碎念",
            selected = whisperSelected,
            onClick = onWhisperChange,
        )
    }
}
