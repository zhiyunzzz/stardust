package com.stardust.app.ui.starmap

import android.content.Context
import android.os.PowerManager
import android.provider.Settings
import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.stardust.app.AppContainer
import com.stardust.app.core.capture.QuickCaptureDraftStore
import com.stardust.app.core.time.AppClock
import com.stardust.app.data.local.entity.CategoryEntity
import com.stardust.app.data.local.entity.FocusSessionEntity
import com.stardust.app.data.local.entity.StarEntity
import com.stardust.app.data.repository.CategoryRepository
import com.stardust.app.data.repository.ImportRepository
import com.stardust.app.data.repository.StarDeleteUndo
import com.stardust.app.data.repository.StarRepository
import com.stardust.app.focus.FocusPhase
import com.stardust.app.focus.FocusSessionController
import com.stardust.app.focus.FocusUiState
import com.stardust.app.ui.components.StardustEmptyHint
import com.stardust.app.ui.components.StardustGlassAddButton
import com.stardust.app.ui.components.StardustIconButton
import com.stardust.app.ui.components.StardustTopBar
import com.stardust.app.ui.components.stardustSkyBackground
import com.stardust.app.ui.export.ExportImportScreen
import com.stardust.app.ui.focus.FocusHost
import com.stardust.app.ui.focus.StardustSystemBars
import com.stardust.app.ui.icons.StardustIcons
import com.stardust.app.ui.list.StarExplorerScreen
import com.stardust.app.ui.settings.StardustSettingsScreen
import com.stardust.app.ui.timelapse.StarTimelapseScreen
import com.stardust.app.ui.theme.StardustTheme
import com.stardust.app.ui.theme.StardustType
import com.stardust.app.ui.theme.stardustHairline
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val TAG = "StardustStarMap"

private data class StarDragState(
    val starId: String,
    val currentWorld: Offset,
    val moved: Boolean,
)

/**
 * L0 star-map route: connects the Room flows, the 30-day dimming clock and the
 * manual [AppContainer] to the pure render / camera layers.
 *
 * [applyDimming] is the reserved bypass for Slice 6 replay: passing `false`
 * makes the snapshot ignore old-fragment dimming without changing timestamps.
 */
@Composable
fun StarMapRoute(
    container: AppContainer,
    modifier: Modifier = Modifier,
    applyDimming: Boolean = true,
    pendingLandingStarId: String? = null,
    onPendingLandingConsumed: () -> Unit = {},
) {
    val stars: List<StarEntity> by container.starRepository.observeAll()
        .collectAsStateWithLifecycle(initialValue = emptyList())
    val categories: List<CategoryEntity> by container.categoryRepository.observeAll()
        .collectAsStateWithLifecycle(initialValue = emptyList())
    val focusSessions: List<FocusSessionEntity> by container.focusRepository.observeAll()
        .collectAsStateWithLifecycle(initialValue = emptyList())
    val focusState by container.focusController.state.collectAsStateWithLifecycle()

    val context = LocalContext.current
    var nowMillis by remember { mutableLongStateOf(container.clock.nowMillis()) }
    var motionEnabled by remember { mutableStateOf(isStarMapMotionEnabled(context)) }
    val snapshot = remember(stars, nowMillis, applyDimming) {
        StarRenderSnapshot.build(
            stars = stars,
            nowMillis = nowMillis,
            dimAfterMillis = StarRenderSnapshot.DEFAULT_DIM_AFTER_MILLIS,
            applyDimming = applyDimming,
        )
    }

    // ON_RESUME catches clock changes and power/animation setting changes made
    // while the process was backgrounded.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        nowMillis = container.clock.nowMillis()
        motionEnabled = isStarMapMotionEnabled(context)
    }

    // Sleep exactly until the next RAW leaf crosses the strict-30-day boundary,
    // then rebuild at that boundary. `applyDimming=false` yields no due stars.
    LaunchedEffect(snapshot) {
        val waitMillis = StarDimRefresh.delayMillis(snapshot) ?: return@LaunchedEffect
        delay(waitMillis)
        nowMillis = maxOf(container.clock.nowMillis(), snapshot.generatedAtMillis + waitMillis)
    }

    LaunchedEffect(snapshot.brokenLinkChildIds) {
        if (snapshot.brokenLinkChildIds.isNotEmpty()) {
            Log.w(TAG, "Ignoring broken parent links for stars: ${snapshot.brokenLinkChildIds}")
        }
    }

    StardustTheme {
        StardustSystemBars()
        StarMapScreen(
            snapshot = snapshot,
            stars = stars,
            categories = categories,
            motionTimeNanos = rememberStarMapMotionTicks(motionEnabled),
            motionEnabled = motionEnabled,
            starRepository = container.starRepository,
            categoryRepository = container.categoryRepository,
            focusSessions = focusSessions,
            importRepository = container.importRepository,
            clock = container.clock,
            draftStore = container.quickCaptureDraftStore,
            modifier = modifier,
            pendingLandingStarId = pendingLandingStarId,
            onPendingLandingConsumed = onPendingLandingConsumed,
            onFocus = { container.focusController.openSetup() },
            focusController = container.focusController,
            focusState = focusState,
        )
    }
}

/**
 * Drives the ambient motion clock (RAW breathing, INCUBATING orbit, dust) at
 * display refresh rate only while the device allows animations; otherwise the
 * map freezes at time 0 and stays a static, low-power drawing.
 */
@Composable
internal fun rememberStarMapMotionTicks(
    motionEnabled: Boolean,
): androidx.compose.runtime.State<Long> {
    val motionTimeNanos = remember { mutableLongStateOf(0L) }
    LaunchedEffect(motionEnabled) {
        if (!motionEnabled) {
            motionTimeNanos.longValue = 0L
            return@LaunchedEffect
        }
        // Start from zero at the first animated frame: the animation reads
        // elapsed nanos (not absolute uptime), so Float seconds stay precise
        // even after long device uptimes.
        val startNanos = withFrameNanos { it }
        while (true) {
            withFrameNanos { frameNanos ->
                motionTimeNanos.longValue = (frameNanos - startNanos).coerceAtLeast(0L)
            }
        }
    }
    return motionTimeNanos
}

private fun isStarMapMotionEnabled(context: Context): Boolean {
    val animatorScale = Settings.Global.getFloat(
        context.contentResolver,
        Settings.Global.ANIMATOR_DURATION_SCALE,
        1f,
    )
    val powerManager = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
    return StarMapBackdrop.shouldAnimate(
        animatorDurationScale = animatorScale,
        powerSaveMode = powerManager?.isPowerSaveMode == true,
    )
}

/**
 * L0 star-map shell: top bar (<= 4 icons), the Canvas, the quiet empty hint,
 * the centred glass "+" placeholder, the context-only Fit All button, and the
 * S2b selection / detail / outline / naming / three-way delete overlays.
 */
@Composable
internal fun StarMapScreen(
    snapshot: StarRenderSnapshot,
    stars: List<StarEntity>,
    categories: List<CategoryEntity>,
    motionTimeNanos: androidx.compose.runtime.State<Long>,
    motionEnabled: Boolean,
    starRepository: StarRepository,
    categoryRepository: CategoryRepository,
    focusSessions: List<FocusSessionEntity>,
    importRepository: ImportRepository,
    clock: AppClock,
    draftStore: QuickCaptureDraftStore,
    modifier: Modifier = Modifier,
    pendingLandingStarId: String? = null,
    onPendingLandingConsumed: () -> Unit = {},
    onFocus: () -> Unit = {},
    focusController: FocusSessionController? = null,
    focusState: FocusUiState? = null,
) {
    val colors = StardustTheme.colors
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()

    var canvasSize by remember { mutableStateOf(IntSize.Zero) }
    val navBarBottomPx = WindowInsets.navigationBars.getBottom(density).toFloat()
    val viewportRect = remember(canvasSize) {
        Rect(0f, 0f, canvasSize.width.toFloat(), canvasSize.height.toFloat())
    }
    val contentRect = remember(canvasSize, navBarBottomPx, density.density) {
        StarMapViewportPolicy.contentRect(
            canvasWidthPx = canvasSize.width,
            canvasHeightPx = canvasSize.height,
            navBarBottomPx = navBarBottomPx,
            densityPx = density.density,
        )
    }
    val contentBounds = remember(snapshot, density.density) {
        StarMapViewportPolicy.contentBounds(snapshot.nodes, density.density)
    }
    val defaultViewport = remember(contentBounds, contentRect) {
        StarMapViewportPolicy.defaultViewport(contentBounds, contentRect)
    }
    val keepVisiblePx = with(density) { 48.dp.toPx() }

    // `null` means "follow the default fit": the default is applied in the same
    // composition that learns the canvas size, so there is no identity-camera
    // flash. Once the user pans/zooms, the camera is pinned to [userViewport]
    // and a DB edit must not yank a panned map.
    var userViewport by remember { mutableStateOf<StarMapViewport?>(null) }
    val viewport = userViewport ?: defaultViewport

    // If the content bounds shrink while the user is panned (e.g. stars are
    // deleted), re-apply the 48dp visibility guard so the camera cannot be left
    // staring at empty space.
    LaunchedEffect(contentBounds, viewportRect, keepVisiblePx) {
        val current = userViewport ?: return@LaunchedEffect
        val scale = StarMapViewportPolicy.clampScale(current.scale)
        val offset = StarMapViewportPolicy.clampOffset(
            offset = current.offset,
            scale = scale,
            contentBounds = contentBounds,
            viewportRect = viewportRect,
            keepVisiblePx = keepVisiblePx,
        )
        if (scale != current.scale || offset != current.offset) {
            userViewport = StarMapViewport(offset = offset, scale = scale)
        }
    }

    // Gesture callbacks are recreated once; rememberUpdatedState keeps them
    // reading the latest camera / bounds / snapshot without restarting pointerInput.
    val currentViewport by rememberUpdatedState(viewport)
    val currentContentBounds by rememberUpdatedState(contentBounds)
    val currentViewportRect by rememberUpdatedState(viewportRect)
    val currentKeepVisiblePx by rememberUpdatedState(keepVisiblePx)
    val currentSnapshot by rememberUpdatedState(snapshot)
    val currentDensityPx by rememberUpdatedState(density.density)

    var selectedId by remember { mutableStateOf<String?>(null) }
    var detailStarId by remember { mutableStateOf<String?>(null) }
    var outlineRootId by remember { mutableStateOf<String?>(null) }
    var namingStarId by remember { mutableStateOf<String?>(null) }
    var deleteStarId by remember { mutableStateOf<String?>(null) }
    var settingsOpen by remember { mutableStateOf(false) }
    var exportImportOpen by remember { mutableStateOf(false) }
    var explorerOpen by remember { mutableStateOf(false) }
    var timelapseOpen by remember { mutableStateOf(false) }
    var undoDelete by remember { mutableStateOf<StarDeleteUndo?>(null) }
    var undoPosition by remember { mutableStateOf<StarPositionUndo?>(null) }
    var undoPositionLabel by remember { mutableStateOf("已移动星点") }
    var dragState by remember { mutableStateOf<StarDragState?>(null) }
    var quickCaptureOpen by remember { mutableStateOf(false) }
    var categoryManagementOpen by remember { mutableStateOf(false) }
    var landingEffect by remember { mutableStateOf<StarLandingEffect?>(null) }
    var debugBusy by remember { mutableStateOf(false) }
    var debugMessage by remember { mutableStateOf<String?>(null) }

    val selectedBranchIds = remember(snapshot, selectedId) { snapshot.branchIdsFor(selectedId) }
    val detailStar = detailStarId?.let { id -> stars.firstOrNull { it.id == id } }
    val detailNode = detailStar?.let { snapshot.byId[it.id] }
    val namingStar = namingStarId?.let { id -> stars.firstOrNull { it.id == id } }
    val deleteStar = deleteStarId?.let { id -> stars.firstOrNull { it.id == id } }
    val outlineRoot = outlineRootId?.let { snapshot.byId[it] }

    LaunchedEffect(snapshot, selectedId) {
        if (selectedId != null && snapshot.byId[selectedId] == null) {
            selectedId = null
            detailStarId = null
        }
    }
    LaunchedEffect(undoDelete) {
        val pending = undoDelete ?: return@LaunchedEffect
        delay(4_000L)
        if (undoDelete == pending) undoDelete = null
    }
    LaunchedEffect(undoPosition) {
        val pending = undoPosition ?: return@LaunchedEffect
        delay(4_000L)
        if (undoPosition == pending) undoPosition = null
    }
    LaunchedEffect(landingEffect, motionEnabled) {
        val effect = landingEffect ?: return@LaunchedEffect
        if (!motionEnabled) {
            delay(360L)
            if (landingEffect == effect) landingEffect = null
            return@LaunchedEffect
        }
        while (true) {
            withFrameNanos { }
            val elapsed = StarLandingTimeline.elapsedMs(motionTimeNanos.value, effect.startedAtNanos)
            if (StarLandingTimeline.isFinished(elapsed)) break
        }
        if (landingEffect == effect) landingEffect = null
    }
    BackHandler(
        enabled = !settingsOpen && !exportImportOpen && !explorerOpen && !timelapseOpen &&
            outlineRootId == null && selectedId != null && detailStarId == null,
    ) {
        selectedId = null
    }

    val fitAllVisible = StarMapViewportPolicy.isFitAllVisible(
        isEmpty = snapshot.isEmpty,
        viewport = viewport,
        defaultViewport = defaultViewport,
    )
    val fitAllAlpha by animateFloatAsState(
        targetValue = if (fitAllVisible) 1f else 0f,
        animationSpec = tween(durationMillis = 180),
        label = "fitAllAlpha",
    )
    // Visual centre of the 76dp glass "+" (20dp lift + half height) in canvas
    // pixels: the particle arc for a new star starts from this point.
    val addButtonCenterBottomPx = with(density) { 58.dp.toPx() }
    val landingOrigin = remember(canvasSize, navBarBottomPx, addButtonCenterBottomPx) {
        if (canvasSize.width <= 0 || canvasSize.height <= 0) {
            null
        } else {
            Offset(
                x = canvasSize.width / 2f,
                y = (canvasSize.height - navBarBottomPx - addButtonCenterBottomPx).coerceAtLeast(0f),
            )
        }
    }

    // S4 external entry landing: QuickCaptureActivity / ShareReceiver hand the
    // new star id via MainActivity's intent. Wait until both the Room flow has
    // the row and the canvas origin is measured, then play the same arc as an
    // in-map save and clear the one-shot pending id.
    LaunchedEffect(pendingLandingStarId, snapshot, landingOrigin) {
        val starId = pendingLandingStarId ?: return@LaunchedEffect
        if (landingOrigin == null || snapshot.byId[starId] == null) return@LaunchedEffect
        onPendingLandingConsumed()
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        landingEffect = StarLandingEffect(
            starId = starId,
            startedAtNanos = motionTimeNanos.value,
            kind = StarLandingKind.NEW_STAR,
        )
    }

    val undoLabel = when {
        undoDelete != null -> "已删除 ${undoDelete!!.deletedStars.size} 颗星"
        undoPosition != null -> undoPositionLabel
        else -> null
    }

    Box(modifier = modifier.fillMaxSize().stardustSkyBackground(colors)) {
        if (categoryManagementOpen) {
            CategoryManagementScreen(
                categories = categories,
                stars = stars,
                categoryRepository = categoryRepository,
                clock = clock,
                onBack = { categoryManagementOpen = false },
            )
        } else if (exportImportOpen) {
            ExportImportScreen(
                stars = stars,
                categories = categories,
                focusSessions = focusSessions,
                importRepository = importRepository,
                clock = clock,
                onBack = { exportImportOpen = false },
                modifier = Modifier.fillMaxSize(),
            )
        } else if (settingsOpen) {
            StardustSettingsScreen(
                onBack = { settingsOpen = false },
                onOpenCategories = { categoryManagementOpen = true },
                onOpenExportImport = { exportImportOpen = true },
                debugSeedCount = stars.count { it.isDebugSeed },
                debugBusy = debugBusy,
                debugMessage = debugMessage,
                onDebugSeed = { count ->
                    if (!debugBusy) {
                        debugBusy = true
                        debugMessage = null
                        scope.launch {
                            val now = clock.nowMillis()
                            val seeded = runCatching {
                                starRepository.seedDebugStars(
                                    count = count,
                                    now = now,
                                    seed = now,
                                    categoryIds = categories.map { it.id },
                                )
                            }.onFailure {
                                Log.w(TAG, "Debug seed failed", it)
                            }.getOrNull()
                            debugBusy = false
                            if (seeded != null) {
                                userViewport = null
                                selectedId = null
                                detailStarId = null
                                outlineRootId = null
                                namingStarId = null
                                deleteStarId = null
                                undoDelete = null
                                undoPosition = null
                                debugMessage = "已灌注 ${seeded.size} 颗测试星 · 仅 Debug"
                            } else {
                                debugMessage = "灌注失败，请重试"
                            }
                        }
                    }
                },
                onDebugClear = {
                    if (!debugBusy) {
                        debugBusy = true
                        debugMessage = null
                        scope.launch {
                            val cleared = runCatching {
                                starRepository.clearDebugSeedStars(clock.nowMillis())
                            }.onFailure {
                                Log.w(TAG, "Debug clear failed", it)
                            }.getOrNull()
                            debugBusy = false
                            if (cleared != null) {
                                userViewport = null
                                selectedId = null
                                detailStarId = null
                                outlineRootId = null
                                namingStarId = null
                                deleteStarId = null
                                undoDelete = null
                                undoPosition = null
                                debugMessage = "已清空 $cleared 颗造数星"
                            } else {
                                debugMessage = "清空失败，请重试"
                            }
                        }
                    }
                },
            )
        } else if (explorerOpen) {
            StarExplorerScreen(
                stars = stars,
                categories = categories,
                onBack = { explorerOpen = false },
                onOpenStar = { id ->
                    snapshot.nodes.firstOrNull { it.id == id }?.let { node ->
                        userViewport = StarMapViewportPolicy.focusOn(
                            node = node,
                            densityPx = density.density,
                            current = viewport,
                            contentBounds = contentBounds,
                            viewportRect = viewportRect,
                            keepVisiblePx = keepVisiblePx,
                        )
                    }
                    explorerOpen = false
                    selectedId = id
                    detailStarId = id
                },
                onOpenTimelapse = {
                    explorerOpen = false
                    timelapseOpen = true
                },
                modifier = Modifier.fillMaxSize(),
            )
        } else if (timelapseOpen) {
            StarTimelapseScreen(
                stars = stars,
                categories = categories,
                onBack = { timelapseOpen = false },
                modifier = Modifier.fillMaxSize(),
            )
        } else if (outlineRootId != null && outlineRoot != null) {
            StarOutlineScreen(
                snapshot = snapshot,
                rootId = outlineRootId!!,
                onBack = {
                    detailStarId = outlineRootId
                    outlineRootId = null
                },
                onSelect = { id ->
                    selectedId = id
                    detailStarId = id
                    outlineRootId = null
                },
            )
        } else {
            Column(modifier = Modifier.fillMaxSize()) {
                StardustTopBar(
                    totalCount = snapshot.totalCount,
                    onViewSwitch = { explorerOpen = true },
                    onSearch = { explorerOpen = true },
                    onFocus = onFocus,
                    onMore = { settingsOpen = true },
                )
                HorizontalDivider(
                    modifier = Modifier.fillMaxWidth(),
                    thickness = stardustHairline(),
                    color = colors.hairline,
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .onSizeChanged { canvasSize = it },
                ) {
                    StarMapCanvas(
                        snapshot = snapshot,
                        categories = categories,
                        viewport = viewport,
                        canvasSize = canvasSize,
                        motionTimeNanos = motionTimeNanos,
                        motionEnabled = motionEnabled,
                        selectedBranchIds = selectedBranchIds,
                        draggingId = dragState?.starId,
                        dragWorld = dragState?.currentWorld,
                        landingEffect = landingEffect,
                        landingOrigin = landingOrigin,
                        modifier = Modifier
                            .fillMaxSize()
                            .pointerInput(Unit) {
                                detectTransformGestures { centroid, pan, zoom, _ ->
                                    userViewport = StarMapViewportPolicy.transform(
                                        viewport = currentViewport,
                                        pan = pan,
                                        zoom = zoom,
                                        centroid = centroid,
                                        contentBounds = currentContentBounds,
                                        viewportRect = currentViewportRect,
                                        keepVisiblePx = currentKeepVisiblePx,
                                    )
                                }
                            }
                            .pointerInput(Unit) {
                                detectTapGestures(
                                    onTap = { tap ->
                                        val hit = currentSnapshot.hitTestStar(
                                            screenPoint = tap,
                                            viewport = currentViewport,
                                            densityPx = currentDensityPx,
                                        )
                                        if (hit != null) {
                                            selectedId = hit
                                            detailStarId = hit
                                        } else {
                                            selectedId = null
                                            detailStarId = null
                                        }
                                    },
                                    onDoubleTap = {
                                        userViewport = null
                                        selectedId = null
                                        detailStarId = null
                                    },
                                )
                            }
                            .pointerInput(Unit) {
                                var startWorld = Offset.Zero
                                var accumulated = Offset.Zero
                                detectDragGesturesAfterLongPress(
                                    onDragStart = { start ->
                                        val hit = currentSnapshot.hitTestStar(
                                            screenPoint = start,
                                            viewport = currentViewport,
                                            densityPx = currentDensityPx,
                                        )
                                        val node = hit?.let { currentSnapshot.byId[it] }
                                        if (node != null) {
                                            startWorld = Offset(
                                                node.posX * currentDensityPx,
                                                node.posY * currentDensityPx,
                                            )
                                            accumulated = Offset.Zero
                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                            dragState = StarDragState(node.id, startWorld, false)
                                        }
                                    },
                                    onDrag = { change, dragAmount ->
                                        val current = dragState ?: return@detectDragGesturesAfterLongPress
                                        change.consume()
                                        accumulated += StarMapViewportPolicy.dragWorldDelta(
                                            screenDelta = dragAmount,
                                            scale = currentViewport.scale,
                                        )
                                        dragState = current.copy(
                                            currentWorld = startWorld + accumulated,
                                            moved = true,
                                        )
                                    },
                                    onDragEnd = {
                                        val finished = dragState
                                        dragState = null
                                        if (finished != null && finished.moved) {
                                            val node = currentSnapshot.byId[finished.starId]
                                            if (node != null) {
                                                undoDelete = null
                                                undoPosition = StarPositionUndo(
                                                    starId = finished.starId,
                                                    previousPosX = node.posX.toDouble(),
                                                    previousPosY = node.posY.toDouble(),
                                                    wasManual = node.isManualPos,
                                                )
                                                undoPositionLabel = "已移动星点"
                                                val world = finished.currentWorld
                                                scope.launch {
                                                    starRepository.setPosition(
                                                        finished.starId,
                                                        (world.x / currentDensityPx).toDouble(),
                                                        (world.y / currentDensityPx).toDouble(),
                                                        isManualPos = true,
                                                        now = clock.nowMillis(),
                                                    )
                                                }
                                            }
                                        }
                                    },
                                    onDragCancel = { dragState = null },
                                )
                            },
                    )

                    if (snapshot.isEmpty) {
                        StardustEmptyHint(
                            modifier = Modifier
                                .align(Alignment.Center)
                                .padding(bottom = 36.dp),
                        )
                    }

                    // Fit All stays hidden at the default camera and fades in on
                    // the lower right only after a pan/zoom deviation. Same 58dp
                    // centre line above the nav bar as the 76dp glass "+" (30+28
                    // = 20+38 = 58dp).
                    if (fitAllAlpha > 0.01f) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .navigationBarsPadding()
                                .padding(end = 20.dp, bottom = 30.dp)
                                .size(56.dp)
                                .graphicsLayer { alpha = fitAllAlpha }
                                .border(
                                    width = stardustHairline(),
                                    color = colors.hairline,
                                    shape = CircleShape,
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            StardustIconButton(
                                icon = StardustIcons.FitAll,
                                contentDescription = "适应全部星点",
                                onClick = { userViewport = null },
                                tint = colors.textSecondary,
                            )
                        }
                    }

                    StardustGlassAddButton(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .navigationBarsPadding()
                            .padding(bottom = 20.dp),
                        onClick = { quickCaptureOpen = true },
                    )

                    if (undoLabel != null) {
                        StarUndoBar(
                            label = undoLabel,
                            onUndo = {
                                val pendingDelete = undoDelete
                                val pendingPosition = undoPosition
                                if (pendingDelete != null) {
                                    undoDelete = null
                                    scope.launch {
                                        if (starRepository.undoDelete(pendingDelete, clock.nowMillis())) {
                                            val deletedIds = pendingDelete.deletedStars.mapTo(HashSet()) { it.id }
                                            val rootId = pendingDelete.deletedStars.firstOrNull {
                                                it.parentId == null || it.parentId !in deletedIds
                                            }?.id
                                            if (rootId != null) {
                                                selectedId = rootId
                                                detailStarId = rootId
                                            }
                                        }
                                    }
                                } else if (pendingPosition != null) {
                                    undoPosition = null
                                    scope.launch {
                                        starRepository.setPosition(
                                            id = pendingPosition.starId,
                                            posX = pendingPosition.previousPosX,
                                            posY = pendingPosition.previousPosY,
                                            isManualPos = pendingPosition.wasManual,
                                            now = clock.nowMillis(),
                                        )
                                    }
                                }
                            },
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .navigationBarsPadding()
                                .padding(bottom = 108.dp),
                        )
                    }
                }
            }

            if (detailStar != null && detailNode != null) {
                StarDetailDialog(
                    star = detailStar,
                    node = detailNode,
                    snapshot = snapshot,
                    categories = categories,
                    starRepository = starRepository,
                    clock = clock,
                    onDismiss = {
                        detailStarId = null
                        selectedId = null
                    },
                    onOpenOutline = {
                        outlineRootId = detailStar.id
                        detailStarId = null
                    },
                    onOpenNaming = { namingStarId = detailStar.id },
                    onRequestDelete = { deleteStarId = detailStar.id },
                    onRestoreAuto = {
                        val beforeNode = detailNode
                        undoDelete = null
                        undoPosition = StarPositionUndo(
                            starId = detailStar.id,
                            previousPosX = beforeNode.posX.toDouble(),
                            previousPosY = beforeNode.posY.toDouble(),
                            wasManual = beforeNode.isManualPos,
                        )
                        undoPositionLabel = "已恢复自动摆位"
                        detailStarId = null
                        selectedId = null
                        scope.launch {
                            starRepository.setPosition(
                                id = detailStar.id,
                                posX = 0.0,
                                posY = 0.0,
                                isManualPos = false,
                                now = clock.nowMillis(),
                            )
                        }
                    },
                    onReignited = {
                        val id = detailStar.id
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        landingEffect = StarLandingEffect(
                            starId = id,
                            startedAtNanos = motionTimeNanos.value,
                            kind = StarLandingKind.REIGNITE,
                        )
                    },
                )
            }

            if (namingStar != null) {
                StarNamingDialog(
                    star = namingStar,
                    onDismiss = { namingStarId = null },
                    onSave = { name ->
                        namingStarId = null
                        scope.launch {
                            starRepository.setConstellationName(
                                id = namingStar.id,
                                name = name,
                                now = clock.nowMillis(),
                            )
                        }
                    },
                )
            }

            if (deleteStar != null) {
                val directChildCount = snapshot.nodes.count { it.parentId == deleteStar.id }
                val totalDescendants = snapshot.byId[deleteStar.id]?.descendantCount ?: 0
                StarDeleteDialog(
                    star = deleteStar,
                    directChildCount = directChildCount,
                    totalDescendants = totalDescendants,
                    onDismiss = { deleteStarId = null },
                    onChoose = { mode ->
                        val target = deleteStar
                        deleteStarId = null
                        scope.launch {
                            val undo = starRepository.deleteStarWithUndo(
                                id = target.id,
                                mode = mode,
                                now = clock.nowMillis(),
                            )
                            if (undo != null) {
                                selectedId = null
                                detailStarId = null
                                undoPosition = null
                                undoDelete = undo
                            }
                        }
                    },
                )
            }

            if (quickCaptureOpen) {
                QuickCaptureSheet(
                    categories = categories,
                    snapshot = snapshot,
                    draftStore = draftStore,
                    starRepository = starRepository,
                    categoryRepository = categoryRepository,
                    clock = clock,
                    onDismiss = { quickCaptureOpen = false },
                    onSaved = { saved ->
                        quickCaptureOpen = false
                        undoDelete = null
                        undoPosition = null
                        // Don't preselect from the pre-insert snapshot: the
                        // selection guard runs before the new row arrives.
                        // The landing glow is the creation feedback instead.
                        selectedId = null
                        detailStarId = null
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        landingEffect = StarLandingEffect(
                            starId = saved.id,
                            startedAtNanos = motionTimeNanos.value,
                            kind = StarLandingKind.NEW_STAR,
                        )
                    },
                )
            }

            if (focusController != null && focusState != null && focusState.phase != FocusPhase.IDLE) {
                FocusHost(
                    controller = focusController,
                    state = focusState,
                    snapshot = snapshot,
                    categories = categories,
                    motionTimeNanos = motionTimeNanos.value,
                    motionEnabled = motionEnabled,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }
}
