package com.stardust.app.ui.focus

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.stardust.app.core.status.StarStatusConfig
import com.stardust.app.core.settings.AirplanePolicy
import com.stardust.app.data.local.entity.CategoryEntity
import com.stardust.app.data.local.entity.StarEntity
import com.stardust.app.focus.ActiveFocus
import com.stardust.app.focus.FocusAntiBurnIn
import com.stardust.app.focus.FocusClockFormat
import com.stardust.app.focus.FocusDraft
import com.stardust.app.focus.FocusDurations
import com.stardust.app.focus.FocusExitGesture
import com.stardust.app.focus.FocusExitGestureTracker
import com.stardust.app.focus.FocusShift
import com.stardust.app.focus.FocusStatusIndicator
import com.stardust.app.focus.FocusSummary
import com.stardust.app.focus.FocusWallClockFormat
import com.stardust.app.ui.components.stardustSkyBackground
import com.stardust.app.ui.starmap.ActionButton
import com.stardust.app.ui.starmap.ChoiceChip
import com.stardust.app.ui.starmap.InlineNote
import com.stardust.app.ui.starmap.SectionLabel
import com.stardust.app.ui.starmap.StarMapCanvas
import com.stardust.app.ui.starmap.StarMapViewportPolicy
import com.stardust.app.ui.starmap.StarPreviewCard
import com.stardust.app.ui.starmap.StarRenderSnapshot
import com.stardust.app.ui.starmap.StarfieldSystemMode
import com.stardust.app.ui.starmap.divergenceIdsFor
import com.stardust.app.ui.starmap.hitTestStar
import com.stardust.app.ui.starmap.parseCategoryColorHex
import com.stardust.app.ui.starmap.starStatusLabel
import com.stardust.app.ui.theme.NightVisionPalette
import com.stardust.app.ui.theme.StardustTheme
import com.stardust.app.ui.theme.StardustType
import com.stardust.app.ui.theme.StardustPrimaryCSpec
import com.stardust.app.ui.theme.blendSrgb
import com.stardust.app.ui.theme.controlDisabledInk
import com.stardust.app.ui.theme.controlOutline
import com.stardust.app.ui.theme.formCPressAnimationSpec
import com.stardust.app.ui.theme.pressFill
import com.stardust.app.ui.theme.pressOutline
import com.stardust.app.ui.theme.primaryCDisabledBorder
import com.stardust.app.ui.theme.primaryCDisabledFill
import com.stardust.app.ui.theme.primaryCDisabledInk
import com.stardust.app.ui.theme.primaryCEnabledBorder
import com.stardust.app.ui.theme.primaryCEnabledFill
import com.stardust.app.ui.theme.primaryCEnabledInk
import com.stardust.app.ui.theme.primaryCPressedBorder
import com.stardust.app.ui.theme.primaryCPressedFill
import com.stardust.app.ui.theme.primaryCPressedInk
import com.stardust.app.ui.theme.selectionFill
import com.stardust.app.ui.theme.selectionOutline
import com.stardust.app.ui.theme.stardustHairline
import com.stardust.app.ui.theme.motion.StardustMotionSpec
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Minimal focus setup sheet: duration chips and primary launch only.
 * Zero blur, zero glow, high-contrast press inversion.
 */
@Composable
internal fun FocusSetupSheet(
    draft: FocusDraft,
    categories: List<CategoryEntity>,
    onMinutesChanged: (Int) -> Unit,
    onCategoryChanged: (String?) -> Unit,
    onNightVisionToggled: () -> Unit,
    onDismiss: () -> Unit,
    onNext: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = StardustTheme.colors
    val scrimInteraction = remember { MutableInteractionSource() }
    val sheetInteraction = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.scrim)
            .clickable(interactionSource = scrimInteraction, indication = null, onClick = onDismiss),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp))
                .background(colors.surfaceSheet)
                .border(
                    width = stardustHairline(),
                    color = colors.hairlineStrong,
                    shape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp),
                )
                .clickable(
                    interactionSource = sheetInteraction,
                    indication = null,
                    onClick = {},
                )
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 16.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "专注时长",
                    style = StardustType.pageTitle,
                    color = colors.textPrimary,
                    modifier = Modifier.weight(1f),
                )
                ActionButton(text = "关闭", onClick = onDismiss)
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(top = 12.dp, bottom = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val durationOptions = FocusDurations.presets + FocusDurations.UNLIMITED_MINUTES
                durationOptions.forEach { minutes ->
                    ChoiceChip(
                        label = if (FocusDurations.isUnlimited(minutes)) {
                            "无限制"
                        } else {
                            "${minutes}m"
                        },
                        selected = draft.plannedMinutes == minutes,
                        onClick = { onMinutesChanged(minutes) },
                    )
                }
            }
            FocusPrimaryButton(
                text = "启动专注",
                modifier = Modifier.fillMaxWidth(),
                onClick = onNext,
            )
        }
    }
}

@Composable
internal fun FocusPreflightScreen(
    plannedMinutes: Int,
    categoryName: String?,
    airplaneModeOn: Boolean,
    dndAccessGranted: Boolean,
    nightVision: Boolean,
    onBack: () -> Unit,
    onOpenAirplaneSettings: () -> Unit,
    onOpenDndSettings: () -> Unit,
    onStart: () -> Unit,
    modifier: Modifier = Modifier,
    airplanePolicy: AirplanePolicy = AirplanePolicy.REQUIRED,
    shift: FocusShift = FocusShift(0f, 0f),
    snapshot: StarRenderSnapshot? = null,
    categories: List<CategoryEntity> = emptyList(),
    stars: List<StarEntity> = emptyList(),
    systemMode: StarfieldSystemMode = StarfieldSystemMode(animatorEnabled = true, powerSaveMode = false),
    statusConfig: StarStatusConfig = StarStatusConfig.DEFAULT,
    motifIds: Set<String> = emptySet(),
    motherIds: Set<String> = emptySet(),
    whisperIds: Set<String> = emptySet(),
    inspectedStarId: String? = null,
    onInspectStar: (String?) -> Unit = {},
    onToggleMotif: ((String) -> Boolean)? = null,
    onOpenStarDetail: ((String) -> Unit)? = null,
) {
    val colors = StardustTheme.colors
    val densityPx = LocalDensity.current.density
    var preflightSize by remember { mutableStateOf(IntSize.Zero) }
    val preflightRect = remember(preflightSize, densityPx) {
        Rect(
            left = 48f * densityPx,
            top = 112f * densityPx,
            right = (preflightSize.width - 48f * densityPx).coerceAtLeast(120f * densityPx),
            bottom = (preflightSize.height - 140f * densityPx).coerceAtLeast(220f * densityPx),
        )
    }
    val preflightViewport = remember(snapshot, preflightRect, densityPx) {
        snapshot?.let {
            val bounds = StarMapViewportPolicy.contentBounds(it.nodes, densityPx)
            StarMapViewportPolicy.defaultViewport(bounds, preflightRect)
        }
    }
    val divergence = remember(snapshot, inspectedStarId, motifIds) {
        snapshot?.divergenceIdsFor(inspectedStarId, motifIds)
    }
    val currentSnapshot by rememberUpdatedState(snapshot)
    val currentViewport by rememberUpdatedState(preflightViewport)
    val currentInspected by rememberUpdatedState(inspectedStarId)
    val currentOnInspect by rememberUpdatedState(onInspectStar)
    val inspectedNode = remember(snapshot, inspectedStarId) {
        inspectedStarId?.let { snapshot?.byId?.get(it) }
    }
    val inspectedStar = remember(stars, inspectedStarId) {
        inspectedStarId?.let { id -> stars.firstOrNull { it.id == id } }
    }
    Box(
        modifier = modifier
            .fillMaxSize()
            .onSizeChanged { preflightSize = it }
            .stardustSkyBackground(colors)
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val downPos = down.position
                    var moved = false
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (FocusExitGesture.longPressCancelledByDrift(
                                change.position.x - downPos.x,
                                change.position.y - downPos.y,
                                densityPx,
                            )
                        ) {
                            moved = true
                        }
                        if (!change.pressed) {
                            if (!moved && !change.isConsumed) {
                                val snap = currentSnapshot
                                val vp = currentViewport
                                val hitId = if (snap != null && vp != null) {
                                    snap.hitTestStar(downPos, vp, densityPx)
                                } else {
                                    null
                                }
                                if (hitId != null) {
                                    currentOnInspect(if (hitId == currentInspected) null else hitId)
                                } else if (currentInspected != null) {
                                    currentOnInspect(null)
                                }
                            }
                            break
                        }
                    }
                }
            },
    ) {
        if (snapshot != null && preflightViewport != null) {
            StarMapCanvas(
                snapshot = snapshot,
                categories = categories,
                viewport = preflightViewport,
                canvasSize = preflightSize,
                systemMode = systemMode,
                nightVisionStars = nightVision,
                selectedBranchIds = divergence?.branchIds.orEmpty(),
                selectedStarId = inspectedStarId,
                motifIds = motifIds,
                peerMotifIds = divergence?.peerMotifIds.orEmpty(),
                whisperIds = whisperIds,
                motherIds = motherIds,
                idleStarAlpha = FOCUS_PREFLIGHT_IDLE_ALPHA,
                idleEdgeAlpha = FOCUS_PREFLIGHT_IDLE_ALPHA,
                unselectedStarAlpha = FOCUS_UNSELECTED_STAR_ALPHA,
                unselectedEdgeAlpha = FOCUS_UNSELECTED_EDGE_ALPHA,
                peerMotifAlpha = FOCUS_PEER_MOTIF_ALPHA,
                statusIcons = statusConfig.icons,
                statusIconOverrides = statusConfig.starIconOverrides(),
                showStatusArcs = true,
                modifier = Modifier.fillMaxSize(),
            )
        }
        // 零模糊遮罩：大幅压暗下层星点与 -18° … -90° 刻度，夜视沿用暗红 canvasTop。
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(colors.backgroundTop.copy(alpha = FOCUS_PREFLIGHT_SCRIM_ALPHA)),
        )
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .graphicsLayer {
                    translationX = shift.xDp * density
                    translationY = shift.yDp * density
                }
                .padding(horizontal = 20.dp, vertical = 16.dp),
        ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ActionButton(text = "返回", onClick = onBack)
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 14.dp),
            ) {
                Text(
                    text = "专注准备",
                    style = StardustType.pageTitle,
                    color = colors.textPrimary,
                )
                Text(
                    text = "${FocusDurations.label(plannedMinutes)} · ${categoryName ?: "未分类"}",
                    style = StardustType.numericMeta,
                    color = colors.textSecondary,
                    modifier = Modifier.padding(top = 3.dp),
                )
            }
        }
        Spacer(modifier = Modifier.height(22.dp))
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
        ) {
            PreflightSection(
                title = "飞行模式",
                status = when (airplanePolicy) {
                    AirplanePolicy.REQUIRED -> if (airplaneModeOn) "已开启" else "未开启"
                    AirplanePolicy.REMIND -> if (airplaneModeOn) "已开启" else "未开启 · 仅提醒"
                    AirplanePolicy.IGNORE -> "不检查"
                },
                statusDanger = airplanePolicy != AirplanePolicy.IGNORE && !airplaneModeOn,
                description = if (airplanePolicy == AirplanePolicy.REMIND && !airplaneModeOn) {
                    "未开启飞行模式也可以开始，但通知与网络可能打断专注。"
                } else {
                    null
                },
                actionLabel = if (airplaneModeOn) "管理飞行模式" else "前往开启",
                onAction = onOpenAirplaneSettings,
            )
            PreflightSection(
                title = "勿扰访问权限",
                status = if (dndAccessGranted) "已授权" else "未授权",
                statusDanger = !dndAccessGranted,
                description = null,
                actionLabel = if (dndAccessGranted) "管理勿扰权限" else "去授权",
                onAction = onOpenDndSettings,
            )
        }
        FocusPrimaryButton(
            text = "开始专注",
            enabled = airplaneModeOn || airplanePolicy != AirplanePolicy.REQUIRED,
            isTerminalPrimary = true,
            motionEnabled = systemMode.motionEnabled,
            modifier = Modifier.fillMaxWidth(),
            onClick = onStart,
        )
        }
        if (inspectedNode != null) {
            StarPreviewCard(
                node = inspectedNode,
                content = inspectedStar?.content,
                statusConfig = statusConfig,
                isMotif = inspectedNode.id in motifIds,
                isMother = inspectedNode.id in motherIds,
                onDismiss = { onInspectStar(null) },
                readOnlyHint = "只读预览",
                motionEnabled = systemMode.motionEnabled,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 16.dp)
                    .padding(bottom = 64.dp),
            )
        }
    }
}

@Composable
private fun PreflightSection(
    title: String,
    status: String,
    statusDanger: Boolean,
    description: String?,
    actionLabel: String,
    onAction: () -> Unit,
) {
    val colors = StardustTheme.colors
    val shape = RoundedCornerShape(8.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 10.dp)
            .clip(shape)
            .background(colors.surfaceSheet)
            .border(stardustHairline(), colors.hairlineStrong, shape)
            .padding(14.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(bottom = if (description.isNullOrBlank()) 10.dp else 0.dp),
        ) {
            Text(
                text = title,
                style = StardustType.bodyCompact,
                color = colors.textPrimary,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = status,
                style = StardustType.numericMeta,
                color = if (statusDanger) colors.dangerText else colors.textSecondary,
            )
        }
        if (!description.isNullOrBlank()) {
            Text(
                text = description,
                style = StardustType.bodyCompact,
                color = colors.textSecondary,
                modifier = Modifier.padding(top = 6.dp, bottom = 10.dp),
            )
        }
        FocusSecondaryAction(text = actionLabel, onClick = onAction)
    }
}

/** 次级操作：按压只抬到中性按压底（不再反色到 accent.primary），48dp 最小热区。 */
@Composable
private fun FocusSecondaryAction(
    text: String,
    onClick: () -> Unit,
) {
    val colors = StardustTheme.colors
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val shape = RoundedCornerShape(8.dp)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(shape)
            .background(if (pressed) colors.pressFill else colors.surfaceElevated, shape)
            .border(
                width = stardustHairline(),
                color = if (pressed) colors.pressOutline else colors.controlOutline,
                shape = shape,
            )
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            )
            .padding(horizontal = 12.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = StardustType.bodyCompact,
            color = colors.textPrimary,
        )
    }
}

@Composable
internal fun FocusActiveScreen(
    active: ActiveFocus,
    snapshot: StarRenderSnapshot,
    categories: List<CategoryEntity>,
    systemMode: StarfieldSystemMode,
    dimmed: Boolean,
    nowElapsedMillis: Long,
    onToggleNightVision: () -> Unit,
    onRequestEscape: () -> Unit,
    modifier: Modifier = Modifier,
    shift: FocusShift = FocusShift(0f, 0f),
    lockTaskActive: Boolean = false,
    stars: List<StarEntity> = emptyList(),
    statusConfig: StarStatusConfig = StarStatusConfig.DEFAULT,
    motifIds: Set<String> = emptySet(),
    motherIds: Set<String> = emptySet(),
    whisperIds: Set<String> = emptySet(),
    inspectedStarId: String? = null,
    onInspectStar: (String?) -> Unit = {},
    onBlankTap: (() -> Unit)? = null,
    onOpenInspiration: (() -> Unit)? = null,
    onToggleMotif: ((String) -> Boolean)? = null,
    onOpenStarDetail: ((String) -> Unit)? = null,
) {
    val colors = StardustTheme.colors
    val density = LocalDensity.current
    val timerText = remember(active.sessionId, active.isUnlimited, nowElapsedMillis) {
        FocusClockFormat.timerText(active, nowElapsedMillis)
    }
    // Re-sampled on every 1 Hz FocusHost tick so the hero time stays current.
    val wallNowMillis = remember(nowElapsedMillis) { System.currentTimeMillis() }
    val wallTime = remember(wallNowMillis) { FocusWallClockFormat.time(wallNowMillis) }
    val wallDate = remember(wallNowMillis) { FocusWallClockFormat.date(wallNowMillis) }
    val modeTag = remember(active.sessionId, active.isUnlimited, active.plannedMinutes) {
        FocusWallClockFormat.modeTag(active)
    }
    var activeSize by remember { mutableStateOf(IntSize.Zero) }
    val densityPx = density.density
    val nightVisionLabel = if (active.nightVision) "关闭夜视" else "开启夜视"
    val nightVisionButtonInteraction = remember(active.sessionId) { MutableInteractionSource() }
    // 0.62 resting → 0.90 after the 340ms silent + 500ms sweep; drift or a
    // short tap settles it back over 80ms. Read only inside graphicsLayer so
    // the sweep redraws the hint without recomposing the focus screen.
    val hintAlpha = remember(active.sessionId) { Animatable(FocusExitGesture.LONG_PRESS_HINT_REST) }
    var hintPeak by remember(active.sessionId) { mutableStateOf(false) }
    val currentMotionEnabled by rememberUpdatedState(systemMode.motionEnabled)
    LaunchedEffect(systemMode.motionEnabled, active.sessionId) {
        if (!systemMode.motionEnabled) {
            // Motion turned off mid-sweep/settle: jump to the terminal alpha
            // for the current hold state instead of leaving a partial value.
            hintAlpha.snapTo(
                if (hintPeak) {
                    FocusExitGesture.LONG_PRESS_HINT_PEAK
                } else {
                    FocusExitGesture.LONG_PRESS_HINT_REST
                },
            )
        }
    }
    val activeRect = remember(activeSize, densityPx) {
        Rect(
            left = 56f * densityPx,
            top = 132f * densityPx,
            right = (activeSize.width - 56f * densityPx).coerceAtLeast(120f * densityPx),
            bottom = (activeSize.height - 166f * densityPx).coerceAtLeast(240f * densityPx),
        )
    }
    val activeViewport = remember(snapshot, activeRect, densityPx) {
        val bounds = StarMapViewportPolicy.contentBounds(snapshot.nodes, densityPx)
        StarMapViewportPolicy.defaultViewport(bounds, activeRect)
    }
    val divergence = remember(snapshot, inspectedStarId, motifIds) {
        snapshot.divergenceIdsFor(inspectedStarId, motifIds)
    }
    val inspectedNode = remember(snapshot, inspectedStarId) {
        inspectedStarId?.let { snapshot.byId[it] }
    }
    val inspectedStar = remember(stars, inspectedStarId) {
        inspectedStarId?.let { id -> stars.firstOrNull { it.id == id } }
    }
    val currentSnapshot by rememberUpdatedState(snapshot)
    val currentViewport by rememberUpdatedState(activeViewport)
    val currentShift by rememberUpdatedState(shift)
    val currentSize by rememberUpdatedState(activeSize)
    val currentInspected by rememberUpdatedState(inspectedStarId)
    val currentOnInspect by rememberUpdatedState(onInspectStar)
    val currentOnBlankTap by rememberUpdatedState(onBlankTap)
    Box(
        modifier = modifier
            .fillMaxSize()
            .onSizeChanged { activeSize = it }
            .stardustSkyBackground(colors)
            .pointerInput(active.sessionId) {
                val densityPx = density.density
                // Exit gesture: hold still for 900ms (340ms silent + 500ms
                // hint sweep + 60ms lock) or a clearly vertical swipe up
                // (96dp+). Short taps inspect background stars without
                // leaving focus; drifting beyond 12dp cancels the hold.
                coroutineScope {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val downPosition = down.position
                        val tracker = FocusExitGestureTracker()
                        var released = false
                        var shortTapCandidate = true
                        var releaseConsumed = false
                        val holdHint = launch {
                            delay(FocusExitGesture.LONG_PRESS_SILENT_MS)
                            hintPeak = true
                            if (currentMotionEnabled) {
                                hintAlpha.animateTo(
                                    targetValue = FocusExitGesture.LONG_PRESS_HINT_PEAK,
                                    animationSpec = tween(
                                        durationMillis = StardustMotionSpec.DwellSweep,
                                        easing = StardustMotionSpec.Escapement,
                                    ),
                                )
                            } else {
                                hintAlpha.snapTo(FocusExitGesture.LONG_PRESS_HINT_PEAK)
                            }
                        }
                        var hintSettling = false
                        fun settleHint() {
                            if (hintSettling) return
                            hintSettling = true
                            holdHint.cancel()
                            hintPeak = false
                            launch {
                                if (currentMotionEnabled) {
                                    hintAlpha.animateTo(
                                        targetValue = FocusExitGesture.LONG_PRESS_HINT_REST,
                                        animationSpec = tween(
                                            durationMillis = StardustMotionSpec.AbortOut,
                                            easing = StardustMotionSpec.Detent,
                                        ),
                                    )
                                } else {
                                    hintAlpha.snapTo(FocusExitGesture.LONG_PRESS_HINT_REST)
                                }
                            }
                        }
                        // Restricted pointer scope: the long-press timeout must be
                        // observed with withTimeoutOrNull rather than a launched
                        // child coroutine. Drift breaks out of the timed window but
                        // leaves the gesture alive for the swipe-up watch below.
                        val timedOut = withTimeoutOrNull(FocusExitGesture.LONG_PRESS_MS) {
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                val dx = change.position.x - downPosition.x
                                val dy = change.position.y - downPosition.y
                                if (tracker.onPointer(dx, dy, densityPx, change.pressed)) {
                                    released = true
                                    shortTapCandidate = false
                                    onRequestEscape()
                                    break
                                }
                                if (!tracker.longPressActive && change.pressed) {
                                    shortTapCandidate = false
                                }
                                if (!change.pressed) {
                                    released = true
                                    releaseConsumed = change.isConsumed
                                    break
                                }
                                // The pending long press is cancelled by drift; stop
                                // waiting for the timer and keep watching the swipe.
                                if (!tracker.longPressActive) break
                            }
                        }
                        if (timedOut == null && !released && !tracker.triggered) {
                            shortTapCandidate = false
                            if (tracker.onLongPressElapsed()) {
                                onRequestEscape()
                            }
                        }
                        if (!tracker.longPressActive) settleHint()
                        // A short tap inspects the star under the finger (or
                        // dismisses the preview card on empty sky). A tap on
                        // truly empty sky with no preview opens the lightweight
                        // capture entry; long-press and swipe-up exit stay
                        // untouched, and the top/bottom chrome guards still
                        // keep the buttons' hot zones isolated.
                        if (released && shortTapCandidate && !tracker.triggered && !releaseConsumed) {
                            val topGuardPx = 64f * densityPx
                            val bottomGuardPx = currentSize.height - 84f * densityPx
                            if (downPosition.y in topGuardPx..bottomGuardPx) {
                                val adjustedPoint = Offset(
                                    x = downPosition.x - currentShift.xDp * densityPx,
                                    y = downPosition.y - currentShift.yDp * densityPx,
                                )
                                val hitId = currentSnapshot.hitTestStar(
                                    screenPoint = adjustedPoint,
                                    viewport = currentViewport,
                                    densityPx = densityPx,
                                )
                                if (hitId != null) {
                                    currentOnInspect(if (hitId == currentInspected) null else hitId)
                                } else if (currentInspected != null) {
                                    currentOnInspect(null)
                                } else {
                                    currentOnBlankTap?.invoke()
                                }
                            }
                        }
                        // A drifting gesture that never swiped up is harmless; one
                        // that keeps going upward before release still commits.
                        if (!released && !tracker.triggered) {
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                val dx = change.position.x - downPosition.x
                                val dy = change.position.y - downPosition.y
                                if (tracker.onPointer(dx, dy, densityPx, change.pressed)) {
                                    onRequestEscape()
                                }
                                if (!change.pressed) break
                            }
                        }
                    }
                }
            },
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    translationX = shift.xDp * density.density
                    translationY = shift.yDp * density.density
                },
        ) {
            StarMapCanvas(
                snapshot = snapshot,
                categories = categories,
                viewport = activeViewport,
                canvasSize = activeSize,
                systemMode = systemMode,
                nightVisionStars = active.nightVision,
                selectedBranchIds = divergence.branchIds,
                selectedStarId = inspectedStarId,
                motifIds = motifIds,
                peerMotifIds = divergence.peerMotifIds,
                whisperIds = whisperIds,
                motherIds = motherIds,
                idleStarAlpha = FOCUS_ACTIVE_IDLE_ALPHA,
                idleEdgeAlpha = FOCUS_ACTIVE_IDLE_ALPHA,
                unselectedStarAlpha = FOCUS_UNSELECTED_STAR_ALPHA,
                unselectedEdgeAlpha = FOCUS_UNSELECTED_EDGE_ALPHA,
                peerMotifAlpha = FOCUS_PEER_MOTIF_ALPHA,
                statusIcons = statusConfig.icons,
                statusIconOverrides = statusConfig.starIconOverrides(),
                showStatusArcs = true,
                modifier = Modifier.fillMaxSize(),
            )
        }
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .graphicsLayer {
                    translationX = shift.xDp * density.density
                    translationY = shift.yDp * density.density
                }
                .padding(horizontal = 20.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "专注模式",
                    style = StardustType.constellationLabel,
                    color = colors.textSecondary,
                    maxLines = 1,
                    softWrap = false,
                )
                if (dimmed) {
                    Text(
                        text = " · 已调暗",
                        style = StardustType.constellationLabel,
                        color = colors.textSecondary,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
                Spacer(modifier = Modifier.weight(1f))
                // The slot stays composed (alpha 0 when off) so toggling night
                // vision never shifts the mode tag or changes the bar height.
                NightVisionBadge(
                    text = "暗红夜视",
                    visible = active.nightVision,
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = modeTag,
                    style = StardustType.focusModeTag,
                    color = colors.textMuted,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.semantics {
                        contentDescription = if (active.isUnlimited) {
                            "无限制模式"
                        } else {
                            "定时 ${active.plannedMinutes} 分钟"
                        }
                    },
                )
            }
            Spacer(modifier = Modifier.weight(1f))
            // Instrument typography: CURRENT TIME caption, the system wall
            // clock as the hero, a quiet wide-tracked date line, one hairline
            // and the secondary countdown/count-up timer underneath.
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = "CURRENT TIME",
                    style = StardustType.focusClockCaption,
                    color = colors.textSecondary,
                )
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = wallTime,
                    style = StardustType.focusWallClock,
                    color = colors.textPrimary,
                    modifier = Modifier.semantics {
                        contentDescription = "当前时间 $wallTime"
                    },
                )
                Text(
                    text = wallDate,
                    style = StardustType.focusDate,
                    color = colors.textMuted,
                    modifier = Modifier
                        .padding(top = 12.dp)
                        .semantics { contentDescription = wallDate },
                )
                Box(
                    modifier = Modifier
                        .padding(top = 28.dp, bottom = 22.dp)
                        .width(48.dp)
                        .height(stardustHairline())
                        .background(colors.hairlineStrong),
                )
                Text(
                    text = timerText,
                    style = StardustType.focusTimer,
                    color = colors.textSecondary,
                    modifier = Modifier.semantics {
                        contentDescription = "$timerText，长按或上滑可结束专注"
                    },
                )
            }
            Spacer(modifier = Modifier.weight(1f))
            // Quiet exit hint above the bottom status row. Its alpha is owned
            // by the hold gesture: 0.62 at rest, 0.62→0.90 across the sweep,
            // then back to 0.62 when the gesture is released or drifts away.
            Text(
                text = "长按或上滑可提前结束",
                style = StardustType.focusExitHint,
                color = colors.textSecondary,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer { alpha = hintAlpha.value }
                    .padding(bottom = 18.dp),
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = FocusStatusIndicator.text(
                        lockTaskActive = lockTaskActive,
                        dndTakenOver = active.dndTakenOver,
                    ),
                    style = StardustType.numericMeta,
                    color = colors.textMuted,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier
                        .weight(1f)
                        // Clear the -90° declination ruler column on 360dp devices.
                        .padding(start = FocusStatusRulerInset)
                        .height(48.dp)
                        .wrapContentHeight(Alignment.CenterVertically)
                        .clearAndSetSemantics {
                            val status = FocusStatusIndicator.text(
                                lockTaskActive = lockTaskActive,
                                dndTakenOver = active.dndTakenOver,
                            )
                            if (status.isNotEmpty()) contentDescription = "只读状态：$status"
                        },
                )
                if (onOpenInspiration != null) {
                    ActionButton(
                        text = "灵感",
                        modifier = Modifier.height(48.dp),
                        pressInvert = true,
                        motionEnabled = systemMode.motionEnabled,
                        onClick = onOpenInspiration,
                    )
                }
                ActionButton(
                    text = nightVisionLabel,
                    modifier = Modifier
                        .width(96.dp)
                        .height(48.dp),
                    interactionSource = nightVisionButtonInteraction,
                    pressInvert = true,
                    motionEnabled = systemMode.motionEnabled,
                    onClick = onToggleNightVision,
                )
            }
        }
        if (inspectedNode != null) {
            StarPreviewCard(
                node = inspectedNode,
                content = inspectedStar?.content,
                statusConfig = statusConfig,
                isMotif = inspectedNode.id in motifIds,
                isMother = inspectedNode.id in motherIds,
                onDismiss = { onInspectStar(null) },
                readOnlyHint = "只读预览",
                motionEnabled = systemMode.motionEnabled,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .graphicsLayer {
                        translationX = shift.xDp * density.density
                        translationY = shift.yDp * density.density
                    }
                    .padding(horizontal = 20.dp, vertical = 14.dp)
                    .padding(bottom = 66.dp),
            )
        }
    }
}

private const val FOCUS_PREFLIGHT_IDLE_ALPHA = 0.24f
private const val FOCUS_ACTIVE_IDLE_ALPHA = 0.28f
private const val FOCUS_UNSELECTED_STAR_ALPHA = 0.18f
private const val FOCUS_UNSELECTED_EDGE_ALPHA = 0.16f
private const val FOCUS_PEER_MOTIF_ALPHA = 0.76f
internal const val FOCUS_PREFLIGHT_SCRIM_ALPHA = 0.90f
internal const val FOCUS_PREFLIGHT_PRIMARY_HEIGHT_DP = 52
internal const val FOCUS_PREFLIGHT_PRIMARY_CORNER_DP = 6
internal const val FOCUS_PREFLIGHT_PRIMARY_FONT_SP = 15f

/** Keeps the footer LOCKED/DND status well clear of the -90° declination ruler column. */
private val FocusStatusRulerInset = 44.dp

@Composable
internal fun FocusMeteorScreen(
    active: ActiveFocus,
    onFinished: () -> Unit,
    modifier: Modifier = Modifier,
    motionEnabled: Boolean = true,
) {
    val colors = StardustTheme.colors
    val progress = remember(active.sessionId, motionEnabled) { Animatable(0f) }
    LaunchedEffect(active.sessionId, motionEnabled) {
        if (motionEnabled) {
            progress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 900, easing = LinearEasing),
            )
        } else {
            progress.snapTo(1f)
        }
        delay(120)
        onFinished()
    }
    Box(
        modifier = modifier
            .fillMaxSize()
            .stardustSkyBackground(colors)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 28.dp),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(150.dp)
                .semantics { contentDescription = "一颗流星划过星图" },
        ) {
            val p = progress.value
            val startX = size.width * 0.08f
            val startY = size.height * 0.12f
            val endX = size.width * 0.92f
            val endY = size.height * 0.86f
            val x = startX + (endX - startX) * p
            val y = startY + (endY - startY) * p
            val tailX = startX + (endX - startX) * (p - 0.25f).coerceAtLeast(0f)
            val tailY = startY + (endY - startY) * (p - 0.25f).coerceAtLeast(0f)
            drawLine(
                color = colors.accentPrimary.copy(alpha = 0.55f * (1f - p * 0.4f)),
                start = Offset(tailX, tailY),
                end = Offset(x, y),
                strokeWidth = 2.dp.toPx(),
            )
            drawCircle(
                color = colors.accentPrimary.copy(alpha = 1f - p * 0.35f),
                radius = 5.dp.toPx(),
                center = Offset(x, y),
            )
            drawCircle(
                color = colors.accentPrimary.copy(alpha = 0.25f * (1f - p)),
                radius = 14.dp.toPx(),
                center = Offset(x, y),
            )
        }
        Text(
            text = "流星已落下",
            style = StardustType.pageTitle,
            color = colors.textPrimary,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 60.dp),
        )
    }
}

@Composable
internal fun FocusEndingScreen(modifier: Modifier = Modifier) {
    val colors = StardustTheme.colors
    Box(
        modifier = modifier
            .fillMaxSize()
            .stardustSkyBackground(colors)
            .statusBarsPadding()
            .navigationBarsPadding(),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = "正在收束专注…",
            style = StardustType.body,
            color = colors.textSecondary,
        )
    }
}

@Composable
internal fun FocusSummaryScreen(
    summary: FocusSummary,
    onDismiss: () -> Unit,
    onOpenDndSettings: () -> Unit,
    modifier: Modifier = Modifier,
    shift: FocusShift = FocusShift(0f, 0f),
) {
    val colors = StardustTheme.colors
    Column(
        modifier = modifier
            .fillMaxSize()
            .stardustSkyBackground(colors)
            .statusBarsPadding()
            .navigationBarsPadding()
            .graphicsLayer {
                translationX = shift.xDp * density
                translationY = shift.yDp * density
            }
            .padding(horizontal = 20.dp, vertical = 18.dp),
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
        ) {
            Text(
                text = "本次专注",
                style = StardustType.constellationLabel,
                color = colors.textMuted,
            )
            Text(
                text = summaryTitle(summary),
                style = StardustType.pageTitle,
                color = colors.textPrimary,
                modifier = Modifier.padding(top = 8.dp),
            )
            Text(
                text = summarySubtitle(summary),
                style = StardustType.bodyCompact,
                color = colors.textSecondary,
                modifier = Modifier.padding(top = 6.dp, bottom = 18.dp),
            )
            SummaryMetricRow(
                label = "计划时长",
                value = FocusDurations.label(summary.plannedMinutes),
            )
            SummaryMetricRow(label = "实际沉浸", value = "${summary.actualMinutes} 分钟")
            SummaryMetricRow(label = "本次落星", value = "${summary.starsCreatedCount} 颗")
            if (!summary.recordSaved) {
                val dndMessage = if (summary.dndRestorePending) {
                    "勿扰尚未恢复，见下方提示。"
                } else {
                    "勿扰已恢复。"
                }
                InlineNote(
                    text = "本次专注记录未能保存到本地；锁机已解除，$dndMessage",
                    modifier = Modifier.padding(top = 12.dp),
                )
            }
            if (summary.airplaneModeStillOn) {
                InlineNote(
                    text = "飞行模式仍处于开启状态，网络需要时请手动关闭。",
                    modifier = Modifier.padding(top = 12.dp),
                )
            }
            if (summary.dndRestorePending) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(colors.surfaceSheet)
                        .border(stardustHairline(), colors.dangerMuted, RoundedCornerShape(8.dp))
                        .padding(14.dp),
                ) {
                    Text(
                        text = "勿扰状态尚未恢复",
                        style = StardustType.bodyCompact,
                        color = colors.dangerText,
                    )
                    Text(
                        text = "星记会保留原始快照；请在勿扰访问设置中重新授权后返回，或按下方提示处理。",
                        style = StardustType.bodyCompact,
                        color = colors.textSecondary,
                        modifier = Modifier.padding(top = 6.dp, bottom = 10.dp),
                    )
                    ActionButton(
                        text = "前往勿扰访问设置",
                        modifier = Modifier.fillMaxWidth(),
                        onClick = onOpenDndSettings,
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(12.dp))
        FocusPrimaryButton(
            text = "返回星图",
            modifier = Modifier.fillMaxWidth(),
            onClick = onDismiss,
        )
    }
}

private fun summaryTitle(summary: FocusSummary): String =
    if (summary.completed) "专注完成" else "专注已提前结束"

private fun summarySubtitle(summary: FocusSummary): String =
    if (summary.completed) {
        "本次专注已完成，锁机任务已解除；勿扰按原始快照恢复。"
    } else {
        "已提前结束本次专注，锁机任务已解除；勿扰按原始快照恢复。"
    }

@Composable
private fun SummaryMetricRow(label: String, value: String) {
    val colors = StardustTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = StardustType.bodyCompact,
            color = colors.textSecondary,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = value,
            // Summary values are numeric metrics (minutes/count): keep the
            // pageTitle size and weight, but align digits with tabular nums.
            style = StardustType.pageTitle.copy(fontFeatureSettings = "tnum"),
            color = colors.textPrimary,
        )
    }
}

@Composable
private fun FocusToggleRow(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    dot: Color? = null,
    selectedBadge: Boolean = false,
) {
    val colors = StardustTheme.colors
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val active = selected || pressed
    val shape = RoundedCornerShape(8.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .heightIn(min = 48.dp)
            .clip(shape)
            .background(
                when {
                    selected -> colors.selectionFill
                    pressed -> colors.pressFill
                    else -> Color.Transparent
                },
            )
            .border(
                width = stardustHairline(),
                color = when {
                    selected -> colors.selectionOutline
                    pressed -> colors.pressOutline
                    else -> if (colors.isNightVision) colors.controlOutline else colors.hairline
                },
                shape = shape,
            )
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            )
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (dot != null) {
            Box(
                modifier = Modifier
                    .size(9.dp)
                    .clip(CircleShape)
                    .background(dot),
            )
            Spacer(modifier = Modifier.width(10.dp))
        }
        Text(
            text = label,
            style = StardustType.bodyCompact,
            color = colors.textPrimary,
            modifier = Modifier.weight(1f),
        )
        if (selectedBadge) {
            // Always occupy the badge slot; the off state is alpha 0, not a
            // different layout, so toggling never shifts the row content.
            NightVisionBadge(text = "已选", visible = selected)
        } else {
            Text(
                text = if (selected) "已选" else "选择",
                style = StardustType.numericMeta,
                color = if (active) colors.textPrimary else colors.textMuted,
            )
        }
    }
}

/**
 * Compact night-vision state badge: the only filled use of nvAccentPrimary.
 * The composable stays in the layout when [visible] is false (alpha 0 and
 * hidden from accessibility) so its slot keeps a stable width and height.
 */
@Composable
private fun NightVisionBadge(
    text: String,
    modifier: Modifier = Modifier,
    visible: Boolean = true,
) {
    Text(
        text = text,
        style = StardustType.numericMeta,
        color = NightVisionPalette.onAccent,
        maxLines = 1,
        softWrap = false,
        modifier = modifier
            .alpha(if (visible) 1f else 0f)
            .then(if (visible) Modifier else Modifier.clearAndSetSemantics {})
            .clip(RoundedCornerShape(6.dp))
            .background(NightVisionPalette.accentPrimary)
            .padding(horizontal = 8.dp, vertical = 3.dp),
    )
}

/**
 * 专注流程主操作按钮。
 * [isTerminalPrimary] 为 true 时启用第三级形式 C（低饱和钢蓝实底 / 夜视暗红实底，
 * 非夜视按压向画布压暗 12%，夜视保留提亮；禁用为透明底 + 不透明弱描边 + 可读 muted/暗红字）
 * —— 仅用于「开始专注」。
 * 非终局动作（「启动专注」「返回星图」）回落中性抬底描边样式，避免抢过主按钮。
 */
@Composable
internal fun FocusPrimaryButton(
    text: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    isTerminalPrimary: Boolean = false,
    motionEnabled: Boolean = true,
    onClick: () -> Unit,
) {
    val colors = StardustTheme.colors
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val pressTarget = if (enabled && pressed) 1f else 0f
    val pressProgress by animateFloatAsState(
        targetValue = pressTarget,
        animationSpec = formCPressAnimationSpec(motionEnabled, pressTarget > 0f),
        label = "focusPrimaryPress",
    )
    val shape = RoundedCornerShape(if (isTerminalPrimary) FOCUS_PREFLIGHT_PRIMARY_CORNER_DP.dp else 8.dp)
    val fill = when {
        isTerminalPrimary && !enabled -> colors.primaryCDisabledFill
        isTerminalPrimary -> blendSrgb(colors.primaryCEnabledFill, colors.primaryCPressedFill, pressProgress)
        !enabled -> Color.Transparent
        else -> blendSrgb(colors.surfaceElevated, colors.pressFill, pressProgress)
    }
    val outline = when {
        isTerminalPrimary && !enabled -> colors.primaryCDisabledBorder
        isTerminalPrimary -> blendSrgb(colors.primaryCEnabledBorder, colors.primaryCPressedBorder, pressProgress)
        !enabled -> if (colors.isNightVision) colors.controlOutline else colors.hairline
        else -> blendSrgb(colors.controlOutline, colors.pressOutline, pressProgress)
    }
    val labelColor = when {
        isTerminalPrimary && !enabled -> colors.primaryCDisabledInk
        isTerminalPrimary -> blendSrgb(colors.primaryCEnabledInk, colors.primaryCPressedInk, pressProgress)
        !enabled -> colors.controlDisabledInk
        else -> colors.textPrimary
    }
    Box(
        modifier = modifier
            .then(
                if (isTerminalPrimary) {
                    Modifier.height(FOCUS_PREFLIGHT_PRIMARY_HEIGHT_DP.dp)
                } else {
                    Modifier.heightIn(min = 52.dp)
                },
            )
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onClick = onClick,
            )
            // 终局主按钮整块 52dp 为实底热区；非终局动作保持前序 52dp 最小高度与 8dp 圆角。
            .clip(shape)
            .background(fill, shape)
            .border(
                width = if (isTerminalPrimary) 1.dp else stardustHairline(),
                color = outline,
                shape = shape,
            )
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = if (isTerminalPrimary) {
                StardustType.body.copy(
                    fontSize = FOCUS_PREFLIGHT_PRIMARY_FONT_SP.sp,
                    lineHeight = 20.sp,
                    fontWeight = FontWeight.Medium,
                )
            } else {
                StardustType.bodyCompact
            },
            color = labelColor,
        )
    }
}
