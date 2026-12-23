package com.stardust.app.ui.starmap

import android.content.Context
import android.os.PowerManager
import android.provider.Settings
import android.util.Log
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.border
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.stardust.app.AppContainer
import com.stardust.app.data.local.entity.CategoryEntity
import com.stardust.app.data.local.entity.StarEntity
import com.stardust.app.ui.components.StardustAddStarButton
import com.stardust.app.ui.components.StardustEmptyHint
import com.stardust.app.ui.components.StardustIconButton
import com.stardust.app.ui.components.StardustTopBar
import com.stardust.app.ui.components.stardustSkyBackground
import com.stardust.app.ui.icons.StardustIcons
import com.stardust.app.ui.theme.StardustTheme
import com.stardust.app.ui.theme.stardustHairline
import kotlinx.coroutines.delay

private const val TAG = "StardustStarMap"

/**
 * L0 star-map route (S2a): connects the Room flows, the 30-day dimming clock
 * and the manual [AppContainer] to the pure render / camera layers.
 *
 * [applyDimming] is the reserved bypass for Slice 6 replay: passing `false`
 * makes the snapshot ignore old-fragment dimming without changing timestamps.
 */
@Composable
fun StarMapRoute(
    container: AppContainer,
    modifier: Modifier = Modifier,
    applyDimming: Boolean = true,
    onAddStarClick: () -> Unit = {},
) {
    val stars: List<StarEntity> by container.starRepository.observeAll()
        .collectAsStateWithLifecycle(initialValue = emptyList())
    val categories: List<CategoryEntity> by container.categoryRepository.observeAll()
        .collectAsStateWithLifecycle(initialValue = emptyList())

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
        StarMapScreen(
            snapshot = snapshot,
            categories = categories,
            motionTimeNanos = rememberStarMapMotionTicks(motionEnabled),
            motionEnabled = motionEnabled,
            onAddStarClick = onAddStarClick,
            modifier = modifier,
        )
    }
}

/**
 * Drives the ambient motion clock (RAW breathing, INCUBATING orbit, dust) at
 * display refresh rate only while the device allows animations; otherwise the
 * map freezes at time 0 and stays a static, low-power drawing.
 */
@Composable
private fun rememberStarMapMotionTicks(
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
 * the centred "+" placeholder and the context-only Fit All button.
 */
@Composable
internal fun StarMapScreen(
    snapshot: StarRenderSnapshot,
    categories: List<CategoryEntity>,
    motionTimeNanos: androidx.compose.runtime.State<Long>,
    motionEnabled: Boolean,
    modifier: Modifier = Modifier,
    onAddStarClick: () -> Unit = {},
) {
    val colors = StardustTheme.colors
    val density = LocalDensity.current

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
    // deleted in S2b), re-apply the 48dp visibility guard so the camera cannot
    // be left staring at empty space.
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
    // reading the latest camera / bounds without restarting pointerInput.
    val currentViewport by rememberUpdatedState(viewport)
    val currentContentBounds by rememberUpdatedState(contentBounds)
    val currentViewportRect by rememberUpdatedState(viewportRect)
    val currentKeepVisiblePx by rememberUpdatedState(keepVisiblePx)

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

    Box(modifier = modifier.fillMaxSize().stardustSkyBackground(colors)) {
        Column(modifier = Modifier.fillMaxSize()) {
            StardustTopBar(totalCount = snapshot.totalCount)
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
                                onDoubleTap = {
                                    userViewport = null
                                },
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

                // Fit All stays hidden at the default camera and fades in on the
                // lower right only after a pan/zoom deviation. Same 18dp bottom
                // padding as the "+" so both centres share one horizontal line.
                if (fitAllAlpha > 0.01f) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .navigationBarsPadding()
                            .padding(end = 20.dp, bottom = 18.dp)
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
                            onClick = {
                                userViewport = null
                            },
                            tint = colors.textSecondary,
                        )
                    }
                }

                StardustAddStarButton(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(bottom = 18.dp),
                    onClick = onAddStarClick,
                )
            }
        }
    }
}
