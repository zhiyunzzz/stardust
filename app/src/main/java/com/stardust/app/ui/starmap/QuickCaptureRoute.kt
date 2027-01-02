package com.stardust.app.ui.starmap

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.stardust.app.AppContainer
import com.stardust.app.data.local.entity.StarEntity
import com.stardust.app.ui.theme.StardustTheme

/**
 * S4 standalone host for [QuickCaptureSheet]: used by the transparent
 * [com.stardust.app.entry.QuickCaptureActivity]. It shares the exact same
 * [com.stardust.app.core.capture.QuickCaptureDraftStore] instance and submit
 * rules as the in-map sheet, so the two entry paths cannot double-insert.
 */
@Composable
fun QuickCaptureRoute(
    container: AppContainer,
    onDismiss: () -> Unit,
    onSaved: (StarEntity) -> Unit,
    modifier: Modifier = Modifier,
) {
    val categories by container.categoryRepository.observeAll()
        .collectAsStateWithLifecycle(initialValue = emptyList())
    val stars by container.starRepository.observeAll()
        .collectAsStateWithLifecycle(initialValue = emptyList())
    val statusConfig by container.statusPreferences.config.collectAsStateWithLifecycle()
    val settings by container.settingsPreferences.settings.collectAsStateWithLifecycle()
    val themeState by container.themeRepository.state.collectAsStateWithLifecycle()
    val systemMode = rememberStarfieldSystemMode()
    val nowMillis = remember { container.clock.nowMillis() }
    val snapshot = remember(stars, nowMillis) {
        StarRenderSnapshot.build(
            stars = stars,
            nowMillis = nowMillis,
            applyDimming = false,
        )
    }
    StardustTheme(spec = themeState.spec) {
        QuickCaptureSheet(
            categories = categories,
            snapshot = snapshot,
            draftStore = container.quickCaptureDraftStore,
            starRepository = container.starRepository,
            categoryRepository = container.categoryRepository,
            clock = container.clock,
            onDismiss = onDismiss,
            onSaved = { star ->
                container.focusController.registerStarCreated()
                onSaved(star)
            },
            modifier = modifier,
            statusConfig = statusConfig,
            rolePreferences = container.rolePreferences,
            defaultCategoryId = settings.quickCaptureDefaultCategoryId,
            motionEnabled = systemMode.motionEnabled,
        )
    }
}
