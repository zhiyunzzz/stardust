package com.stardust.app.ui.timelapse

import android.content.Context
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.stardust.app.data.local.entity.CategoryEntity
import com.stardust.app.data.local.entity.StarEntity
import com.stardust.app.ui.components.StardustIconButton
import com.stardust.app.ui.components.stardustSkyBackground
import com.stardust.app.ui.icons.StardustIcons
import com.stardust.app.ui.starmap.ActionButton
import com.stardust.app.ui.starmap.ChoiceChip
import com.stardust.app.ui.starmap.InlineNote
import com.stardust.app.ui.starmap.SheetCard
import com.stardust.app.ui.starmap.StarMapBackdrop
import com.stardust.app.ui.starmap.StarMapCanvas
import com.stardust.app.ui.starmap.StarMapViewportPolicy
import com.stardust.app.ui.starmap.rememberStarMapMotionTicks
import com.stardust.app.ui.theme.StardustTheme
import com.stardust.app.ui.theme.StardustType
import com.stardust.app.ui.theme.stardustHairline
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

/** Base replay duration: one real timeline sweep finishes in twelve seconds at 1x. */
const val STAR_REPLAY_BASE_MILLIS: Long = 12_000L

private val ReplaySpeeds = listOf(0.5f to "0.5×", 1f to "1×", 2f to "2×")
private val ReplayTimeFormatter: DateTimeFormatter =
    DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss").withZone(ZoneId.systemDefault())

/**
 * Star-track replay: reconstructs the real growth of the star tree at a
 * movable time cursor. Replay snapshots always ignore the 30-day dimming.
 * Playback is gated by the device's reduced-motion / power-save policy; when
 * frozen the slider still works so the history remains inspectable.
 */
@Composable
fun StarTimelapseScreen(
    stars: List<StarEntity>,
    categories: List<CategoryEntity>,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = StardustTheme.colors
    val icons = StardustIcons
    val context = LocalContext.current
    val density = LocalDensity.current
    val densityPx = density.density
    val navBarBottomPx = WindowInsets.navigationBars.getBottom(density).toFloat()
    var motionEnabled by remember { mutableStateOf(isReplayMotionEnabled(context)) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        motionEnabled = isReplayMotionEnabled(context)
    }

    val range = remember(stars) { StarReplayPolicy.rangeOf(stars) }
    var progress by remember(range) { mutableFloatStateOf(0f) }
    var isPlaying by remember(range) { mutableStateOf(range != null && motionEnabled) }
    var speed by remember { mutableFloatStateOf(1f) }
    LaunchedEffect(motionEnabled) {
        if (!motionEnabled) isPlaying = false
    }

    val atMillis = range?.let { StarReplayPolicy.timeAt(progress, it) }
    val currentSnapshot = remember(stars, atMillis) {
        atMillis?.let { StarReplayPolicy.snapshotAt(stars, it) }
    }
    val finalSnapshot = remember(stars, range) {
        range?.let { StarReplayPolicy.snapshotAt(stars, it.endMillis) }
    }
    val motionTimeNanos = rememberStarMapMotionTicks(motionEnabled)
    var canvasSize by remember { mutableStateOf(IntSize.Zero) }
    val contentRect = remember(canvasSize, navBarBottomPx, densityPx) {
        StarMapViewportPolicy.contentRect(
            canvasWidthPx = canvasSize.width,
            canvasHeightPx = canvasSize.height,
            navBarBottomPx = navBarBottomPx,
            densityPx = densityPx,
        )
    }
    val contentBounds = remember(finalSnapshot?.nodes, densityPx) {
        StarMapViewportPolicy.contentBounds(finalSnapshot?.nodes.orEmpty(), densityPx)
    }
    val viewport = remember(contentBounds, contentRect) {
        StarMapViewportPolicy.defaultViewport(contentBounds, contentRect)
    }

    LaunchedEffect(isPlaying, motionEnabled, range, speed) {
        val activeRange = range ?: return@LaunchedEffect
        if (!isPlaying || !motionEnabled) return@LaunchedEffect
        if (progress >= 1f) progress = 0f
        var previousFrame = withFrameNanos { it }
        while (true) {
            val frame = withFrameNanos { it }
            val deltaSeconds = (frame - previousFrame).coerceAtLeast(0L) / 1_000_000_000f
            previousFrame = frame
            val next = progress + deltaSeconds * speed * (1_000f / STAR_REPLAY_BASE_MILLIS)
            if (next >= 1f) {
                progress = 1f
                isPlaying = false
                break
            }
            progress = next.coerceAtLeast(0f)
        }
    }

    BackHandler(onBack = onBack)

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.backgroundTop)
            .statusBarsPadding(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
                .padding(start = 8.dp, end = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            StardustIconButton(
                icon = icons.Back,
                contentDescription = "返回星点列表",
                onClick = onBack,
            )
            Spacer(Modifier.width(4.dp))
            Text(
                text = "星轨回放",
                style = StardustType.pageTitle,
                color = colors.textPrimary,
            )
            Spacer(Modifier.weight(1f))
            if (currentSnapshot != null && finalSnapshot != null) {
                InlineNote("${currentSnapshot.totalCount} / ${finalSnapshot.totalCount} 颗")
            }
        }
        HorizontalDivider(color = colors.hairline, thickness = stardustHairline())

        if (range == null || currentSnapshot == null || finalSnapshot == null || atMillis == null) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .navigationBarsPadding()
                    .padding(20.dp),
            ) {
                SheetCard {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = "还没有星轨",
                            style = StardustType.pageTitle,
                            color = colors.textPrimary,
                        )
                        InlineNote("先落下几颗星，回放会沿着它们真实出现与落地的时间生长。")
                        ActionButton(text = "返回星点列表", onClick = onBack)
                    }
                }
            }
        } else {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .stardustSkyBackground(colors)
                    .onSizeChanged { canvasSize = it },
            ) {
                StarMapCanvas(
                    snapshot = currentSnapshot,
                    categories = categories,
                    viewport = viewport,
                    canvasSize = canvasSize,
                    motionTimeNanos = motionTimeNanos,
                    motionEnabled = motionEnabled,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            HorizontalDivider(color = colors.hairline, thickness = stardustHairline())
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(colors.backgroundTop)
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = formatReplayTime(atMillis),
                        style = StardustType.numericMeta,
                        color = colors.textPrimary,
                    )
                    Spacer(Modifier.weight(1f))
                    Text(
                        text = "${(progress * 100f).roundToInt()}%",
                        style = StardustType.numericMeta,
                        color = colors.textSecondary,
                    )
                }
                Slider(
                    value = progress,
                    onValueChange = { value ->
                        progress = value
                        isPlaying = false
                    },
                    valueRange = 0f..1f,
                    modifier = Modifier.fillMaxWidth(),
                    colors = SliderDefaults.colors(
                        thumbColor = colors.textPrimary,
                        activeTrackColor = colors.textSecondary,
                        inactiveTrackColor = colors.hairlineStrong,
                    ),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    val atEnd = progress >= 0.999f
                    ActionButton(
                        text = when {
                            isPlaying -> "暂停"
                            atEnd -> "重播"
                            else -> "播放"
                        },
                        modifier = Modifier.weight(1.15f),
                        enabled = motionEnabled,
                        onClick = {
                            if (!isPlaying && atEnd) progress = 0f
                            isPlaying = !isPlaying
                        },
                    )
                    ReplaySpeeds.forEach { (option, label) ->
                        ChoiceChip(
                            label = label,
                            selected = speed == option,
                            modifier = Modifier.weight(0.55f),
                            onClick = { speed = option },
                        )
                    }
                }
                InlineNote(
                    if (!motionEnabled) {
                        "系统减动效或省电已开启：回放冻结，可用滑块手动拖动。"
                    } else {
                        "12 秒基准 · 星点按真实时间出现，不受 30 天暗化影响。"
                    },
                )
            }
        }
    }
}

private fun isReplayMotionEnabled(context: Context): Boolean {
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

private fun formatReplayTime(millis: Long): String =
    ReplayTimeFormatter.format(Instant.ofEpochMilli(millis))
