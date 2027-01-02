package com.stardust.app.ui.focus

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.snap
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
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.stardust.app.StardustApp
import com.stardust.app.core.capture.QuickCaptureDraftStore
import com.stardust.app.core.roles.StarRolePreferences
import com.stardust.app.core.settings.AirplanePolicy
import com.stardust.app.core.settings.StardustSettings
import com.stardust.app.core.status.StarStatusConfig
import com.stardust.app.core.time.AppClock
import com.stardust.app.data.local.entity.CategoryEntity
import com.stardust.app.data.local.entity.StarEntity
import com.stardust.app.data.repository.CategoryRepository
import com.stardust.app.data.repository.StarRepository
import com.stardust.app.focus.FocusAntiBurnIn
import com.stardust.app.focus.FocusClockFormat
import com.stardust.app.focus.FocusLockEcho
import com.stardust.app.focus.FocusPhase
import com.stardust.app.focus.FocusSessionController
import com.stardust.app.focus.FocusShift
import com.stardust.app.focus.FocusStatusIndicator
import com.stardust.app.focus.FocusUiState
import com.stardust.app.focus.isInLockTaskMode
import com.stardust.app.focus.setFocusKeepScreenOn
import com.stardust.app.focus.setFocusScreenDimmed
import com.stardust.app.focus.startFocusLockTaskIfNeeded
import com.stardust.app.focus.stopFocusLockTaskIfNeeded
import com.stardust.app.ui.starmap.ActionButton
import com.stardust.app.ui.starmap.QuickCaptureSheet
import com.stardust.app.ui.starmap.StarRenderSnapshot
import com.stardust.app.ui.starmap.StarfieldSystemMode
import com.stardust.app.ui.settings.rememberStardustHapticFeedback
import com.stardust.app.ui.theme.LocalStardustPalette
import com.stardust.app.ui.theme.StardustPalette
import com.stardust.app.ui.theme.StardustTheme
import com.stardust.app.ui.theme.StardustType
import com.stardust.app.ui.theme.motion.StardustHaptics
import com.stardust.app.ui.theme.motion.StardustMotionSpec
import com.stardust.app.ui.theme.stardustHairline
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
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
    stars: List<StarEntity> = emptyList(),
    starRepository: StarRepository? = null,
    clock: AppClock? = null,
    categoryRepository: CategoryRepository? = null,
    statusConfig: StarStatusConfig = StarStatusConfig.DEFAULT,
    motifIds: Set<String> = emptySet(),
    rolePreferences: StarRolePreferences? = null,
    motherIds: Set<String> = emptySet(),
    whisperIds: Set<String> = emptySet(),
    onToggleMotif: ((String) -> Boolean)? = null,
) {
    val phase = state.phase
    val active = state.active
    if (phase == FocusPhase.IDLE) return
    val motionEnabled = systemMode.motionEnabled

    val context = LocalContext.current
    val settingsPreferences = remember(context) {
        (context.applicationContext as? StardustApp)?.container?.settingsPreferences
    }
    val fallbackSettings = remember { MutableStateFlow(StardustSettings()) }
    val settings by (settingsPreferences?.settings ?: fallbackSettings).collectAsStateWithLifecycle()
    val airplanePolicy = settings.airplanePolicy
    val activity = remember(context) { context.findActivity() }
    val scope = rememberCoroutineScope()
    var nowElapsed by remember { mutableLongStateOf(controller.nowElapsedMillis()) }
    var lastInteractionElapsed by remember(active?.sessionId) {
        mutableLongStateOf(controller.nowElapsedMillis())
    }
    var dimmed by remember(active?.sessionId) { mutableStateOf(false) }
    var lockTaskActive by remember(active?.sessionId) { mutableStateOf(false) }
    var inspectedStarId by remember(active?.sessionId, phase) { mutableStateOf<String?>(null) }
    // 秒记 uses its own draft store per focus session, so the main map sheet
    // and the QuickCaptureActivity global draft are never touched.
    val quickCaptureDraftStore = remember(active?.sessionId) { QuickCaptureDraftStore() }
    var quickCaptureOpen by remember(active?.sessionId) { mutableStateOf(false) }
    var inspirationDrawerOpen by remember(active?.sessionId) { mutableStateOf(false) }
    val canQuickCapture = starRepository != null && categoryRepository != null && clock != null
    // Drop inspection if the star disappears while a snapshot refreshes.
    LaunchedEffect(snapshot, inspectedStarId) {
        if (inspectedStarId != null && snapshot.byId[inspectedStarId] == null) {
            inspectedStarId = null
        }
    }
    // Night-vision colour transitions freeze the OLED pixel shift for their
    // 320ms (enter) / 240ms (leave) window, including any 45s tick inside it.
    val shiftTransition = remember(active?.sessionId) { NightVisionShiftTransition() }

    // Re-check airplane / DND access after returning from system settings, and
    // reconcile any residual DND snapshot when the activity resumes.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        controller.onAppForegrounded()
        controller.refreshPreflight()
        lockTaskActive = FocusLockEcho.echo(
            controller.state.value.phase,
            activity?.isInLockTaskMode() == true,
        )
    }

    BackHandler(enabled = phase != FocusPhase.IDLE) {
        when {
            inspirationDrawerOpen -> inspirationDrawerOpen = false
            quickCaptureOpen -> quickCaptureOpen = false
            inspectedStarId != null -> inspectedStarId = null
            phase == FocusPhase.SETUP -> controller.dismissSetup()
            phase == FocusPhase.PREFLIGHT -> controller.backToSetup()
            phase == FocusPhase.ACTIVE -> controller.requestEscapeConfirm()
            phase == FocusPhase.ESCAPE_CONFIRM -> controller.cancelEscapeConfirm()
            phase == FocusPhase.SUMMARY -> controller.dismissSummary()
            else -> Unit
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
            FocusPhase.ACTIVE -> {
                activity?.startFocusLockTaskIfNeeded()
                lockTaskActive = FocusLockEcho.echo(
                    FocusPhase.ACTIVE,
                    activity?.isInLockTaskMode() == true,
                )
            }
            FocusPhase.ESCAPE_CONFIRM -> {
                lockTaskActive = FocusLockEcho.echo(
                    phase,
                    activity?.isInLockTaskMode() == true,
                )
            }
            FocusPhase.METEOR, FocusPhase.ENDING, FocusPhase.SUMMARY -> {
                // The session is over from METEOR on; release the pin right
                // away so the system lock-task state never outlives the timer.
                activity?.setFocusScreenDimmed(false)
                activity?.setFocusKeepScreenOn(false)
                activity?.stopFocusLockTaskIfNeeded()
                lockTaskActive = false
            }
            else -> {
                lockTaskActive = false
            }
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
            lockTaskActive = FocusLockEcho.echo(
                current.phase,
                activity?.isInLockTaskMode() == true,
            )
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

    val transitionStart = shiftTransition.startElapsedMillis
    val transitionDuration = shiftTransition.durationMillis
    val motionShift = remember(
        phase,
        active?.sessionId,
        active?.nightVision,
        motionEnabled,
        nowElapsed,
        transitionStart,
        transitionDuration,
    ) {
        if (
            (phase == FocusPhase.ACTIVE || phase == FocusPhase.ESCAPE_CONFIRM) &&
            active != null
        ) {
            val elapsed = active.elapsedMillis(nowElapsed).coerceAtLeast(0L)
            FocusAntiBurnIn.shiftForElapsed(
                elapsedMillis = elapsed,
                motionEnabled = motionEnabled,
                transitionStartMillis = transitionStart,
                transitionDurationMillis = transitionDuration,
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
                    airplanePolicy = airplanePolicy,
                    onStart = {
                        scope.launch {
                            controller.refreshPreflight()
                            val airplaneOn =
                                controller.state.value.preflight?.airplaneModeOn == true
                            if (airplaneOn || airplanePolicy != AirplanePolicy.REQUIRED) {
                                controller.beginFocus()
                                nowElapsed = controller.nowElapsedMillis()
                                lastInteractionElapsed = nowElapsed
                                dimmed = false
                            }
                        }
                    },
                    snapshot = snapshot,
                    categories = categories,
                    stars = stars,
                    systemMode = systemMode,
                    statusConfig = statusConfig,
                    motifIds = motifIds,
                    motherIds = motherIds,
                    whisperIds = whisperIds,
                    inspectedStarId = inspectedStarId,
                    onInspectStar = { inspectedStarId = it },
                )
            }
            FocusPhase.ACTIVE, FocusPhase.ESCAPE_CONFIRM -> {
                if (active != null) {
                    // Focus night vision only retunes the star-map spectrum.
                    // Page chrome stays on the app's obsidian palette; no
                    // full-page StardustTheme wrapper is mounted here.
                    Box(modifier = Modifier.fillMaxSize()) {
                        FocusActiveScreen(
                            active = active,
                            snapshot = snapshot,
                            categories = categories,
                            systemMode = systemMode,
                            dimmed = dimmed,
                            nowElapsedMillis = nowElapsed,
                            onToggleNightVision = {
                                val elapsedNow = active.elapsedMillis(
                                    controller.nowElapsedMillis(),
                                ).coerceAtLeast(0L)
                                val transitionMillis = (if (active.nightVision) {
                                    StardustMotionSpec.NightVisionOut
                                } else {
                                    StardustMotionSpec.NightVision
                                }).toLong()
                                shiftTransition.start(elapsedNow, transitionMillis)
                                controller.toggleNightVision()
                            },
                            onRequestEscape = controller::requestEscapeConfirm,
                            shift = motionShift,
                            lockTaskActive = lockTaskActive,
                            stars = stars,
                            statusConfig = statusConfig,
                            motifIds = motifIds,
                            motherIds = motherIds,
                            whisperIds = whisperIds,
                            inspectedStarId = inspectedStarId,
                            onInspectStar = { nextId ->
                                lastInteractionElapsed = controller.nowElapsedMillis()
                                dimmed = false
                                inspectedStarId = nextId
                            },
                            onBlankTap = if (canQuickCapture) {
                                {
                                    lastInteractionElapsed = controller.nowElapsedMillis()
                                    dimmed = false
                                    inspirationDrawerOpen = false
                                    quickCaptureOpen = true
                                }
                            } else {
                                null
                            },
                            onOpenInspiration = {
                                lastInteractionElapsed = controller.nowElapsedMillis()
                                dimmed = false
                                quickCaptureOpen = false
                                inspirationDrawerOpen = true
                            },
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
                        if (phase == FocusPhase.ACTIVE && inspirationDrawerOpen) {
                            FocusInspirationDrawer(
                                stars = stars,
                                categories = categories,
                                statusConfig = statusConfig,
                                onDismiss = {
                                    inspirationDrawerOpen = false
                                    lastInteractionElapsed = controller.nowElapsedMillis()
                                    dimmed = false
                                },
                            )
                        }
                        if (
                            phase == FocusPhase.ACTIVE &&
                            quickCaptureOpen &&
                            !inspirationDrawerOpen &&
                            starRepository != null &&
                            categoryRepository != null &&
                            clock != null
                        ) {
                            QuickCaptureSheet(
                                categories = categories,
                                snapshot = snapshot,
                                draftStore = quickCaptureDraftStore,
                                starRepository = starRepository,
                                categoryRepository = categoryRepository,
                                clock = clock,
                                onDismiss = { quickCaptureOpen = false },
                                onSaved = {
                                    quickCaptureOpen = false
                                    inspectedStarId = null
                                    controller.registerStarCreated()
                                    lastInteractionElapsed = controller.nowElapsedMillis()
                                    dimmed = false
                                },
                                statusConfig = statusConfig,
                                compact = true,
                                rolePreferences = rolePreferences,
                                defaultCategoryId = settings.quickCaptureDefaultCategoryId,
                                motionEnabled = systemMode.motionEnabled,
                            )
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
    val haptic = rememberStardustHapticFeedback()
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
 * presets drive the bars. Focus night vision never drives the system bars or
 * the page palette — it only retunes star points and constellation links in
 * [com.stardust.app.ui.starmap.StarMapCanvas]. Palette changes that do reach
 * these bars use [StardustMotionSpec.NightVision] /
 * [StardustMotionSpec.NightVisionOut], eased with the monotonic
 * [StardustMotionSpec.NightFade], never a spring.
 * API 35+ ignores explicit bar colours under edge-to-edge, where transparent
 * bars already reveal the themed background.
 */
@Composable
internal fun StardustSystemBars(
    palette: StardustPalette = LocalStardustPalette.current,
    motionEnabled: Boolean = true,
) {
    val barsMotion = if (!motionEnabled) {
        snap<Color>()
    } else if (palette.isNightVision) {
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

/**
 * Per-session record of the night-vision colour transition. Kept outside
 * Compose state so the once-per-second focus clock remains the only tick that
 * advances the burn-in offset.
 */
private class NightVisionShiftTransition {
    var startElapsedMillis: Long? = null
        private set
    var durationMillis: Long = 0L
        private set

    fun start(elapsedMillis: Long, durationMillis: Long) {
        startElapsedMillis = elapsedMillis.coerceAtLeast(0L)
        this.durationMillis = durationMillis.coerceAtLeast(0L)
    }
}
