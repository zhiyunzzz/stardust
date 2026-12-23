package com.stardust.app

import android.content.Context
import com.stardust.app.core.capture.QuickCaptureDraftStore
import com.stardust.app.core.time.AppClock
import com.stardust.app.data.local.StardustDatabase
import com.stardust.app.data.repository.CategoryRepository
import com.stardust.app.data.repository.FocusRepository
import com.stardust.app.data.repository.StarRepository

/**
 * Manual dependency container for the process (no Hilt/Koin).
 *
 * Owned by [StardustApp]. Everything is lazy so application startup never opens
 * the Room database on the main thread; the database and all repositories share
 * the same process-scoped instance. Later slices add prefs, clock and the focus
 * state holder here.
 */
class AppContainer(
    context: Context,
    /** Wall clock for repositories and the star-map dimming refresh. */
    val clock: AppClock = AppClock.System,
) {
    private val appContext: Context = context.applicationContext

    val database: StardustDatabase by lazy { StardustDatabase.create(appContext) }

    val starRepository: StarRepository by lazy { StarRepository(database) }

    val categoryRepository: CategoryRepository by lazy { CategoryRepository(database) }

    val focusRepository: FocusRepository by lazy { FocusRepository(database) }

    /**
     * Shared between the S3 bottom sheet and the Slice 4 QuickCaptureActivity
     * so both editors see the same draft and only one submit can be in flight.
     */
    val quickCaptureDraftStore: QuickCaptureDraftStore by lazy { QuickCaptureDraftStore() }
}
