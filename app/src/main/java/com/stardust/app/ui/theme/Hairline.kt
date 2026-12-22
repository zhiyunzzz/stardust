package com.stardust.app.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp

/**
 * A true physical 1-pixel hairline.
 *
 * Per DESIGN_SYSTEM.md §4: fine lines are measured in physical pixels rather
 * than density-independent pixels. `1f.toDp()` yields the density-independent
 * length of exactly one physical pixel under the current density, including at
 * fractional densities. This is the explicit form allowed by §4; `Dp.Hairline`
 * is the framework's 0dp single-pixel sentinel, not an equal numeric value.
 */
@Composable
@ReadOnlyComposable
fun stardustHairline(): Dp = physicalPixelToDp(LocalDensity.current)

/**
 * Converts exactly one physical pixel into dp for the supplied density.
 * Kept separate from [stardustHairline] so the conversion can be unit-tested.
 */
internal fun physicalPixelToDp(density: Density): Dp = with(density) { 1f.toDp() }
