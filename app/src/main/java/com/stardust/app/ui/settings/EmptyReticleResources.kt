package com.stardust.app.ui.settings

import androidx.annotation.DrawableRes
import com.stardust.app.R
import com.stardust.app.core.settings.EmptyReticleStyle

/** Maps the persisted empty-state choice to its monochrome vector drawable. */
object EmptyReticleResources {
    @DrawableRes
    fun drawableRes(style: EmptyReticleStyle): Int = when (style) {
        EmptyReticleStyle.SURVEY_RING -> R.drawable.ic_empty_reticle
        EmptyReticleStyle.HEXAGRAM -> R.drawable.ic_empty_reticle_hexagram
    }
}
