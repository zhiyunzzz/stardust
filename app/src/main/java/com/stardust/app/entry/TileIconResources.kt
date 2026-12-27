package com.stardust.app.entry

import androidx.annotation.DrawableRes
import com.stardust.app.R
import com.stardust.app.core.entry.TileIconStyle

/** Single mapping shared by the tile service and the settings preview. */
object TileIconResources {
    @DrawableRes
    fun drawableRes(style: TileIconStyle): Int = when (style) {
        TileIconStyle.PEN_STAR -> R.drawable.ic_tile_pen_star
        TileIconStyle.LOGBOOK_STAR -> R.drawable.ic_tile_logbook_star
        TileIconStyle.MEMO_STAR -> R.drawable.ic_tile_memo_star
    }
}
