package com.stardust.app.ui.focus

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.stardust.app.data.local.entity.CategoryEntity
import com.stardust.app.focus.FocusAntiBurnIn
import com.stardust.app.focus.FocusClockFormat
import com.stardust.app.focus.FocusPhase
import com.stardust.app.focus.FocusSessionController
import com.stardust.app.focus.FocusShift
import com.stardust.app.focus.FocusUiState
import com.stardust.app.focus.setFocusKeepScreenOn
import com.stardust.app.focus.setFocusScreenDimmed
import com.stardust.app.focus.startFocusLockTaskIfNeeded
import com.stardust.app.focus.stopFocusLockTaskIfNeeded
import com.stardust.app.ui.starmap.ActionButton
import com.stardust.app.ui.starmap.StarRenderSnapshot
import com.stardust.app.ui.starmap.StarfieldSystemMode
import com.stardust.app.ui.theme.LocalStardustPalette
import com.stardust.app.ui.theme.StardustPalette
import com.stardust.app.ui.theme.StardustTheme
import com.stardust.app.ui.theme.StardustType
import com.stardust.app.ui.theme.motion.StardustHaptics
import com.stardust.app.ui.theme.motion.StardustMotionSpec
import com.stardust.app.ui.theme.stardustHairline
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * S5 focus flow orchestrator. Setup is a bottom sheet over the star map; every
 * other phase is a full-screen stage. Window flags and lock task are derived
 * here from the controller state, never from the settings page itself.
 */
@Composable
internal fun FocusHost(
    controller: FocusSessionController,
    state: FocusUiState,
    snapshot: StarRenderSnapshot,
    categories: List<CategoryEntity>,
    systemMode: StarfieldSystemMode,
    modifier: Modifier = Modifier,
) {
    val phase = state.phase
    val active = state.active
    if (phase == FocusPhase.IDLE) return
    val motionEnabled = systemMode.motionEnabled

    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val scope = rememberCoroutineScope()
    var nowElapsed by remember { mutableLongStateOf(controller.nowElapsedMillis()) }
    var lastInteractionElapsed by remember(active?.sessionId) {
        mutableLongStateOf(controller.nowElapsedMillis())
    }
    var dimmed by remember(active?.sessionId) { mutableStateOf(false) }

    // Re-check airplane / DND access after returning from system settings, and
    // reconcile any residual DND snapshot when the activity resumes.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        controller.onAppForegrounded()
        controller.refreshPreflight()
    }

    BackHandler(enabled = phase != FocusPhase.IDLE) {
        when (phase) {
            FocusPhase.SETUP -> controller.dismissSetup()
            FocusPhase.PREFLIGHT -> controller.backToSetup()
            FocusPhase.ACTIVE -> controller.requestEscapeConfirm()
            FocusPhase.ESCAPE_CONFIRM -> controller.cancelEscapeConfirm()
            FocusPhase.SUMMARY -> controller.dismissSummary()
            FocusPhase.METEOR, FocusPhase.ENDING -> Unit
            FocusPhase.IDLE -> Unit
        }
    }

    val keepAwake = phase == FocusPhase.ACTIVE ||
        phase == FocusPhase.ESCAPE_CONFIRM ||
        phase == FocusPhase.METEOR ||
        phase == FocusPhase.ENDING
    val dimScreen = phase == FocusPhase.ACTIVE && dimmed
    SideEffect {
        activity?.setFocusKeepScreenOn(keepAwake)
        activity?.setFocusScreenDimmed(dimScreen)
    }

    // startLockTask happens only after the user has returned from flight-mode
    // settings, pressed Start, and the controller has entered ACTIVE.
    LaunchedEffect(phase, active?.sessionId) {
        when (phase) {
            FocusPhase.ACTIVE -> activity?.startFocusLockTaskIfNeeded()
            FocusPhase.ENDING, FocusPhase.SUMMARY -> {
                activity?.setFocusScreenDimmed(false)
                activity?.setFocusKeepScreenOn(false)
                activity?.stopFocusLockTaskIfNeeded()
            }
            else -> Unit
        }
    }

    // If the Activity was recreated after the controller already reached
    // ENDING, finish restoring DND and saving the session from the new scope.
    LaunchedEffect(phase, active?.sessionId) {
        if (phase == FocusPhase.ENDING && active != null) {
            controller.resumeEnding()
        }
    }

    // 1 Hz clock + automatic dim after 30s without touch. Every interaction
    // resets the idle window; leaving ACTIVE always restores brightness.
    LaunchedEffect(phase, active?.sessionId) {
        if (phase != FocusPhase.ACTIVE && phase != FocusPhase.ESCAPE_CONFIRM) {
            dimmed = false
            return@LaunchedEffect
        }
        val startedAt = active?.sessionId
        while (true) {
            val now = controller.nowElapsedMillis()
            nowElapsed = now
            controller.tick()
            val current = controller.state.value
            if (current.active?.sessionId != startedAt) break
            if (current.phase == FocusPhase.ACTIVE) {
                if (now - lastInteractionElapsed >= FocusAntiBurnIn.DIM_AFTER_MILLIS) {
                    dimmed = true
                }
            } else if (current.phase == FocusPhase.ESCAPE_CONFIRM) {
                dimmed = false
            } else {
                dimmed = false
                break
            }
            val activeNow = current.active
            val waitMillis = when {
                activeNow == null -> 100L
                activeNow.isUnlimited -> {
                    // Unlimited never counts down: align ticks to the elapsed
                    // count-up second boundary instead of remainingMillis().
                    val elapsed = activeNow.elapsedMillis(now)
                    val untilNextSecond = 1000L - (elapsed % 1000L)
                    (if (untilNextSecond == 0L) 1000L else untilNextSecond).coerceAtLeast(50L)
                }
                else -> {
                    val remaining = activeNow.remainingMillis(now)
                    val untilNextSecond = remaining % 1000L
                    if (remaining <= 0L) {
                        100L
                    } else {
                        (if (untilNextSecond == 0L) 1000L else untilNextSecond).coerceAtLeast(50L)
                    }
                }
            }
            delay(waitMillis)
        }
    }

    val motionShift = remember(phase, active?.sessionId, motionEnabled, nowElapsed) {
        if (
            (phase == FocusPhase.ACTIVE || phase == FocusPhase.ESCAPE_CONFIRM) &&
            active != null
        ) {
            val elapsed = active.elapsedMillis(nowElapsed).coerceAtLeast(0L)
            FocusAntiBurnIn.shiftFor(
                tick = elapsed / FocusAntiBurnIn.SHIFT_INTERVAL_MILLIS,
                motionEnabled = motionEnabled,
            )
        } else {
            FocusShift(0f, 0f)
        }
    }

    val categoryName = remember(state.draft.categoryId, categories) {
        categories.firstOrNull { it.id == state.draft.categoryId }?.name
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .pointerInput(phase, active?.sessionId) {
                if (phase != FocusPhase.ACTIVE && phase != FocusPhase.ESCAPE_CONFIRM) {
                    return@pointerInput
                }
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        if (event.changes.any { change -> change.pressed }) {
                            val now = controller.nowElapsedMillis()
                            nowElapsed = now
                            lastInteractionElapsed = now
                            dimmed = false
                        }
                    }
                }
            },
    ) {
        when (phase) {
            FocusPhase.IDLE -> Unit
            FocusPhase.SETUP -> {
                FocusSetupSheet(
                    draft = state.draft,
                    categories = categories,
                    onMinutesChanged = controller::updateDraftMinutes,
                    onCategoryChanged = controller::updateDraftCategory,
                    onNightVisionToggled = {
                        controller.updateDraftNightVision(!state.draft.nightVision)
                    },
                    onDismiss = controller::dismissSetup,
                    onNext = controller::continueToPreflight,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            FocusPhase.PREFLIGHT -> {
                val preflight = state.preflight
                FocusPreflightScreen(
                    plannedMinutes = state.draft.plannedMinutes,
                    categoryName = categoryName,
                    airplaneModeOn = preflight?.airplaneModeOn == true,
                    dndAccessGranted = preflight?.dndAccessGranted == true,
                    nightVision = state.draft.nightVision,
                    onBack = controller::backToSetup,
                    onOpenAirplaneSettings = {
                        context.launchFocusSettings(Settings.ACTION_AIRPLANE_MODE_SETTINGS)
                    },
                    onOpenDndSettings = {
                        context.launchFocusSettings(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)
                    },
                    onStart = {
                        scope.launch {
                            controller.refreshPreflight()
                            if (controller.state.value.preflight?.airplaneModeOn == true) {
                                controller.beginFocus()
                                nowElapsed = controller.nowElapsedMillis()
                                lastInteractionElapsed = nowElapsed
                                dimmed = false
                            }
                        }
                    },
                )
            }
            FocusPhase.ACTIVE, FocusPhase.ESCAPE_CONFIRM -> {
                if (active != null) {
                    // S5 night vision is a full-page appearance: the countdown,
                    // controls, sky and escape dialog all read the dark-red
                    // palette while the session is active. Ending the session
                    // drops this wrapper and restores the stored appearance.
                    StardustTheme(nightVision = active.nightVision) {
                        Box(modifier = Modifier.fillMaxSize()) {
                            FocusActiveScreen(
                                active = active,
                                snapshot = snapshot,
                                categories = categories,
                                systemMode = systemMode,
                                dimmed = dimmed,
                                nowElapsedMillis = nowElapsed,
                                onToggleNightVision = controller::toggleNightVision,
                                onRequestEscape = controller::requestEscapeConfirm,
                                shift = motionShift,
                            )
                            if (phase == FocusPhase.ESCAPE_CONFIRM) {
                                FocusEscapeConfirmOverlay(
                                    elapsedMillis = active.elapsedMillis(nowElapsed),
                                    onCancel = {
                                        lastInteractionElapsed = controller.nowElapsedMillis()
                                        controller.cancelEscapeConfirm()
                                    },
                                    onConfirm = { controller.confirmEndEarly() },
                                    confirming = false,
                                )
                            }
                        }
                    }
                }
            }
            FocusPhase.METEOR -> {
                if (active != null) {
                    FocusMeteorScreen(
                        active = active,
                        motionEnabled = motionEnabled,
                        onFinished = {
                            scope.launch { controller.finishAfterMeteor() }
                        },
                    )
                }
            }
            FocusPhase.ENDING -> FocusEndingScreen()
            FocusPhase.SUMMARY -> {
                val summary = state.summary
                if (summary != null) {
                    FocusSummaryScreen(
                        summary = summary,
                        onDismiss = controller::dismissSummary,
                        onOpenDndSettings = {
                            context.launchFocusSettings(
                                Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS,
                            )
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun FocusEscapeConfirmOverlay(
    elapsedMillis: Long,
    onCancel: () -> Unit,
    onConfirm: suspend () -> Unit,
    confirming: Boolean,
) {
    val colors = StardustTheme.colors
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(confirming) }
    val scrimInteraction = remember { MutableInteractionSource() }
    val cardInteraction = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(12.dp)
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.scrim)
            .clickable(
                interactionSource = scrimInteraction,
                indication = null,
                enabled = !busy,
                onClick = onCancel,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .clip(shape)
                .background(colors.surfaceSheet)
                .border(stardustHairline(), colors.hairlineStrong, shape)
                .clickable(
                    interactionSource = cardInteraction,
                    indication = null,
                    onClick = {},
                )
                .padding(18.dp),
        ) {
            Text(
                text = "提前结束专注？",
                style = StardustType.pageTitle,
                color = colors.textPrimary,
            )
            Text(
                text = "已沉浸 ${FocusClockFormat.format(elapsedMillis, showSeconds = true)}",
                style = StardustType.numericMeta,
                color = colors.textSecondary,
                modifier = Modifier.padding(top = 8.dp),
            )
            Text(
                text = "结束后会恢复由星记接管的勿扰状态，并停止本次锁机专注。飞行模式需要你手动关闭。",
                style = StardustType.bodyCompact,
                color = colors.textSecondary,
                modifier = Modifier.padding(top = 8.dp, bottom = 18.dp),
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                ActionButton(
                    text = "继续专注",
                    enabled = !busy,
                    modifier = Modifier.weight(1f),
                    onClick = {
                        // Backing out of the abort keeps focusing: tactile reject.
                        haptic.performHapticFeedback(StardustHaptics.reject())
                        onCancel()
                    },
                )
                ActionButton(
                    text = if (busy) "正在收束…" else "确认结束",
                    enabled = !busy,
                    danger = true,
                    modifier = Modifier.weight(1f),
                    onClick = {
                        if (!busy) {
                            haptic.performHapticFeedback(StardustHaptics.confirm())
                            busy = true
                            scope.launch {
                                onConfirm()
                                busy = false
                            }
                        }
                    },
                )
            }
            Spacer(modifier = Modifier.height(2.dp))
        }
    }
}

/**
 * Keeps system bars synchronized with the active palette. The palette is read
 * from [LocalStardustPalette] (ThemeSpec-derived) by default, so themed
 * presets and the full-page night-vision stage drive the bars too. Entering
 * night vision tints over [StardustMotionSpec.NightVision]; leaving it (or any
 * other palette change) uses [StardustMotionSpec.NightVisionOut]. Both ease
 * with the monotonic [StardustMotionSpec.NightFade], never a spring.
 * API 35+ ignores explicit bar colours under edge-to-edge, where transparent
 * bars already reveal the themed background.
 */
@Composable
internal fun StardustSystemBars(palette: StardustPalette = LocalStardustPalette.current) {
    val barsMotion = if (palette.isNightVision) {
        tween<Color>(
            durationMillis = StardustMotionSpec.NightVision,
            easing = StardustMotionSpec.NightFade,
        )
    } else {
        tween<Color>(
            durationMillis = StardustMotionSpec.NightVisionOut,
            easing = StardustMotionSpec.NightFade,
        )
    }
    val top by animateColorAsState(
        targetValue = palette.backgroundTop,
        animationSpec = barsMotion,
        label = "statusBarTop",
    )
    val bottom by animateColorAsState(
        targetValue = palette.backgroundBottom,
        animationSpec = barsMotion,
        label = "navigationBarBottom",
    )
    val view = LocalView.current
    val activity = remember(view) { view.context.findActivity() }
    SideEffect {
        val window = activity?.window ?: return@SideEffect
        @Suppress("DEPRECATION")
        window.statusBarColor = top.toArgb()
        @Suppress("DEPRECATION")
        window.navigationBarColor = bottom.toArgb()
        WindowCompat.getInsetsController(window, view).apply {
            isAppearanceLightStatusBars = false
            isAppearanceLightNavigationBars = false
        }
    }
}

private fun Context.launchFocusSettings(action: String) {
    try {
        startActivity(settingsIntent(action))
    } catch (_: ActivityNotFoundException) {
        startActivity(settingsIntent(Settings.ACTION_SETTINGS))
    }
}

private fun Context.settingsIntent(action: String): Intent =
    Intent(action).also { intent ->
        if (this !is Activity) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

internal fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
