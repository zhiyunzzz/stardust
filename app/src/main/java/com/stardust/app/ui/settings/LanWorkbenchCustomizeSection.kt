package com.stardust.app.ui.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.stardust.app.StardustApp

/**
 * Wires the phone-side LAN customization panel to the process-scoped
 * [com.stardust.app.core.theme.ThemeRepository] and the independent settings
 * store. Because the LAN server streams that same repository over SSE, an
 * applied draft or a one-tap reset reaches connected Web workbenches without a
 * second write path; and any Web-side theme change bumps the version, which
 * re-derives the draft here.
 */
@Composable
internal fun LanWorkbenchCustomizeSection(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val container = remember(context) { (context.applicationContext as? StardustApp)?.container }
    val repository = container?.themeRepository
    val layoutPreferences = container?.lanWorkbenchLayoutPreferences
    if (repository == null || layoutPreferences == null) {
        LanWorkbenchCustomizePanel(
            draft = LanWorkbenchCustomDraft(),
            onDraftChange = {},
            onValidate = { "主题服务不可用" },
            onApply = { "主题服务不可用" },
            onReset = { "主题服务不可用" },
            modifier = modifier,
        )
        return
    }
    val customizer = remember(repository, layoutPreferences) {
        LanWorkbenchCustomizer(repository, layoutPreferences)
    }
    val themeState by repository.state.collectAsState()
    val density by layoutPreferences.density.collectAsState()
    // Keyed on the committed version + density: a Web/SSE edit, preset switch,
    // Chroma Guard auto-tune or reset re-syncs the phone controls.
    var draft by remember(themeState.version, density) {
        mutableStateOf(customizer.draftOf(themeState, density))
    }
    LanWorkbenchCustomizePanel(
        draft = draft,
        onDraftChange = { draft = it },
        onValidate = customizer::validate,
        onApply = { customizer.apply(it) },
        onReset = {
            val error = customizer.reset()
            if (error == null) {
                draft = customizer.draftOf(repository.current(), layoutPreferences.density.value)
            }
            error
        },
        modifier = modifier,
    )
}
