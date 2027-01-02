package com.stardust.app.ui.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.stardust.app.StardustApp
import com.stardust.app.core.settings.StardustSettings
import com.stardust.app.core.settings.TouchEffectMode
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * Haptic feedback routed through the user's independent
 * [com.stardust.app.core.settings.StardustSettings.touchEffectMode]: with
 * [TouchEffectMode.OFF] every tap / long-press vibration is suppressed while
 * the surrounding gesture still completes with the same timing.
 */
@Composable
internal fun rememberStardustHapticFeedback(): HapticFeedback {
    val raw = LocalHapticFeedback.current
    val context = LocalContext.current
    val preferences = remember(context) {
        (context.applicationContext as? StardustApp)?.container?.settingsPreferences
    }
    val fallback = remember { MutableStateFlow(StardustSettings()) }
    val settings by (preferences?.settings ?: fallback).collectAsStateWithLifecycle()
    val enabled = rememberUpdatedState(settings.touchEffectMode == TouchEffectMode.SUBTLE)
    return remember(raw) {
        object : HapticFeedback {
            override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) {
                if (enabled.value) raw.performHapticFeedback(hapticFeedbackType)
            }
        }
    }
}
