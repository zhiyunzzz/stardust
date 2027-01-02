package com.stardust.app

import android.content.Context
import android.os.SystemClock
import com.stardust.app.core.capture.QuickCaptureDraftStore
import com.stardust.app.core.entry.SharedPreferencesTileIconStore
import com.stardust.app.core.entry.TileIconPreferences
import com.stardust.app.core.motif.SharedPreferencesStarMotifStore
import com.stardust.app.core.motif.StarMotifPreferences
import com.stardust.app.core.roles.SharedPreferencesStarRoleStore
import com.stardust.app.core.roles.StarRolePreferences
import com.stardust.app.core.settings.SharedPreferencesSettingsStore
import com.stardust.app.core.settings.SettingsStore
import com.stardust.app.core.settings.StardustSettingsPreferences
import com.stardust.app.core.status.SharedPreferencesStarStatusStore
import com.stardust.app.core.status.StarStatusPreferences
import com.stardust.app.core.theme.ThemeDefaults
import com.stardust.app.core.theme.ThemeFileStore
import com.stardust.app.core.theme.ThemeRepository
import com.stardust.app.core.time.AppClock
import com.stardust.app.core.update.UpdateCoordinator
import com.stardust.app.data.local.StardustDatabase
import com.stardust.app.data.repository.CategoryRepository
import com.stardust.app.data.repository.FocusRepository
import com.stardust.app.data.repository.ImportRepository
import com.stardust.app.data.repository.StarRepository
import com.stardust.app.focus.AndroidInterruptionFilterGateway
import com.stardust.app.focus.FocusDndManager
import com.stardust.app.focus.FocusDndPrefs
import com.stardust.app.focus.FocusSessionController
import com.stardust.app.focus.FocusSessionPrefs
import com.stardust.app.focus.focusPrefsStore
import com.stardust.app.focus.isAirplaneModeOn
import com.stardust.app.lan.LanServerController
import com.stardust.app.platform.update.AndroidApkInstaller
import com.stardust.app.platform.update.AndroidUpdateDownloader
import com.stardust.app.platform.update.GitHubReleaseSource
import com.stardust.app.ui.settings.LanWorkbenchLayoutPreferences
import java.io.File
import java.util.UUID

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

    /** Slice 6 JSON import planner + two-phase transaction boundary. */
    val importRepository: ImportRepository by lazy {
        ImportRepository(database, newId = { UUID.randomUUID().toString() })
    }

    /**
     * Shared between the S3 bottom sheet and the Slice 4 QuickCaptureActivity
     * so both editors see the same draft and only one submit can be in flight.
     */
    val quickCaptureDraftStore: QuickCaptureDraftStore by lazy { QuickCaptureDraftStore() }

    /** Single source of truth for the declarative theme; persisted as a JSON file, never Room. */
    val themeDefaults: ThemeDefaults by lazy {
        val schemaText = appContext.assets.open("theme/theme-spec.schema.json")
            .bufferedReader(Charsets.UTF_8)
            .use { it.readText() }
        ThemeDefaults.load(schemaText)
    }

    val themeRepository: ThemeRepository by lazy {
        ThemeRepository(
            defaults = themeDefaults,
            store = ThemeFileStore(File(appContext.filesDir, "theme"), themeDefaults),
        )
    }

    /** Display-only status names, hues and order; persisted separately from Room. */
    val statusPreferences: StarStatusPreferences by lazy {
        StarStatusPreferences(SharedPreferencesStarStatusStore(appContext))
    }

    /** Motif-marked star IDs; persisted in independent SharedPreferences without Room changes. */
    val motifPreferences: StarMotifPreferences by lazy {
        StarMotifPreferences(SharedPreferencesStarMotifStore(appContext))
    }

    /** Mother-star / whisper-star IDs; local-only SharedPreferences, independent of Room. */
    val rolePreferences: StarRolePreferences by lazy {
        StarRolePreferences(SharedPreferencesStarRoleStore(appContext))
    }

    /** Control-center tile icon choice; persisted outside Room and independent of desktop shortcuts. */
    val tileIconPreferences: TileIconPreferences by lazy {
        TileIconPreferences(SharedPreferencesTileIconStore(appContext))
    }

    /**
     * 用户设置（飞行模式策略、空白处手势、点击/长按特效、30 天暗化、减动效、
     * 默认分类与默认夜视）。独立 `stardust_settings` SharedPreferences，
     * 不触碰 Room、ThemeSpec 文件与焦点会话快照。
     */
    val settingsPreferences: StardustSettingsPreferences by lazy {
        StardustSettingsPreferences(SharedPreferencesSettingsStore(appContext))
    }

    /** 手机端 LAN 工作台定制的布局密度键（同一 `stardust_settings` 文件）。 */
    private val settingsStore: SettingsStore by lazy { SharedPreferencesSettingsStore(appContext) }

    internal val lanWorkbenchLayoutPreferences: LanWorkbenchLayoutPreferences by lazy {
        LanWorkbenchLayoutPreferences(settingsStore)
    }

    private val focusPrefsStore by lazy { appContext.focusPrefsStore() }

    private val focusDndManager: FocusDndManager by lazy {
        FocusDndManager(
            prefs = FocusDndPrefs(focusPrefsStore),
            gateway = AndroidInterruptionFilterGateway(appContext),
        )
    }

    /** Slice 5 process-scoped Focus state machine. */
    val focusController: FocusSessionController by lazy {
        FocusSessionController(
            dndManager = focusDndManager,
            sessionPrefs = FocusSessionPrefs(focusPrefsStore),
            sessionIdFactory = { UUID.randomUUID().toString() },
            elapsedRealtime = { SystemClock.elapsedRealtime() },
            wallClock = clock::nowMillis,
            airplaneModeOn = { appContext.isAirplaneModeOn() },
            loadCategory = categoryRepository::getById,
            loadFocusRecord = focusRepository::getById,
            insertFocusRecord = focusRepository::insert,
            defaultNightVision = { settingsPreferences.settings.value.focusDefaultNightVision },
        )
    }

    /** Slice 7 embedded LAN workbench controller owned by [com.stardust.app.lan.LanServerService]. */
    val lanServerController: LanServerController by lazy {
        LanServerController(
            database = database,
            starRepository = starRepository,
            categoryRepository = categoryRepository,
            clock = clock,
            themeRepository = themeRepository,
        )
    }

    /**
     * S8 manual-only GitHub Releases update check. Created lazily on the first
     * tap of "检查更新"; nothing runs at app startup or in the background.
     */
    val updateCoordinator: UpdateCoordinator by lazy {
        UpdateCoordinator(
            versionName = BuildConfig.VERSION_NAME,
            cacheDir = appContext.cacheDir,
            source = GitHubReleaseSource(BuildConfig.VERSION_NAME),
            downloader = AndroidUpdateDownloader(BuildConfig.VERSION_NAME),
            installer = AndroidApkInstaller(appContext),
        )
    }
}
