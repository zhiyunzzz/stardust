package com.stardust.app.ui.starmap

import android.util.Log
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.stardust.app.core.capture.QuickCaptureDraft
import com.stardust.app.core.capture.QuickCaptureDraftStore
import com.stardust.app.core.capture.QuickCaptureError
import com.stardust.app.core.capture.QuickCaptureRules
import com.stardust.app.core.roles.StarRolePreferences
import com.stardust.app.core.time.AppClock
import com.stardust.app.data.local.entity.CategoryEntity
import com.stardust.app.data.local.entity.StarEntity
import com.stardust.app.core.status.StarStatusConfig
import com.stardust.app.data.local.entity.StarStatus
import com.stardust.app.data.repository.CategoryRepository
import com.stardust.app.data.repository.StarRepository
import com.stardust.app.ui.theme.StardustTheme
import com.stardust.app.ui.theme.StardustType
import com.stardust.app.ui.theme.stardustHairline
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private const val QUICK_CAPTURE_TAG = "StardustQuickCapture"

/**
 * S3 bottom quick-capture sheet. Flat deep surface (never blurred), no emoji /
 * neon / purple. All state written to Room is created as v1 RAW by default via
 * [StarRepository.create]; the category and parent links are optional and the
 * shared [QuickCaptureDraftStore] blocks double-submits with QuickCaptureActivity.
 *
 * Overlay depth is capped at two: the sheet itself, plus at most one of the
 * category editor, the parent picker or a validation note. No third dialog is
 * ever stacked from here.
 */
@Composable
internal fun QuickCaptureSheet(
    categories: List<CategoryEntity>,
    snapshot: StarRenderSnapshot,
    draftStore: QuickCaptureDraftStore,
    starRepository: StarRepository,
    categoryRepository: CategoryRepository,
    clock: AppClock,
    onDismiss: () -> Unit,
    onSaved: (StarEntity) -> Unit,
    modifier: Modifier = Modifier,
    statusConfig: StarStatusConfig = StarStatusConfig.DEFAULT,
    compact: Boolean = false,
    rolePreferences: StarRolePreferences? = null,
) {
    val colors = StardustTheme.colors
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val focusRequester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    var draft by remember { mutableStateOf(draftStore.draft) }
    var error by remember { mutableStateOf<QuickCaptureError?>(null) }
    var submitError by remember { mutableStateOf<String?>(null) }
    var submitting by remember { mutableStateOf(false) }
    var newCategoryOpen by remember { mutableStateOf(false) }
    var parentPickerOpen by remember { mutableStateOf(false) }

    fun applyDraft(updated: QuickCaptureDraft) {
        // Inputs are locked while the insert is in flight so the local draft
        // and the shared draft store can never diverge mid-submit.
        if (submitting) return
        draft = updated
        draftStore.update { updated }
        error = null
        submitError = null
    }

    fun submit() {
        val problem = QuickCaptureRules.validate(draft)
        if (problem != null) {
            error = problem
            return
        }
        if (submitting || !draftStore.tryBeginSubmit()) return
        val parentId = draft.parentId
        if (parentId != null && snapshot.byId[parentId] == null) {
            draftStore.endSubmit(succeeded = false)
            submitError = "所选父星已不存在，请重新选择"
            return
        }
        val categoryId = draft.categoryId
        if (categoryId != null && categories.none { it.id == categoryId }) {
            // The chosen category may have been deleted while the sheet was open;
            // clear the stale FK reference instead of retrying a doomed insert.
            draftStore.endSubmit(succeeded = false)
            applyDraft(draft.copy(categoryId = null))
            submitError = "所选分类已不存在，已切回未分类，请重试"
            return
        }
        submitting = true
        error = null
        submitError = null
        val content = draft.trimmedContent
        val status = draft.status
        val mother = draft.isMother
        val whisper = draft.isWhisper
        scope.launch {
            try {
                val star = starRepository.create(
                    id = UUID.randomUUID().toString(),
                    content = content,
                    now = clock.nowMillis(),
                    categoryId = categoryId,
                    parentId = parentId,
                    status = status,
                )
                // Roles live in their own local preferences, so they are
                // written only after the Room insert succeeded. A failed role
                // write never deletes the star and never retries the insert.
                if (rolePreferences != null && (mother || whisper)) {
                    val rolesSaved = try {
                        rolePreferences.setRoles(star.id, mother = mother, whisper = whisper)
                    } catch (failure: Exception) {
                        Log.w(QUICK_CAPTURE_TAG, "Quick capture role persist failed", failure)
                        false
                    }
                    if (!rolesSaved) {
                        Log.w(QUICK_CAPTURE_TAG, "Quick capture role persist failed")
                        Toast.makeText(
                            context.applicationContext,
                            "星记已保存，但角色标记未保存，请到星点详情重试",
                            Toast.LENGTH_SHORT,
                        ).show()
                    }
                }
                draftStore.endSubmit(succeeded = true)
                submitting = false
                onSaved(star)
            } catch (cancelled: CancellationException) {
                draftStore.endSubmit(succeeded = false)
                submitting = false
                throw cancelled
            } catch (failure: Exception) {
                Log.w(QUICK_CAPTURE_TAG, "Quick capture insert failed", failure)
                draftStore.endSubmit(succeeded = false)
                submitting = false
                submitError = "写入失败，请重试"
            }
        }
    }

    LaunchedEffect(Unit) {
        focusRequester.requestFocus()
        keyboard?.show()
    }

    // Always consume back while the sheet is up: during submit it is a no-op
    // instead of letting the system navigate away and racing the Room insert.
    BackHandler {
        if (!submitting) onDismiss()
    }

    // Rendered as an in-activity overlay instead of a separate Dialog window:
    // this way the Activity's edge-to-edge IME insets reach imePadding(), so
    // the action row stays above the keyboard instead of being covered by it.
    Box(modifier = modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(colors.scrim)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        enabled = !submitting,
                        role = Role.Button,
                        onClick = onDismiss,
                    ),
            )
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp))
                    .background(colors.surfaceSheet)
                    .border(
                        width = stardustHairline(),
                        color = colors.hairlineStrong,
                        shape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp),
                    )
                    // Union instead of navigationBarsPadding() + imePadding():
                    // both insets include the navigation bar, so summing them
                    // would leave a double gap above the keyboard.
                    .windowInsetsPadding(
                        WindowInsets.navigationBars.union(WindowInsets.ime),
                    ),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "落一颗新星",
                        style = StardustType.pageTitle,
                        color = colors.textPrimary,
                    )
                    Spacer(Modifier.weight(1f))
                    ActionButton(text = "收起", enabled = !submitting, onClick = onDismiss)
                    Spacer(Modifier.width(8.dp))
                    // Primary action lives in the header so it stays reachable
                    // above the IME even when the rest of the sheet scrolls.
                    PrimaryActionButton(
                        text = if (submitting) "落星中…" else "落星",
                        enabled = !submitting,
                        onClick = { submit() },
                    )
                }
                // Header (title + 收起/落星) stays pinned; only the body scrolls.
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp)
                        .padding(bottom = 14.dp),
                ) {
                if (!compact) {
                    InlineNote(
                        "只写一句即可，其余默认留空。落星后可在详情里继续编辑。",
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }

                SectionLabel("正文")
                BasicTextField(
                    value = draft.content,
                    onValueChange = { text ->
                        applyDraft(draft.copy(content = text))
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 96.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(colors.backgroundTop.copy(alpha = 0.55f))
                        .border(
                            width = stardustHairline(),
                            color = if (error != null) colors.dangerMuted else colors.hairlineStrong,
                            shape = RoundedCornerShape(8.dp),
                        )
                        .focusRequester(focusRequester)
                        .padding(10.dp),
                    textStyle = StardustType.body.copy(color = colors.textPrimary),
                    cursorBrush = SolidColor(colors.textPrimary),
                    decorationBox = { inner ->
                        if (draft.content.isEmpty()) {
                            Text(
                                text = "写下一句…",
                                style = StardustType.body,
                                color = colors.textMuted,
                            )
                        }
                        inner()
                    },
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (error != null) {
                        Text(
                            text = QuickCaptureRules.errorMessage(error!!),
                            style = StardustType.numericMeta,
                            color = colors.dangerText,
                        )
                    } else if (submitError != null) {
                        Text(
                            text = submitError!!,
                            style = StardustType.numericMeta,
                            color = colors.dangerText,
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    Text(
                        text = "${draft.content.length} / ${QuickCaptureRules.MAX_CONTENT_LENGTH}",
                        style = StardustType.numericMeta,
                        color = colors.textMuted,
                    )
                }

                if (rolePreferences != null) {
                    if (compact) {
                        Spacer(Modifier.height(8.dp))
                    } else {
                        SectionLabel("星点角色")
                    }
                    StarRoleRow(
                        motherSelected = draft.isMother,
                        whisperSelected = draft.isWhisper,
                        onMotherChange = {
                            if (!submitting) applyDraft(draft.copy(isMother = !draft.isMother))
                        },
                        onWhisperChange = {
                            if (!submitting) applyDraft(draft.copy(isWhisper = !draft.isWhisper))
                        },
                    )
                }

                if (!compact) {
                SectionLabel("分类 · 可清空")
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ChoiceChip(
                        label = "未分类",
                        selected = draft.categoryId == null,
                        onClick = { applyDraft(draft.copy(categoryId = null)) },
                    )
                    for (category in categories) {
                        ChoiceChip(
                            label = category.name,
                            selected = draft.categoryId == category.id,
                            dot = parseCategoryColorHex(category.colorHex),
                            onClick = {
                                applyDraft(
                                    draft.copy(
                                        categoryId = if (draft.categoryId == category.id) null else category.id,
                                    ),
                                )
                            },
                        )
                    }
                    ActionButton(
                        text = "+ 新建分类",
                        enabled = !submitting,
                        onClick = { newCategoryOpen = true },
                    )
                }

                SectionLabel("挂载父星 · 默认折叠")
                val parentNode = draft.parentId?.let { snapshot.byId[it] }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ActionButton(
                        text = if (parentNode == null) {
                            "选择父星…"
                        } else {
                            "父星：${parentNode.shortTitle.ifEmpty { "未命名" }}"
                        },
                        enabled = !submitting,
                        onClick = { parentPickerOpen = true },
                    )
                    if (parentNode != null) {
                        ActionButton(
                            text = "升为根星",
                            enabled = !submitting,
                            onClick = { applyDraft(draft.copy(parentId = null)) },
                        )
                    }
                }
                InlineNote(
                    "不选即根星；保存时再次校验父星存在。",
                    modifier = Modifier.padding(top = 4.dp),
                )

                SectionLabel("状态")
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    for (status in statusConfig.order) {
                        ChoiceChip(
                            label = starStatusLabel(status, statusConfig),
                            selected = draft.status == status,
                            dot = statusConfig.statusColor(status),
                            onClick = { applyDraft(draft.copy(status = status)) },
                        )
                    }
                }
                InlineNote(
                    "默认${statusConfig.name(StarStatus.RAW)}；选择${statusConfig.name(StarStatus.LANDED)}时立即记录落地时间。",
                    modifier = Modifier.padding(top = 4.dp),
                )
                }

                if (submitting) {
                    InlineNote("正在写入…", modifier = Modifier.padding(top = 12.dp))
                }
                }
        }
    }

    if (parentPickerOpen) {
        QuickParentPickerDialog(
            snapshot = snapshot,
            selectedParentId = draft.parentId,
            onDismiss = { parentPickerOpen = false },
            onPick = { parentId ->
                parentPickerOpen = false
                applyDraft(draft.copy(parentId = parentId))
            },
        )
    }

    if (newCategoryOpen) {
        CategoryEditorDialog(
            initial = null,
            onDismiss = { newCategoryOpen = false },
            onSave = { name, colorHex ->
                newCategoryOpen = false
                scope.launch {
                    val created = runCatching {
                        categoryRepository.create(
                            id = UUID.randomUUID().toString(),
                            name = name,
                            colorHex = colorHex,
                            now = clock.nowMillis(),
                        )
                    }.onFailure {
                        Log.w(QUICK_CAPTURE_TAG, "Create category from quick capture failed", it)
                    }.getOrNull()
                    if (created != null) {
                        applyDraft(draft.copy(categoryId = created.id))
                    } else {
                        submitError = "新建分类失败，请重试"
                    }
                }
            },
        )
    }
}

@Composable
private fun PrimaryActionButton(
    text: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val colors = StardustTheme.colors
    Box(
        modifier = Modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(if (enabled) colors.accentPrimary else colors.surfaceElevated)
            .border(
                width = stardustHairline(),
                color = if (enabled) colors.accentPrimary else colors.hairline,
                shape = RoundedCornerShape(8.dp),
            )
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 20.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = StardustType.bodyCompact,
            color = if (enabled) colors.onAccent else colors.textMuted,
        )
    }
}

/**
 * Flat parent picker for a not-yet-created star. There is no self/descendant to
 * exclude yet; picking an existing node can never introduce a cycle. Pushing
 * the list is only O(V); the actual re-validation happens in Room on insert and
 * a missing parent is reported inline before submit.
 */
@Composable
private fun QuickParentPickerDialog(
    snapshot: StarRenderSnapshot,
    selectedParentId: String?,
    onDismiss: () -> Unit,
    onPick: (String?) -> Unit,
) {
    val colors = StardustTheme.colors
    Dialog(onDismissRequest = onDismiss) {
        SheetCard {
            Column(
                modifier = Modifier
                    .heightIn(max = 460.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                Text("选择父星", style = StardustType.pageTitle, color = colors.textPrimary)
                InlineNote(
                    "不选即根星；新星只能挂到已有星下，不会形成环。",
                    modifier = Modifier.padding(top = 4.dp),
                )
                Spacer(Modifier.height(8.dp))
                ActionButton(
                    text = "不挂父星（根星）",
                    enabled = selectedParentId != null,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = { onPick(null) },
                )
                for (candidate in snapshot.nodes) {
                    if (candidate.id == selectedParentId) continue
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clickable(role = Role.Button) { onPick(candidate.id) }
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(colors.tickMuted),
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = candidate.shortTitle.ifEmpty { "未命名" },
                            style = StardustType.body,
                            color = colors.textPrimary,
                            modifier = Modifier.weight(1f),
                        )
                        InlineNote("${candidate.descendantCount} 后代")
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    ActionButton(text = "取消", onClick = onDismiss)
                }
            }
        }
    }
}
