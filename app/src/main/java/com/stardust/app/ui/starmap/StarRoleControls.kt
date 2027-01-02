package com.stardust.app.ui.starmap

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.stardust.app.ui.theme.StardustTheme

/**
 * Compact mutually-exclusive role options shared by quick capture and the star
 * detail drawer. Main-map nodes now render solid status silhouettes only, so
 * mother stars no longer paint a lower marker arc; whisper stars dim visually.
 * Selecting one role clears the other at the UI boundary.
 *
 * [onValidateRoleChange] is a seam reserved for dsh to plug in persistence /
 * conflict validation before committing role changes.
 */
@Composable
internal fun StarRoleRow(
    motherSelected: Boolean,
    whisperSelected: Boolean,
    onMotherChange: () -> Unit,
    onWhisperChange: () -> Unit,
    modifier: Modifier = Modifier,
    onRoleToggle: ((nextMother: Boolean, nextWhisper: Boolean) -> Unit)? = null,
    onValidateRoleChange: ((nextMother: Boolean, nextWhisper: Boolean) -> String?)? = null,
    onValidationError: ((String?) -> Unit)? = null,
) {
    val colors = StardustTheme.colors
    fun handleToggle(targetMother: Boolean, targetWhisper: Boolean, fallback: () -> Unit) {
        val error = onValidateRoleChange?.invoke(targetMother, targetWhisper)
        if (error != null) {
            onValidationError?.invoke(error)
            return
        }
        onValidationError?.invoke(null)
        if (onRoleToggle != null) {
            onRoleToggle(targetMother, targetWhisper)
        } else {
            fallback()
        }
    }
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ChoiceChip(
            label = "母星",
            selected = motherSelected,
            dot = StarMarkerArcs.motifColorFor(colors),
            onClick = {
                val nextMother = !motherSelected
                handleToggle(targetMother = nextMother, targetWhisper = false, fallback = onMotherChange)
            },
        )
        ChoiceChip(
            label = "碎碎念",
            selected = whisperSelected,
            onClick = {
                val nextWhisper = !whisperSelected
                handleToggle(targetMother = false, targetWhisper = nextWhisper, fallback = onWhisperChange)
            },
        )
    }
}
