package com.stardust.app.ui.components

import android.os.Build
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.stardust.app.ui.theme.StardustTheme

/**
 * S2b L0 primary action: a 60dp smoked-glass disc (64dp hit target) with a
 * 1.25dp 135° directional rim highlight and a 1.8dp plus.
 *
 * A local copy of the star-dust field sits inside the disc. On API 31+ it is
 * blurred with a large-radius RenderEffect (Compose `Modifier.blur` → real
 * RenderEffect); API 26–30 explicitly degrades to a low-alpha smoked disc with
 * crisp stars and no blur. Only this small decorative layer is blurred — never
 * a sheet, dialog or text layer — and no full-screen layer is captured.
 */
@Composable
fun StardustGlassAddButton(
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val colors = StardustTheme.colors
    val canBlur = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val glassShape = CircleShape
    Box(
        modifier = modifier
            .size(64.dp)
            .clip(glassShape)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = "记录一颗星" },
        contentAlignment = Alignment.Center,
    ) {
        // Low-transparency dark smoke base; slightly denser on API < 31 where
        // there is no RenderEffect blur to hide the transparent falloff.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(2.dp)
                .clip(glassShape)
                .background(
                    Brush.verticalGradient(
                        listOf(
                            colors.surfaceElevated.copy(alpha = if (canBlur) 0.56f else 0.88f),
                            colors.surfaceSheet.copy(alpha = if (canBlur) 0.30f else 0.62f),
                        ),
                    ),
                ),
        )
        // Locally drawn star-dust copy; only this decorative layer participates
        // in the large-radius blur (RenderEffect on API 31+).
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .padding(3.dp)
                .clip(glassShape)
                .then(
                    if (canBlur) Modifier.blur(24.dp, BlurredEdgeTreatment(CircleShape))
                    else Modifier,
                ),
        ) {
            val specks = listOf(
                Triple(0.24f, 0.32f, 0.55f),
                Triple(0.68f, 0.22f, 0.42f),
                Triple(0.78f, 0.62f, 0.50f),
                Triple(0.40f, 0.74f, 0.38f),
                Triple(0.58f, 0.48f, 0.30f),
                Triple(0.28f, 0.58f, 0.34f),
            )
            for ((fx, fy, alpha) in specks) {
                drawCircle(
                    color = Color(0xFFD8DCE4).copy(alpha = alpha),
                    radius = (0.9f + alpha) * density,
                    center = Offset(fx * size.width, fy * size.height),
                )
            }
        }
        // Thin smoked overlay keeps the star copy very quiet; then the 135°
        // directional rim: 0.62 → 0.04 → 0.30, never an even 360° bright ring.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(2.dp)
                .clip(glassShape)
                .background(colors.backgroundMid.copy(alpha = 0.12f))
                .border(
                    width = 1.25.dp,
                    brush = Brush.linearGradient(
                        colorStops = arrayOf(
                            0f to Color.White.copy(alpha = 0.62f),
                            0.42f to Color.White.copy(alpha = 0.04f),
                            1f to Color.White.copy(alpha = 0.30f),
                        ),
                        start = Offset(10f, 8f),
                        end = Offset(180f, 190f),
                    ),
                    shape = glassShape,
                ),
        )
        // Plus: 26dp span, 1.8dp rounded strokes.
        Canvas(modifier = Modifier.size(26.dp)) {
            val stroke = 1.8.dp.toPx()
            drawLine(
                color = Color(0xFFF4F7FC),
                start = Offset(size.width / 2f, 0f),
                end = Offset(size.width / 2f, size.height),
                strokeWidth = stroke,
                cap = StrokeCap.Round,
            )
            drawLine(
                color = Color(0xFFF4F7FC),
                start = Offset(0f, size.height / 2f),
                end = Offset(size.width, size.height / 2f),
                strokeWidth = stroke,
                cap = StrokeCap.Round,
            )
        }
    }
}
