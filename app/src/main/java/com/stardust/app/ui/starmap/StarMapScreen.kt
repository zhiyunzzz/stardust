package com.stardust.app.ui.starmap

import android.util.Log
import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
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
import androidx.compose.runtime.derivedStateOf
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
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.stardust.app.AppContainer
import com.stardust.app.core.capture.QuickCaptureDraftStore
import com.stardust.app.core.motif.StarMotifPreferences
import com.stardust.app.core.roles.StarRolePreferences
import com.stardust.app.core.settings.CanvasGestureMode
import com.stardust.app.core.settings.EmptyReticleStyle
import com.stardust.app.core.settings.TouchEffectMode
import com.stardust.app.core.status.StarStatusConfig
import com.stardust.app.core.status.StarStatusPreferences
import com.stardust.app.core.time.AppClock
import com.stardust.app.core.theme.StarfieldMath
import com.stardust.app.data.StardustDataException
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
import com.stardust.app.ui.settings.ThemeSettingsScreen
import com.stardust.app.ui.settings.EmptyReticleResources
import com.stardust.app.ui.settings.rememberStardustHapticFeedback
import com.stardust.app.ui.timelapse.StarTimelapseScreen
import com.stardust.app.ui.theme.StardustTheme
import com.stardust.app.ui.theme.StardustType
import com.stardust.app.ui.theme.motion.StardustHaptics
import com.stardust.app.ui.theme.paletteFromThemeSpec
import com.stardust.app.ui.theme.stardustHairline
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.random.Random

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
    val themeState by container.themeRepository.state.collectAsStateWithLifecycle()
    val statusConfig by container.statusPreferences.config.collectAsStateWithLifecycle()
    val motifIds by container.motifPreferences.motifIds.collectAsStateWithLifecycle()
    val motherIds by container.rolePreferences.motherIds.collectAsStateWithLifecycle()
    val whisperIds by container.rolePreferences.whisperIds.collectAsStateWithLifecycle()
    val themeSpec = themeState.spec
    val themeParams = remember(themeSpec) { themeSpec.starfieldParams() }
    val settings by container.settingsPreferences.settings.collectAsStateWithLifecycle()

    var nowMillis by remember { mutableLongStateOf(container.clock.nowMillis()) }
    val systemMode = rememberStarfieldSystemMode()
    val snapshot = remember(stars, nowMillis, applyDimming, themeParams.dormancy, whisperIds, settings.dimAfter30Days) {
        StarRenderSnapshot.build(
            stars = stars,
            nowMillis = nowMillis,
            dimAfterMillis = themeParams.dormancy.windowDays.toLong() * 24L * 60L * 60L * 1000L,
            applyDimming = applyDimming && settings.dimAfter30Days,
            dormancy = themeParams.dormancy,
            whisperIds = whisperIds,
        )
    }

    // ON_RESUME catches clock changes made while the process was backgrounded;
    // system motion/power changes are observed live by rememberStarfieldSystemMode.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        nowMillis = container.clock.nowMillis()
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

    // The focus stage wraps itself in a night-vision StardustTheme, but the
    // system bars sit outside that wrapper. Mirror the active focus appearance
    // here so the bars tint with the same ThemeSpec-derived palette.
    val focusNightVisionActive = focusState.active?.nightVision == true &&
        (focusState.phase == FocusPhase.ACTIVE || focusState.phase == FocusPhase.ESCAPE_CONFIRM)
    val systemBarPalette = remember(themeSpec, focusNightVisionActive) {
        paletteFromThemeSpec(themeSpec, themeSpec.isNightVision || focusNightVisionActive)
    }

    StardustTheme(spec = themeSpec) {
        StardustSystemBars(
            palette = systemBarPalette,
            motionEnabled = systemMode.motionEnabled,
        )
        StarMapScreen(
            snapshot = snapshot,
            stars = stars,
            categories = categories,
            systemMode = systemMode,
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
            statusPreferences = container.statusPreferences,
            statusConfig = statusConfig,
            motifPreferences = container.motifPreferences,
            motifIds = motifIds,
            rolePreferences = container.rolePreferences,
            motherIds = motherIds,
            whisperIds = whisperIds,
            canvasGestureMode = settings.canvasGestureMode,
            touchEffectMode = settings.touchEffectMode,
            quickCaptureDefaultCategoryId = settings.quickCaptureDefaultCategoryId,
            emptyReticleStyle = settings.emptyReticleStyle,
        )
    }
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
    systemMode: StarfieldSystemMode,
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
    statusPreferences: StarStatusPreferences? = null,
    statusConfig: StarStatusConfig = StarStatusConfig.DEFAULT,
    motifPreferences: StarMotifPreferences? = null,
    motifIds: Set<String> = emptySet(),
    rolePreferences: StarRolePreferences? = null,
    motherIds: Set<String> = emptySet(),
    whisperIds: Set<String> = emptySet(),
    canvasGestureMode: CanvasGestureMode = CanvasGestureMode.SINGLE_TAP,
    touchEffectMode: TouchEffectMode = TouchEffectMode.SUBTLE,
    quickCaptureDefaultCategoryId: String? = null,
    emptyReticleStyle: EmptyReticleStyle = EmptyReticleStyle.DEFAULT,
) {
    val colors = StardustTheme.colors
    val density = LocalDensity.current
    val haptic = rememberStardustHapticFeedback()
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
    // Keep the camera in a State object instead of reading its value here:
    // pan frames must redraw the canvas without recomposing the whole screen.
    val userViewport = remember { mutableStateOf<StarMapViewport?>(null) }
    val viewportState = remember(userViewport, defaultViewport) {
        derivedStateOf { userViewport.value ?: defaultViewport }
    }

    // If the content bounds shrink while the user is panned (e.g. stars are
    // deleted), re-apply the 48dp visibility guard so the camera cannot be left
    // staring at empty space.
    LaunchedEffect(contentBounds, viewportRect, keepVisiblePx) {
        val current = userViewport.value ?: return@LaunchedEffect
        val scale = StarMapViewportPolicy.clampScale(current.scale)
        val offset = StarMapViewportPolicy.clampOffset(
            offset = current.offset,
            scale = scale,
            contentBounds = contentBounds,
            viewportRect = viewportRect,
            keepVisiblePx = keepVisiblePx,
        )
        if (scale != current.scale || offset != current.offset) {
            userViewport.value = StarMapViewport(offset = offset, scale = scale)
        }
    }

    // Gesture callbacks are recreated once; rememberUpdatedState keeps them
    // reading the latest camera / bounds / snapshot without restarting pointerInput.
    val currentViewportState by rememberUpdatedState(viewportState)
    val currentContentBounds by rememberUpdatedState(contentBounds)
    val currentViewportRect by rememberUpdatedState(viewportRect)
    val currentKeepVisiblePx by rememberUpdatedState(keepVisiblePx)
    val currentSnapshot by rememberUpdatedState(snapshot)
    val currentStars by rememberUpdatedState(stars)
    val currentDensityPx by rememberUpdatedState(density.density)
    val currentGestureMode by rememberUpdatedState(canvasGestureMode)

    var selectedId by remember { mutableStateOf<String?>(null) }
    var previewStarId by remember { mutableStateOf<String?>(null) }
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
    var dragTarget by remember { mutableStateOf<StarDragTargetOverlay?>(null) }
    var snapConfirmation by remember { mutableStateOf<StarSnapConfirmation?>(null) }
    val snapSequence = remember { longArrayOf(0L) }
    var quickCaptureOpen by remember { mutableStateOf(false) }
    var categoryManagementOpen by remember { mutableStateOf(false) }
    var statusManagementOpen by remember { mutableStateOf(false) }
    var themeSettingsOpen by remember { mutableStateOf(false) }
    var debugBusy by remember { mutableStateOf(false) }
    var debugMessage by remember { mutableStateOf<String?>(null) }
    var blankPress by remember { mutableStateOf<BlankPressState?>(null) }
    var undoBarSize by remember { mutableStateOf(IntSize.Zero) }
    // S9 quiet-playground state. All of these are read only where they matter
    // (canvas draw / ambient overlay / the readout's own composition), so the
    // idle map keeps zero redraws and S8a's camera hot path is untouched.
    val ambientNanos = remember { mutableLongStateOf(0L) }
    val ambientIds = remember { longArrayOf(0L) }
    val meteorGate = remember { longArrayOf(-1L) }
    val meteorRandom = remember { Random(System.nanoTime()) }
    val cameraInteractionTick = remember { mutableLongStateOf(0L) }
    var flingStart by remember { mutableStateOf<StarMapFlingStart?>(null) }
    var meteorFlight by remember { mutableStateOf<StarMapMeteorFlight?>(null) }
    var developFlight by remember { mutableStateOf<StarMapDevelopFlight?>(null) }
    var lastFocusStartWallClock by remember { mutableStateOf<Long?>(null) }

    val divergenceSelection = remember(snapshot, selectedId, motifIds) {
        snapshot.divergenceIdsFor(selectedId, motifIds)
    }
    val selectedBranchIds = divergenceSelection.branchIds
    val peerMotifIds = divergenceSelection.peerMotifIds
    val previewStar = previewStarId?.let { id -> stars.firstOrNull { it.id == id } }
    val previewNode = previewStar?.let { snapshot.byId[it.id] }
    val detailStar = detailStarId?.let { id -> stars.firstOrNull { it.id == id } }
    val detailNode = detailStar?.let { snapshot.byId[it.id] }
    val namingStar = namingStarId?.let { id -> stars.firstOrNull { it.id == id } }
    val deleteStar = deleteStarId?.let { id -> stars.firstOrNull { it.id == id } }
    val outlineRoot = outlineRootId?.let { snapshot.byId[it] }

    LaunchedEffect(snapshot, selectedId, previewStarId, detailStarId) {
        if (selectedId != null && snapshot.byId[selectedId] == null) {
            selectedId = null
            previewStarId = null
            detailStarId = null
        }
        if (previewStarId != null && snapshot.byId[previewStarId] == null) {
            previewStarId = null
        }
        if (detailStarId != null && snapshot.byId[detailStarId] == null) {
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
    BackHandler(
        enabled = !settingsOpen && !exportImportOpen && !explorerOpen && !timelapseOpen &&
            outlineRootId == null && (previewStarId != null || selectedId != null) && detailStarId == null,
    ) {
        previewStarId = null
        selectedId = null
    }

    val fitAllVisible by remember(snapshot.isEmpty, defaultViewport, userViewport) {
        derivedStateOf {
            StarMapViewportPolicy.isFitAllVisible(
                isEmpty = snapshot.isEmpty,
                viewport = userViewport.value ?: defaultViewport,
                defaultViewport = defaultViewport,
            )
        }
    }
    val fitAllAlpha by animateFloatAsState(
        targetValue = if (fitAllVisible) 1f else 0f,
        animationSpec = if (systemMode.motionEnabled) {
            tween(durationMillis = 180)
        } else {
            snap()
        },
        label = "fitAllAlpha",
    )
    val currentCanvasSize by rememberUpdatedState(canvasSize)
    val currentNavBarBottomPx by rememberUpdatedState(navBarBottomPx)
    val currentFitAllVisible by rememberUpdatedState(fitAllAlpha > 0.01f)
    val currentUndoBarSize by rememberUpdatedState(undoBarSize)
    val currentFocusActive by rememberUpdatedState(
        focusState != null && focusState.phase != FocusPhase.IDLE,
    )
    val currentMotionEnabled by rememberUpdatedState(systemMode.motionEnabled)

    // S9 darkroom develop: a star that just landed (new creation / external
    // hand-off / return from focus) fades up from a dim ember instead of
    // hard-cutting in. The overlay draws the locating crosshair around it.
    val startDevelop: (String) -> Unit = { starId ->
        developFlight = StarMapDevelopFlight(starId, System.nanoTime())
    }
    val developCenterWorld = remember(developFlight?.starId, snapshot, density.density) {
        developFlight?.starId?.let { id ->
            snapshot.byId[id]?.let { node ->
                Offset(node.posX * density.density, node.posY * density.density)
            }
        }
    }

    // Blank-area long press: phase 2 completion fires from the overlay frame
    // loop at 880ms; this callback only flips the state and performs haptics.
    val handleBlankPressConfirm: (BlankPressState.Active) -> Unit = { active ->
        if (blankPress === active) {
            // Dial lock-in is a deliberate confirmation, not a pickup tick.
            haptic.performHapticFeedback(StardustHaptics.confirm())
            blankPress = BlankPressState.Confirmed(
                origin = active.origin,
                startedAtMillis = active.startedAtMillis,
                atMillis = active.startedAtMillis + BlankPressGeometry.TOTAL_HOLD_MS,
            )
        }
    }
    // S4 external entry hand-off: wait until the Room flow has the row, then
    // clear the one-shot id. S8a replaces the landing arc with flat geometry.
    LaunchedEffect(pendingLandingStarId, snapshot) {
        val starId = pendingLandingStarId ?: return@LaunchedEffect
        if (snapshot.byId[starId] == null) return@LaunchedEffect
        onPendingLandingConsumed()
        haptic.performHapticFeedback(StardustHaptics.tick())
        startDevelop(starId)
    }

    // S9 fling inertia: only an empty map with a fast long swipe starts it.
    // A frame loop is created only while a fling is active; each frame nudges
    // the same `userViewport` the S8a transform detector writes, so the
    // starfield parallax, vernier ticks and offset readout follow for free.
    LaunchedEffect(flingStart, systemMode.motionEnabled) {
        val start = flingStart ?: return@LaunchedEffect
        if (!currentSnapshot.isEmpty) return@LaunchedEffect
        if (!currentMotionEnabled) return@LaunchedEffect
        var lastNanos = 0L
        var velocity = start.velocityPxPerSec
        var elapsedMs = 0f
        while (true) {
            val now = withFrameNanos { it }
            if (lastNanos == 0L) {
                lastNanos = now
                continue
            }
            val dtMs = ((now - lastNanos) / 1_000_000.0).toFloat()
                .coerceIn(0f, StarMapFling.MAX_FRAME_DT_MS)
            lastNanos = now
            if (dtMs <= 0f) continue
            val step = StarMapFling.step(velocity, dtMs)
            velocity = step.velocity
            elapsedMs += dtMs
            val base = userViewport.value ?: currentViewportState.value
            userViewport.value = StarMapViewportPolicy.transform(
                viewport = base,
                pan = step.delta,
                zoom = 1f,
                centroid = Offset.Zero,
                contentBounds = null,
                viewportRect = currentViewportRect,
                keepVisiblePx = currentKeepVisiblePx,
            )
            cameraInteractionTick.longValue += 1L
            if (!currentSnapshot.isEmpty ||
                currentFocusActive ||
                StarMapFling.shouldStop(velocity, elapsedMs, currentDensityPx)
            ) {
                break
            }
        }
    }

    // S9: when focus returns to the star map, develop the newest star that
    // landed during that focus session (none landed -> nothing to develop).
    val focusActive = focusState != null && focusState.phase != FocusPhase.IDLE
    val focusStartWall = focusState?.active?.startedAtWallClock
    LaunchedEffect(focusActive, focusStartWall) {
        if (focusActive) {
            if (focusStartWall != null) lastFocusStartWallClock = focusStartWall
        } else {
            val since = lastFocusStartWallClock
            lastFocusStartWallClock = null
            if (since != null) {
                val target = StarMapDevelop.pickTarget(
                    createdAtById = stars.map { it.id to it.createdAt },
                    sinceWallClock = since,
                )
                if (target != null) startDevelop(target)
            }
        }
    }

    val undoLabel = when {
        undoDelete != null -> "已删除 ${undoDelete!!.deletedStars.size} 颗星"
        undoPosition != null -> undoPositionLabel
        else -> null
    }

    Box(modifier = modifier.fillMaxSize().stardustSkyBackground(colors)) {
        if (themeSettingsOpen) {
            ThemeSettingsScreen(
                onBack = { themeSettingsOpen = false },
            )
        } else if (statusManagementOpen && statusPreferences != null) {
            StarStatusManagementScreen(
                preferences = statusPreferences,
                onBack = { statusManagementOpen = false },
            )
        } else if (categoryManagementOpen) {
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
                onOpenThemeSettings = { themeSettingsOpen = true },
                onOpenCategories = { categoryManagementOpen = true },
                onOpenStatuses = { statusManagementOpen = true },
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
                                userViewport.value = null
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
                                userViewport.value = null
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
                statusConfig = statusConfig,
                onBack = { explorerOpen = false },
                onOpenStar = { id ->
                    snapshot.nodes.firstOrNull { it.id == id }?.let { node ->
                        userViewport.value = StarMapViewportPolicy.focusOn(
                            node = node,
                            densityPx = density.density,
                            current = currentViewportState.value,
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
                systemMode = systemMode,
                statusConfig = statusConfig,
                onBack = { timelapseOpen = false },
                modifier = Modifier.fillMaxSize(),
            )
        } else if (outlineRootId != null && outlineRoot != null) {
            StarOutlineScreen(
                snapshot = snapshot,
                rootId = outlineRootId!!,
                statusConfig = statusConfig,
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
                        viewport = defaultViewport,
                        viewportState = viewportState,
                        canvasSize = canvasSize,
                        systemMode = systemMode,
                        selectedBranchIds = selectedBranchIds,
                        selectedStarId = selectedId,
                        motifIds = motifIds,
                        statusIcons = statusConfig.icons,
                        statusIconOverrides = statusConfig.starIconOverrides(),
                        showStatusArcs = true,
                        peerMotifIds = peerMotifIds,
                        whisperIds = whisperIds,
                        motherIds = motherIds,
                        draggingId = dragState?.starId,
                        dragWorld = dragState?.currentWorld,
                        dragTarget = dragTarget,
                        snapConfirmation = snapConfirmation,
                        develop = developFlight,
                        ambientNanos = ambientNanos,
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("star-map-canvas")
                            .pointerInput(Unit) {
                                detectTransformGestures { centroid, pan, zoom, _ ->
                                    userViewport.value = StarMapViewportPolicy.transform(
                                        viewport = currentViewportState.value,
                                        pan = pan,
                                        zoom = zoom,
                                        centroid = centroid,
                                        contentBounds = currentContentBounds,
                                        viewportRect = currentViewportRect,
                                        keepVisiblePx = currentKeepVisiblePx,
                                    )
                                    cameraInteractionTick.longValue += 1L
                                }
                            }
                            .pointerInput(Unit) {
                                coroutineScope {
                                    val tapTimeoutMillis = viewConfiguration
                                        .doubleTapTimeoutMillis
                                        .coerceAtLeast(0L)
                                    val tapArbiter = StarTapArbiter(
                                        timeoutMillis = tapTimeoutMillis,
                                        slopPx = viewConfiguration.touchSlop,
                                    )
                                    var pendingTapTimer: Job? = null

                                    fun cancelPendingTapTimer() {
                                        pendingTapTimer?.cancel()
                                        pendingTapTimer = null
                                    }

                                    fun dispatchSingleTap(tap: StarTapArbiter.PendingTap) {
                                        if (tap.hitStarId != null) {
                                            selectedId = tap.hitStarId
                                            previewStarId = tap.hitStarId
                                            detailStarId = null
                                        } else if (
                                            StarCanvasGesturePolicy.clearsSelectionOnBlankSingleTap(
                                                currentGestureMode,
                                            )
                                        ) {
                                            selectedId = null
                                            previewStarId = null
                                            detailStarId = null
                                        }
                                    }

                                    // A clean first UP never opens detail or changes
                                    // selection immediately. Its single action matures
                                    // only if the platform double-tap window expires
                                    // without a second DOWN claiming the pair.
                                    fun schedulePendingTap(tap: StarTapArbiter.PendingTap) {
                                        cancelPendingTapTimer()
                                        pendingTapTimer = launch {
                                            var fired = false
                                            while (!fired) {
                                                val current = tapArbiter.pendingTap
                                                if (current == null || current.token != tap.token) {
                                                    break
                                                }
                                                val remaining = current.upUptimeMillis +
                                                    tapTimeoutMillis - SystemClock.uptimeMillis()
                                                if (remaining > 0L) {
                                                    // Event uptime and Compose's clock share
                                                    // the uptime base; an early wake simply
                                                    // waits the remaining milliseconds.
                                                    delay(remaining)
                                                    continue
                                                }
                                                fired = tapArbiter.onTimeout(
                                                    token = tap.token,
                                                    nowUptimeMillis = SystemClock.uptimeMillis(),
                                                ) != null
                                            }
                                            pendingTapTimer = null
                                            if (fired) dispatchSingleTap(tap)
                                        }
                                    }

                                    // Drift, pan, multi-touch, cancellation, a held-still
                                    // release and drag acquisition all discard both a
                                    // pending single and a second-tap candidate.
                                    fun clearTapState() {
                                        cancelPendingTapTimer()
                                        tapArbiter.reset()
                                    }

                                    // A second DOWN inside the window cancels the first
                                    // single. Only this second gesture's clean UP may
                                    // reset the viewport; a drag never reaches here.
                                    fun settleTap(
                                        hitAtUp: String?,
                                        upPosition: Offset,
                                        upUptimeMillis: Long,
                                    ) {
                                        val pairedFirstHit = tapArbiter.firstTapHitStarId
                                        when (
                                            val outcome = tapArbiter.onTapUp(
                                                hitStarId = hitAtUp,
                                                upPosition = upPosition,
                                                upUptimeMillis = upUptimeMillis,
                                            )
                                        ) {
                                            StarTapArbiter.TapUpResolution.DoubleTap -> {
                                                cancelPendingTapTimer()
                                                val blankPair = pairedFirstHit == null && hitAtUp == null
                                                if (
                                                    StarCanvasGesturePolicy.resetsViewportOnDoubleTap(
                                                        currentGestureMode,
                                                        blankPair,
                                                    )
                                                ) {
                                                    userViewport.value = null
                                                    selectedId = null
                                                    previewStarId = null
                                                    detailStarId = null
                                                } else {
                                                    val starId =
                                                        StarCanvasGesturePolicy.selectsStarOnDoubleTap(
                                                            currentGestureMode,
                                                            hitAtUp,
                                                        )
                                                    if (starId != null) {
                                                        selectedId = starId
                                                        previewStarId = starId
                                                        detailStarId = null
                                                    }
                                                }
                                            }
                                            is StarTapArbiter.TapUpResolution.PendingSingle -> {
                                                schedulePendingTap(outcome.tap)
                                            }
                                        }
                                    }

                                    fun clearDragUi() {
                                        dragState = null
                                        dragTarget = null
                                    }

                                // Persist only after release. Until then the Room
                                // snapshot and every unrelated node stay untouched.
                                fun finishDrop(
                                    finished: StarDragState,
                                    resolution: StarDragPolicy.SnapResolution,
                                    node: StarRenderNode,
                                    versionAtStart: Int,
                                    densityAtStart: Float,
                                ) {
                                    clearDragUi()
                                    val outcome = StarDragPolicy.dropOutcome(finished.moved, resolution)
                                    when (outcome) {
                                        StarDragPolicy.DropOutcome.Cancel -> return
                                        StarDragPolicy.DropOutcome.Reject -> {
                                            haptic.performHapticFeedback(StardustHaptics.reject())
                                            return
                                        }
                                        StarDragPolicy.DropOutcome.Move,
                                        StarDragPolicy.DropOutcome.Attach -> Unit
                                    }
                                    val anchor = (resolution as? StarDragPolicy.SnapResolution.Valid)?.anchor
                                    if (outcome == StarDragPolicy.DropOutcome.Attach && anchor == null) return
                                    val previousParentId = node.parentId
                                    val previousPosX = node.posX.toDouble()
                                    val previousPosY = node.posY.toDouble()
                                    val wasManual = node.isManualPos
                                    val dropPosX = (finished.currentWorld.x / densityAtStart).toDouble()
                                    val dropPosY = (finished.currentWorld.y / densityAtStart).toDouble()
                                    scope.launch {
                                        val saved = try {
                                            when (outcome) {
                                                // Blank-space release is a pure
                                                // move: the parent link survives.
                                                StarDragPolicy.DropOutcome.Move ->
                                                    starRepository.setPosition(
                                                        id = finished.starId,
                                                        posX = dropPosX,
                                                        posY = dropPosY,
                                                        isManualPos = true,
                                                        now = clock.nowMillis(),
                                                    )
                                                // Dropping onto a star changes only
                                                // the parent. The lifted glyph no
                                                // longer writes manual coordinates.
                                                StarDragPolicy.DropOutcome.Attach ->
                                                    starRepository.moveStar(
                                                        id = finished.starId,
                                                        newParentId = anchor?.id ?: previousParentId,
                                                        now = clock.nowMillis(),
                                                        expectedVersion = versionAtStart,
                                                    )
                                            }
                                        } catch (_: StardustDataException) {
                                            null
                                        }
                                        if (saved == null) {
                                            // Stale version or a vanished star:
                                            // no local echo was painted, so only
                                            // the light reject signal is needed.
                                            haptic.performHapticFeedback(StardustHaptics.reject())
                                        } else {
                                            undoDelete = null
                                            undoPosition = StarPositionUndo(
                                                starId = finished.starId,
                                                previousPosX = previousPosX,
                                                previousPosY = previousPosY,
                                                wasManual = wasManual,
                                                previousParentId = previousParentId,
                                                restoreParent = outcome == StarDragPolicy.DropOutcome.Attach,
                                            )
                                            undoPositionLabel = if (outcome == StarDragPolicy.DropOutcome.Attach) {
                                                "已挂载星点"
                                            } else {
                                                "已移动星点"
                                            }
                                            if (outcome == StarDragPolicy.DropOutcome.Attach && anchor != null) {
                                                snapSequence[0] += 1L
                                                snapConfirmation = StarSnapConfirmation(
                                                    world = anchor.world,
                                                    radiusPx = StarDragPolicy.snapRadiusPx(
                                                        anchor = anchor,
                                                        active = false,
                                                        densityPx = densityAtStart,
                                                    ),
                                                    token = snapSequence[0],
                                                )
                                            }
                                            haptic.performHapticFeedback(StardustHaptics.confirm())
                                        }
                                    }
                                }

                                awaitEachGesture {
                                    val down = awaitFirstDown(requireUnconsumed = false)
                                    if (currentEvent.changes.count { it.pressed } != 1) {
                                        clearTapState()
                                        return@awaitEachGesture
                                    }
                                    // A second DOWN inside the double-tap window
                                    // claims the pending single before any dwell or
                                    // detail work. Too-late or too-far DOWNs flush the
                                    // earlier tap once and start this gesture fresh.
                                    val downResolution = tapArbiter.onDown(
                                        position = down.position,
                                        uptimeMillis = down.uptimeMillis,
                                    )
                                    cancelPendingTapTimer()
                                    if (
                                        downResolution is
                                        StarTapArbiter.DownResolution.PreviousSingle
                                    ) {
                                        dispatchSingleTap(downResolution.tap)
                                    }
                                    val origin = down.position
                                    val densityAtStart = currentDensityPx
                                    val viewportAtStart = currentViewportState.value
                                    val snapshotAtStart = currentSnapshot
                                    val hit = snapshotAtStart.hitTestStar(
                                        screenPoint = origin,
                                        viewport = viewportAtStart,
                                        densityPx = densityAtStart,
                                    )
                                    val node = hit?.let { snapshotAtStart.byId[it] }
                                    val versionAtStart = node?.let { candidate ->
                                        currentStars.firstOrNull { it.id == candidate.id }?.version
                                    }

                                    // Single arbitration: a tap, a double tap, or a
                                    // held lift is resolved here. The transform detector
                                    // may already have consumed `down` on Main, so dwell
                                    // deliberately ignores `isConsumed` while still down.
                                    var acquired = false
                                    var lastChange = down
                                    var heldUntil = down.uptimeMillis
                                    while (!acquired) {
                                        val held = (heldUntil - down.uptimeMillis).coerceAtLeast(0L)
                                        val remaining = StarDragPolicy.DWELL_MS - held
                                        if (remaining <= 0L) {
                                            acquired = StarDragPolicy.withinDwellDrift(
                                                start = origin,
                                                current = lastChange.position,
                                                densityPx = densityAtStart,
                                            ) && StarDragPolicy.dwellSatisfied(
                                                heldMillis = held,
                                                start = origin,
                                                current = lastChange.position,
                                                densityPx = densityAtStart,
                                            )
                                            break
                                        }
                                        val event = withTimeoutOrNull(remaining) { awaitPointerEvent() }
                                        if (event == null) {
                                            // Nothing moved: the timeout itself is the
                                            // elapsed-time source. `currentEvent` is
                                            // still the consumed down event, which must
                                            // not veto a motionless hold.
                                            if (currentEvent.changes.count { it.pressed } != 1) {
                                                clearTapState()
                                                return@awaitEachGesture
                                            }
                                            val stillDown = currentEvent.changes.firstOrNull {
                                                it.id == down.id
                                            }
                                            if (stillDown == null || !stillDown.pressed) {
                                                clearTapState()
                                                return@awaitEachGesture
                                            }
                                            if (!StarDragPolicy.withinDwellDrift(
                                                    start = origin,
                                                    current = stillDown.position,
                                                    densityPx = densityAtStart,
                                                )
                                            ) {
                                                clearTapState()
                                                return@awaitEachGesture
                                            }
                                            lastChange = stillDown
                                            heldUntil = SystemClock.uptimeMillis()
                                            acquired = StarDragPolicy.dwellSatisfied(
                                                heldMillis = heldUntil - down.uptimeMillis,
                                                start = origin,
                                                current = stillDown.position,
                                                densityPx = densityAtStart,
                                            )
                                            continue
                                        }
                                        if (event.changes.any { it.id != down.id && it.pressed }) {
                                            clearTapState()
                                            return@awaitEachGesture
                                        }
                                        val change = event.changes.firstOrNull { it.id == down.id }
                                        if (change == null) {
                                            clearTapState()
                                            return@awaitEachGesture
                                        }
                                        lastChange = change
                                        if (!change.pressed) {
                                            // A lift before the dwell deadline is only
                                            // a tap candidate if it never drifted and
                                            // was not cancelled or already consumed.
                                            val platformEvent = event.motionEvent
                                            val cancelled = change.isConsumed ||
                                                StarDragPolicy.isCancelEvent(
                                                    hasPlatformEvent = platformEvent != null,
                                                    actionMasked = platformEvent?.actionMasked,
                                                )
                                            val withinDrift = StarDragPolicy.withinDwellDrift(
                                                start = origin,
                                                current = change.position,
                                                densityPx = densityAtStart,
                                            )
                                            val heldOnLift = StarDragPolicy.dwellSatisfied(
                                                heldMillis = (change.uptimeMillis - down.uptimeMillis)
                                                    .coerceAtLeast(0L),
                                                start = origin,
                                                current = change.position,
                                                densityPx = densityAtStart,
                                            )
                                            if (!cancelled && withinDrift && !heldOnLift) {
                                                val hitAtUp = snapshotAtStart.hitTestStar(
                                                    screenPoint = change.position,
                                                    viewport = viewportAtStart,
                                                    densityPx = densityAtStart,
                                                )
                                                settleTap(
                                                    hitAtUp = hitAtUp,
                                                    upPosition = change.position,
                                                    upUptimeMillis = change.uptimeMillis,
                                                )
                                                change.consume()
                                            } else {
                                                // If the UP arrived right at/after DWELL_MS
                                                // before the timeout woke up, resolve it as
                                                // a stationary long-press (open edit card)
                                                // when clean and on a star.
                                                clearTapState()
                                                if (heldOnLift) {
                                                    if (node != null && withinDrift &&
                                                        StarDragPolicy.resolveHeldReleaseOutcome(
                                                            moved = false,
                                                            cancelled = cancelled,
                                                            resolution = StarDragPolicy.SnapResolution.None,
                                                        ) == StarDragPolicy.HeldReleaseOutcome.OpenEdit
                                                    ) {
                                                        selectedId = node.id
                                                        previewStarId = null
                                                        detailStarId = node.id
                                                        haptic.performHapticFeedback(StardustHaptics.tick())
                                                    }
                                                    change.consume()
                                                }
                                            }
                                            return@awaitEachGesture
                                        }
                                        if (change.isConsumed) {
                                            clearTapState()
                                            return@awaitEachGesture
                                        }
                                        // Crossing 6dp before 350ms yields to pan,
                                        // even if the finger later comes back.
                                        if (!StarDragPolicy.withinDwellDrift(
                                                start = origin,
                                                current = change.position,
                                                densityPx = densityAtStart,
                                            )
                                        ) {
                                            clearTapState()
                                            return@awaitEachGesture
                                        }
                                        heldUntil = change.uptimeMillis
                                        if (StarDragPolicy.dwellSatisfied(
                                                heldMillis = heldUntil - down.uptimeMillis,
                                                start = origin,
                                                current = change.position,
                                                densityPx = densityAtStart,
                                            )
                                        ) {
                                            acquired = true
                                        }
                                    }
                                    if (!acquired || node == null || versionAtStart == null) {
                                        clearTapState()
                                        return@awaitEachGesture
                                    }
                                    // The gesture is now a held drag-ready lift;
                                    // dismiss any pending tap or preview card so
                                    // dragging and editing never overlap.
                                    clearTapState()
                                    previewStarId = null

                                    val startWorld = Offset(
                                        node.posX * densityAtStart,
                                        node.posY * densityAtStart,
                                    )
                                    // One small O(n) capture per successful hold. No
                                    // snapshot rebuild, relayout, or per-frame
                                    // allocation of these maps while the finger moves.
                                    val anchors = snapshotAtStart.nodes.map { candidate ->
                                        StarDragPolicy.SnapAnchor(
                                            id = candidate.id,
                                            world = Offset(
                                                candidate.posX * densityAtStart,
                                                candidate.posY * densityAtStart,
                                            ),
                                            effectiveRadiusDp = candidate.effectiveRadiusDp,
                                        )
                                    }
                                    val descendantIds = StarDragPolicy.descendantIdsOf(
                                        rootId = node.id,
                                        parentById = snapshotAtStart.nodes.associate { it.id to it.parentId },
                                    )

                                    var accumulated = Offset.Zero
                                    var currentWorld = startWorld
                                    var moved = false
                                    var lastScreen = lastChange.position
                                    var resolution: StarDragPolicy.SnapResolution =
                                        StarDragPolicy.SnapResolution.None
                                    clearDragUi()
                                    dragState = StarDragState(node.id, currentWorld, false)
                                    haptic.performHapticFeedback(StardustHaptics.tick())
                                    try {
                                        while (true) {
                                            val event = awaitPointerEvent()
                                            val change = event.changes.firstOrNull { it.id == down.id }
                                            if (change == null ||
                                                event.changes.any { it.id != down.id && it.pressed }
                                            ) {
                                                clearTapState()
                                                clearDragUi()
                                                return@awaitEachGesture
                                            }
                                            if (!change.pressed) {
                                                // A platform ACTION_CANCEL or a
                                                // Compose synthetic reset (no
                                                // MotionEvent) must never commit.
                                                val platformEvent = event.motionEvent
                                                val cancelled = change.isConsumed ||
                                                    StarDragPolicy.isCancelEvent(
                                                        hasPlatformEvent = platformEvent != null,
                                                        actionMasked = platformEvent?.actionMasked,
                                                    )
                                                if (cancelled) {
                                                    clearDragUi()
                                                } else {
                                                    when (
                                                        StarDragPolicy.resolveHeldReleaseOutcome(
                                                            moved = moved,
                                                            cancelled = false,
                                                            resolution = resolution,
                                                        )
                                                    ) {
                                                        StarDragPolicy.HeldReleaseOutcome.Discard -> clearDragUi()
                                                        StarDragPolicy.HeldReleaseOutcome.OpenEdit -> {
                                                            clearDragUi()
                                                            selectedId = node.id
                                                            previewStarId = null
                                                            detailStarId = node.id
                                                            haptic.performHapticFeedback(StardustHaptics.tick())
                                                        }
                                                        is StarDragPolicy.HeldReleaseOutcome.Drop -> finishDrop(
                                                            finished = StarDragState(
                                                                starId = node.id,
                                                                currentWorld = currentWorld,
                                                                moved = moved,
                                                            ),
                                                            resolution = resolution,
                                                            node = node,
                                                            versionAtStart = versionAtStart,
                                                            densityAtStart = densityAtStart,
                                                        )
                                                    }
                                                }
                                                // The single gesture arbiter owns this
                                                // up: consuming it prevents any later
                                                // observer from turning drop into tap.
                                                change.consume()
                                                return@awaitEachGesture
                                            }
                                            if (change.isConsumed) {
                                                clearTapState()
                                                clearDragUi()
                                                return@awaitEachGesture
                                            }
                                            val screenDelta = change.position - lastScreen
                                            lastScreen = change.position
                                            accumulated += StarMapViewportPolicy.dragWorldDelta(
                                                screenDelta = screenDelta,
                                                scale = currentViewportState.value.scale,
                                            )
                                            currentWorld = startWorld + accumulated
                                            moved = StarDragPolicy.hasMoved(
                                                worldDistancePx = (currentWorld - startWorld).getDistance(),
                                                densityPx = densityAtStart,
                                                viewportScale = currentViewportState.value.scale,
                                            )
                                            if (moved) {
                                                resolution = StarDragPolicy.resolveTarget(
                                                    draggedId = node.id,
                                                    draggedWorld = currentWorld,
                                                    anchors = anchors,
                                                    descendantIds = descendantIds,
                                                    activeTargetId = StarDragPolicy.targetId(resolution),
                                                    densityPx = densityAtStart,
                                                )
                                                dragTarget = when (val resolved = resolution) {
                                                    StarDragPolicy.SnapResolution.None -> null
                                                    is StarDragPolicy.SnapResolution.Valid -> {
                                                        StarDragTargetOverlay(
                                                            targetId = resolved.anchor.id,
                                                            world = resolved.anchor.world,
                                                            radiusPx = StarDragPolicy.snapRadiusPx(
                                                                anchor = resolved.anchor,
                                                                active = false,
                                                                densityPx = densityAtStart,
                                                            ),
                                                            valid = true,
                                                        )
                                                    }
                                                    is StarDragPolicy.SnapResolution.Invalid -> {
                                                        StarDragTargetOverlay(
                                                            targetId = resolved.anchor.id,
                                                            world = resolved.anchor.world,
                                                            radiusPx = StarDragPolicy.snapRadiusPx(
                                                                anchor = resolved.anchor,
                                                                active = false,
                                                                densityPx = densityAtStart,
                                                            ),
                                                            valid = false,
                                                        )
                                                    }
                                                }
                                            } else {
                                                resolution = StarDragPolicy.SnapResolution.None
                                                dragTarget = null
                                            }
                                            dragState = StarDragState(
                                                starId = node.id,
                                                currentWorld = currentWorld,
                                                moved = moved,
                                            )
                                            change.consume()
                                        }
                                    } finally {
                                        if (dragState?.starId == node.id) clearDragUi()
                                    }
                                }
                                }
                            }
                            .pointerInput(Unit) {
                                // Passive observer on the same node as the S8a
                                // gestures: never consumes, never blocks pan /
                                // zoom / star drag. It only drives the blank-area
                                // ripple + dial overlay.
                                awaitPointerEventScope {
                                    while (true) {
                                        val first = awaitPointerEvent()
                                        val down = first.changes.firstOrNull {
                                            it.pressed && !it.previousPressed
                                        } ?: continue
                                        // Multi-touch never starts a press; let the
                                        // transform detector own pinch/zoom.
                                        if (first.changes.count { it.pressed } != 1) {
                                            drainUntilAllUp(first)
                                            continue
                                        }
                                        val origin = down.position
                                        val startTime = down.uptimeMillis
                                        val hitStar = currentSnapshot.hitTestStar(
                                            screenPoint = origin,
                                            viewport = currentViewportState.value,
                                            densityPx = currentDensityPx,
                                        )
                                        val blankArea = BlankPressHitTest.isBlankArea(
                                            point = origin,
                                            canvasSize = currentCanvasSize,
                                            densityPx = currentDensityPx,
                                            navBarBottomPx = currentNavBarBottomPx,
                                            fitAllVisible = currentFitAllVisible,
                                            undoBarSize = currentUndoBarSize,
                                        )
                                        if (hitStar != null || !blankArea) {
                                            drainUntilAllUp(first)
                                            continue
                                        }
                                        val active = BlankPressState.Active(
                                            origin = origin,
                                            startedAtMillis = startTime,
                                        )
                                        blankPress = active
                                        var event = first
                                        try {
                                            while (true) {
                                                event = awaitPointerEvent()
                                                if (blankPress !== active) {
                                                    // Confirmed by the overlay or
                                                    // replaced; stop owning it.
                                                    drainUntilAllUp(event)
                                                    break
                                                }
                                                val pressedCount = event.changes.count { it.pressed }
                                                val change = event.changes.firstOrNull {
                                                    it.id == down.id
                                                }
                                                val eventTime = event.changes
                                                    .maxOfOrNull { it.uptimeMillis }
                                                    ?: startTime
                                                if (pressedCount > 1) {
                                                    blankPress = blankPressCancelled(
                                                        active,
                                                        eventTime,
                                                    )
                                                    drainUntilAllUp(event)
                                                    break
                                                }
                                                if (change == null || !change.pressed) {
                                                    blankPress = blankPressOnUp(
                                                        active,
                                                        eventTime,
                                                    )
                                                    if (pressedCount > 0) {
                                                        drainUntilAllUp(event)
                                                    }
                                                    break
                                                }
                                                val movedBeyondSlop =
                                                    (change.position - origin).getDistance() >
                                                        viewConfiguration.touchSlop
                                                // Do not key off `isConsumed`: the S8a
                                                // drag-after-long-press detector consumes
                                                // every move after 500ms even on blank
                                                // space, which would abort the 880ms dial.
                                                // Real moves are caught by touchSlop and
                                                // pinch/pan by the multi-pointer check.
                                                if (movedBeyondSlop) {
                                                    // Real move: cancel immediately
                                                    // (phase 1) / fade 120ms (phase 2).
                                                    blankPress = blankPressCancelled(
                                                        active,
                                                        eventTime,
                                                    )
                                                    drainUntilAllUp(event)
                                                    break
                                                }
                                            }
                                        } finally {
                                            if (blankPress === active) blankPress = null
                                        }
                                    }
                                }
                            }
                            .pointerInput(Unit) {
                                // S9 passive fling tracker on the Initial pass:
                                // never consumes, so S8a pan / zoom / star drag
                                // and the blank-press observer keep ownership.
                                awaitEachGesture {
                                    val down = awaitFirstDown(
                                        requireUnconsumed = false,
                                        pass = PointerEventPass.Initial,
                                    )
                                    flingStart = null
                                    val tracker = StarMapFlingTracker(
                                        pointerId = down.id.value,
                                        downTimeMillis = down.uptimeMillis,
                                        downPosition = down.position,
                                    )
                                    var multiTouch = false
                                    while (true) {
                                        val event = awaitPointerEvent(PointerEventPass.Initial)
                                        if (event.changes.count { it.pressed } > 1) {
                                            multiTouch = true
                                        }
                                        val primary = event.changes.firstOrNull { it.id == down.id }
                                        if (primary != null && primary.pressed) {
                                            tracker.onSample(primary.uptimeMillis, primary.position)
                                        }
                                        if (event.changes.none { it.pressed }) break
                                    }
                                    if (multiTouch || !currentSnapshot.isEmpty || !currentMotionEnabled) {
                                        return@awaitEachGesture
                                    }
                                    val velocity = tracker.velocityPxPerSecond()
                                    val travel = tracker.travelPx
                                    if (!StarMapFling.shouldStart(
                                            speedPxPerSec = velocity.getDistance(),
                                            travelPx = travel,
                                            densityPx = currentDensityPx,
                                        )
                                    ) {
                                        return@awaitEachGesture
                                    }
                                    ambientIds[0] += 1L
                                    flingStart = StarMapFlingStart(ambientIds[0], velocity)
                                    if (currentCanvasSize.width <= 0 ||
                                        currentCanvasSize.height <= 0
                                    ) {
                                        return@awaitEachGesture
                                    }
                                    val nowUptime = SystemClock.uptimeMillis()
                                    val lastLaunch = meteorGate[0].takeIf { it >= 0L }
                                    if (StarMapMeteor.shouldLaunch(
                                            isEmpty = true,
                                            speedPxPerSec = velocity.getDistance(),
                                            travelPx = travel,
                                            densityPx = currentDensityPx,
                                            nowMillis = nowUptime,
                                            lastLaunchMillis = lastLaunch,
                                            roll = meteorRandom.nextFloat(),
                                        )
                                    ) {
                                        meteorGate[0] = nowUptime
                                        ambientIds[0] += 1L
                                        meteorFlight = StarMapMeteor.flight(
                                            random = meteorRandom,
                                            swipeVelocity = velocity,
                                            canvasSize = Size(
                                                currentCanvasSize.width.toFloat(),
                                                currentCanvasSize.height.toFloat(),
                                            ),
                                            densityPx = currentDensityPx,
                                            startedAtNanos = System.nanoTime(),
                                            id = ambientIds[0],
                                        )
                                    }
                                }
                            },
                    )

                    StarMapAmbientOverlay(
                        viewportState = viewportState,
                        meteor = meteorFlight,
                        develop = developFlight,
                        developCenterWorld = developCenterWorld,
                        ambientNanos = ambientNanos,
                        onMeteorFinished = { finished ->
                            if (meteorFlight === finished) meteorFlight = null
                        },
                        onDevelopFinished = { finished ->
                            if (developFlight === finished) developFlight = null
                        },
                        motionEnabled = systemMode.motionEnabled,
                        modifier = Modifier.fillMaxSize(),
                    )

                    StarMapBlankPressOverlay(
                        press = blankPress,
                        onConfirm = handleBlankPressConfirm,
                        onFocus = onFocus,
                        onFinished = { blankPress = null },
                        motionEnabled = systemMode.motionEnabled &&
                            touchEffectMode == TouchEffectMode.SUBTLE,
                    )

                    StarMapCameraReadout(
                        viewportState = viewportState,
                        interactionTick = cameraInteractionTick,
                        motionEnabled = systemMode.motionEnabled,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            // Sit just below the top RA label row so the real
                            // camera offset never collides with 00h/06h/...
                            .padding(top = 34.dp, end = 14.dp),
                    )

                    if (snapshot.isEmpty) {
                        StardustEmptyHint(
                            modifier = Modifier
                                .align(Alignment.Center)
                                .padding(bottom = 36.dp),
                            drawableRes = EmptyReticleResources.drawableRes(
                                emptyReticleStyle,
                            ),
                        )
                    }

                    // Fit All stays hidden at the default camera and fades in on
                    // the lower right only after a pan/zoom deviation. Same 56dp
                    // centre line above the nav bar as the 72dp reticle "+"
                    // (28+28 = 20+36 = 56dp).
                    if (fitAllAlpha > 0.01f) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .navigationBarsPadding()
                                .padding(end = 20.dp, bottom = 28.dp)
                                .size(56.dp)
                                .graphicsLayer { alpha = fitAllAlpha }
                                .border(
                                    width = stardustHairline(),
                                    color = colors.hairlineStrong,
                                    shape = CircleShape,
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            StardustIconButton(
                                icon = StardustIcons.FitAll,
                                contentDescription = "回正并适应全部星点",
                                onClick = { userViewport.value = null },
                                tint = colors.textPrimary,
                            )
                        }
                    }

                    StardustGlassAddButton(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .navigationBarsPadding()
                            .padding(bottom = 20.dp),
                        animatorEnabled = systemMode.motionEnabled,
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
                                        val now = clock.nowMillis()
                                        val restoredTask = if (pendingPosition.restoreParent) {
                                            try {
                                                // An attach only changed the parent,
                                                // so undo is also parent-only. A
                                                // vanished old parent rejects cleanly
                                                // instead of stamping new coordinates.
                                                starRepository.moveStar(
                                                    id = pendingPosition.starId,
                                                    newParentId = pendingPosition.previousParentId,
                                                    now = now,
                                                ) != null
                                            } catch (_: StardustDataException) {
                                                false
                                            }
                                        } else {
                                            starRepository.setPosition(
                                                id = pendingPosition.starId,
                                                posX = pendingPosition.previousPosX,
                                                posY = pendingPosition.previousPosY,
                                                isManualPos = pendingPosition.wasManual,
                                                now = now,
                                            ) != null
                                        }
                                        if (!restoredTask) {
                                            haptic.performHapticFeedback(StardustHaptics.reject())
                                        }
                                    }
                                }
                            },
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .navigationBarsPadding()
                                .padding(bottom = 108.dp)
                                .onSizeChanged { undoBarSize = it },
                        )
                    }
                }
            }

            if (previewStar != null && previewNode != null &&
                detailStarId == null && dragState == null
            ) {
                StarPreviewCard(
                    node = previewNode,
                    content = previewStar.content,
                    statusConfig = statusConfig,
                    isMotif = previewStar.id in motifIds,
                    isMother = previewStar.id in motherIds,
                    onDismiss = {
                        previewStarId = null
                        selectedId = null
                    },
                    onEdit = {
                        previewStarId = null
                        detailStarId = previewStar.id
                    },
                    motionEnabled = systemMode.motionEnabled,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp)
                        .padding(bottom = 108.dp),
                )
            }

            if (detailStar != null && detailNode != null) {
                StarDetailDialog(
                    star = detailStar,
                    node = detailNode,
                    snapshot = snapshot,
                    categories = categories,
                    statusConfig = statusConfig,
                    motifIds = motifIds,
                    onToggleMotif = motifPreferences?.let { prefs -> { id -> prefs.toggle(id) } },
                    motherIds = motherIds,
                    whisperIds = whisperIds,
                    onSetRoles = rolePreferences?.let { prefs -> { id, mother, whisper -> prefs.setRoles(id, mother, whisper) } },
                    onSelectStar = { nextId ->
                        selectedId = nextId
                        previewStarId = null
                        detailStarId = nextId
                    },
                    onSelectCustomStatus = statusPreferences?.let { prefs ->
                        { starId, customId -> prefs.assignCustomStatus(starId, customId) }
                    },
                    starRepository = starRepository,
                    clock = clock,
                    motionEnabled = systemMode.motionEnabled,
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
                        haptic.performHapticFeedback(StardustHaptics.tick())
                    },
                )
            }

            if (namingStar != null) {
                StarNamingDialog(
                    star = namingStar,
                    motionEnabled = systemMode.motionEnabled,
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
                                rolePreferences?.onStarsDeleted(undo.deletedStars.map { it.id })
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
                    statusConfig = statusConfig,
                    rolePreferences = rolePreferences,
                    defaultCategoryId = quickCaptureDefaultCategoryId,
                    motionEnabled = systemMode.motionEnabled,
                    onDismiss = { quickCaptureOpen = false },
                    onSaved = { star ->
                        quickCaptureOpen = false
                        undoDelete = null
                        undoPosition = null
                        // Don't preselect from the pre-insert snapshot: the
                        // selection guard runs before the new row arrives.
                        // The haptic tick and the new flat star are the feedback.
                        selectedId = null
                        detailStarId = null
                        focusController?.registerStarCreated()
                        startDevelop(star.id)
                        haptic.performHapticFeedback(StardustHaptics.tick())
                    },
                )
            }

            if (focusController != null && focusState != null && focusState.phase != FocusPhase.IDLE) {
                FocusHost(
                    controller = focusController,
                    state = focusState,
                    snapshot = snapshot,
                    categories = categories,
                    systemMode = systemMode,
                    stars = stars,
                    starRepository = starRepository,
                    categoryRepository = categoryRepository,
                    clock = clock,
                    statusConfig = statusConfig,
                    motifIds = motifIds,
                    rolePreferences = rolePreferences,
                    motherIds = motherIds,
                    whisperIds = whisperIds,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }
}

/** Drains pointer events (without consuming) until every pointer is up. */
private suspend fun AwaitPointerEventScope.drainUntilAllUp(first: PointerEvent) {
    var event = first
    while (event.changes.any { it.pressed }) {
        event = awaitPointerEvent()
    }
}
