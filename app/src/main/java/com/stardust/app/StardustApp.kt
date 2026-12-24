package com.stardust.app

import android.app.Application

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
    }
}
