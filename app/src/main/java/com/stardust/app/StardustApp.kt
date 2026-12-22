package com.stardust.app

import android.app.Application
import com.stardust.app.ui.theme.FilmGrainCache

class StardustApp : Application() {
    override fun onCreate() {
        super.onCreate()
        // Build the 256x256 grain bitmap once at process start; the tiled shader
        // is then reused by every screen without per-frame allocation.
        FilmGrainCache.getOrCreate()
    }
}
