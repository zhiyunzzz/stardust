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
    nightColor: Color = NightVisionStarBase,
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
 *
 * During a focus night-vision transition the daylight and night resource
 * sets cross-fade. At either endpoint only one pass runs, restoring the
 * single-resource cached path once the transition settles.
 */
internal fun DrawScope.drawStarfieldBackground(
    normalResources: StarfieldResources,
    nightResources: StarfieldResources,
    normalTuning: StarfieldTuning,
    nightTuning: StarfieldTuning,
    viewport: StarMapViewport,
    nightFraction: Float,
) {
    if (size.width <= 0f || size.height <= 0f) return
    val fraction = nightFraction.coerceIn(0f, 1f)
    if (fraction < 1f) {
        drawStarfieldPass(
            resources = normalResources,
            tuning = normalTuning,
            viewport = viewport,
            nightVision = false,
            fraction = fraction,
        )
    }
    if (fraction > 0f) {
        drawStarfieldPass(
            resources = nightResources,
            tuning = nightTuning,
            viewport = viewport,
            nightVision = true,
            fraction = fraction,
        )
    }
}

private fun DrawScope.drawStarfieldPass(
    resources: StarfieldResources,
    tuning: StarfieldTuning,
    viewport: StarMapViewport,
    nightVision: Boolean,
    fraction: Float,
) {
    val grainOpacity = starfieldTransitionOpacity(tuning.grainOpacity, fraction, nightVision)
    val l1Opacity = starfieldTransitionOpacity(tuning.l1Opacity, fraction, nightVision)
    if (grainOpacity <= 0f && l1Opacity <= 0f) return
    resources.drawL0(
        scope = this,
        canvasWidth = size.width,
        canvasHeight = size.height,
        viewportOffset = viewport.offset,
        layerScale = StarfieldMath.layerScale(viewport.scale, tuning.zoomDampingL0),
        parallax = tuning.parallaxL0,
        opacity = grainOpacity,
        nightVision = nightVision,
    )
    resources.drawL1(
        scope = this,
        canvasWidth = size.width,
        canvasHeight = size.height,
        viewportOffset = viewport.offset,
        layerScale = StarfieldMath.layerScale(viewport.scale, tuning.zoomDampingL1),
        parallax = tuning.parallaxL1,
        opacity = l1Opacity,
        nightVision = nightVision,
    )
}
