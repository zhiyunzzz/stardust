package com.stardust.app.core.theme

import java.io.File

object ThemeTestSupport {
    private val cached: ThemeDefaults by lazy {
        ThemeDefaults.load(File("src/main/assets/theme/theme-spec.schema.json").readText())
    }
    fun defaults(): ThemeDefaults = cached
}
