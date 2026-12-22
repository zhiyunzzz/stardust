package com.stardust.app

import android.app.Application
import com.stardust.app.ui.theme.FilmGrainCache

class StardustApp : Application() {
    /**
     * Process-scoped manual DI graph. Created before any Activity can be
     * launched; the lazily-held database is not opened until first access.
     */
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        // Build the 256x256 grain bitmap once at process start; the tiled shader
        // is then reused by every screen without per-frame allocation.
        FilmGrainCache.getOrCreate()
    }
}
