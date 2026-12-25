package com.stardust.app.ui.starmap

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.Color
import com.stardust.app.core.theme.StarfieldMath
import com.stardust.app.core.theme.StarfieldParams
import com.stardust.app.core.theme.StarfieldTuning

/** Resources are rebuilt only when geometry/config changes, never per frame. */
@Composable
internal fun rememberStarfieldResources(
    densityPx: Float,
    params: StarfieldParams,
    tuning: StarfieldTuning,
    normalColor: Color = com.stardust.app.ui.theme.StarSpectrum.Uncategorized,
    nightColor: Color = Color(0xFF8C3F3A),
): StarfieldResources = remember(densityPx, params, tuning.l1Density, normalColor, nightColor) {
    StarfieldResources(
        densityPx = densityPx,
        params = params,
        effectiveL1Density = tuning.l1Density,
        normalColor = normalColor,
        nightColor = nightColor,
    )
}

/**
 * Draws the backdrop layers below the main star map. Reduce Motion and Power
 * Save freeze the layers through [StarfieldTuning] (parallax dampers = 0), so
 * panning the map never moves them.
 */
internal fun DrawScope.drawStarfieldBackground(
    resources: StarfieldResources,
    tuning: StarfieldTuning,
    viewport: StarMapViewport,
    nightVision: Boolean,
) {
    if (size.width <= 0f || size.height <= 0f) return
    resources.drawL0(
        scope = this,
        canvasWidth = size.width,
        canvasHeight = size.height,
        viewportOffset = viewport.offset,
        layerScale = StarfieldMath.layerScale(viewport.scale, tuning.zoomDampingL0),
        parallax = tuning.parallaxL0,
        opacity = tuning.grainOpacity,
        nightVision = nightVision,
    )
    resources.drawL1(
        scope = this,
        canvasWidth = size.width,
        canvasHeight = size.height,
        viewportOffset = viewport.offset,
        layerScale = StarfieldMath.layerScale(viewport.scale, tuning.zoomDampingL1),
        parallax = tuning.parallaxL1,
        opacity = tuning.l1Opacity,
        nightVision = nightVision,
    )
}
