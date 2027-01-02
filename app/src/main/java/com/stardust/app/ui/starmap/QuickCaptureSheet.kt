package com.stardust.app.ui.starmap

import android.util.Log
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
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
import androidx.compose.ui.graphics.Color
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
import com.stardust.app.ui.theme.StarSpectrum
import com.stardust.app.ui.theme.StardustTheme
import com.stardust.app.ui.theme.StardustType
import com.stardust.app.ui.theme.StardustPrimaryCSpec
import com.stardust.app.ui.theme.blendSrgb
import com.stardust.app.ui.theme.controlDisabledInk
import com.stardust.app.ui.theme.controlOutline
import com.stardust.app.ui.theme.displaySwatchColor
import com.stardust.app.ui.theme.formCPressAnimationSpec
import com.stardust.app.ui.theme.inputFocusBorder
import com.stardust.app.ui.theme.primaryCDisabledBorder
import com.stardust.app.ui.theme.primaryCDisabledFill
import com.stardust.app.ui.theme.primaryCDisabledInk
import com.stardust.app.ui.theme.primaryCEnabledBorder
import com.stardust.app.ui.theme.primaryCEnabledFill
import com.stardust.app.ui.theme.primaryCEnabledInk
import com.stardust.app.ui.theme.primaryCPressedBorder
import com.stardust.app.ui.theme.primaryCPressedFill
import com.stardust.app.ui.theme.primaryCPressedInk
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
    onValidateRoles: ((mother: Boolean, whisper: Boolean) -> String?)? = null,
    defaultCategoryId: String? = null,
    motionEnabled: Boolean = true,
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

    // 独立设置里的「快速记录默认分类」：仅当草稿是全新空白草稿且该分类
    // 仍然存在时预选；已经动过的草稿（用户可能主动选了「未分类」）不覆盖。
    LaunchedEffect(categories, defaultCategoryId) {
        val preferred = defaultCategoryId ?: return@LaunchedEffect
        if (draft.categoryId == null && draft == QuickCaptureDraft() &&
            categories.any { it.id == preferred }
        ) {
            applyDraft(draft.copy(categoryId = preferred))
        }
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
                        enabled = !submitting && draft.content.isNotBlank(),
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
                // 三栏对称：左「收起」纯文字无框 / 居中标题 / 右唯一形式 C「落星」。
                // 主操作常驻顶栏，键盘弹出时也在 IME 之上可达。
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier.weight(1f),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        Box(
                            modifier = Modifier
                                .heightIn(min = StardustPrimaryCSpec.TOUCH_TARGET_DP.dp)
                                .clickable(
                                    enabled = !submitting,
                                    role = Role.Button,
                                    onClick = onDismiss,
                                )
                                .padding(horizontal = 8.dp),
                            contentAlignment = Alignment.CenterStart,
                        ) {
                            Text(
                                text = "收起",
                                style = StardustType.bodyCompact,
                                color = if (submitting) colors.controlDisabledInk else colors.textPrimary,
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                    }
                    Text(
                        text = "落一颗新星",
                        style = StardustType.pageTitle,
                        color = colors.textPrimary,
                        maxLines = 1,
                        softWrap = false,
                    )
                    Box(
                        modifier = Modifier.weight(1f),
                        contentAlignment = Alignment.CenterEnd,
                    ) {
                        PrimaryActionButton(
                            text = if (submitting) "落星中…" else "落星",
                            enabled = !submitting && draft.content.isNotBlank(),
                            motionEnabled = motionEnabled,
                            onClick = { submit() },
                        )
                    }
                }
                // Header (title + 收起/落星) stays pinned; only the body scrolls.
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp)
                        .padding(bottom = 12.dp),
                ) {
                SectionLabel("正文")
                val inputInteraction = remember { MutableInteractionSource() }
                val inputFocused by inputInteraction.collectIsFocusedAsState()
                BasicTextField(
                    value = draft.content,
                    onValueChange = { text ->
                        applyDraft(draft.copy(content = text))
                    },
                    interactionSource = inputInteraction,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 64.dp, max = 148.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(colors.surfaceRecessed)
                        .border(
                            width = if (error != null || inputFocused) 1.dp else stardustHairline(),
                            color = when {
                                error != null -> colors.dangerMuted
                                inputFocused -> colors.inputFocusBorder
                                else -> colors.controlOutline
                            },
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
                        Spacer(Modifier.height(6.dp))
                    } else {
                        SectionLabel("角色 · 互斥")
                    }
                    StarRoleRow(
                        motherSelected = draft.isMother,
                        whisperSelected = draft.isWhisper,
                        onMotherChange = {},
                        onWhisperChange = {},
                        onValidateRoleChange = onValidateRoles,
                        onValidationError = { submitError = it },
                        onRoleToggle = { nextMother, nextWhisper ->
                            if (!submitting) {
                                applyDraft(draft.copy(isMother = nextMother, isWhisper = nextWhisper))
                            }
                        },
                    )
                }

                if (!compact) {
                SectionLabel("分类")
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
                            dot = colors.displaySwatchColor(
                                parseCategoryColorHex(category.colorHex) ?: StarSpectrum.Uncategorized,
                            ),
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

                SectionLabel("父星")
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

                SectionLabel("状态")
                val statusTint = colors.displaySwatchColor(
                    draft.categoryId
                        ?.let { id -> categories.firstOrNull { it.id == id }?.colorHex }
                        ?.let(::parseCategoryColorHex)
                        ?: colors.starUncategorized,
                )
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
                            dot = statusTint,
                            icon = statusConfig.icon(status),
                            onClick = { applyDraft(draft.copy(status = status)) },
                        )
                    }
                }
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
    motionEnabled: Boolean = true,
    onClick: () -> Unit,
) {
    val colors = StardustTheme.colors
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val pressTarget = if (enabled && pressed) 1f else 0f
    val pressProgress by animateFloatAsState(
        targetValue = pressTarget,
        animationSpec = formCPressAnimationSpec(motionEnabled, pressTarget > 0f),
        label = "capturePrimaryPress",
    )
    // 三级终局主按钮（形式 C · 落星）：纯文字无圆点/无图标，低饱和钢蓝实底（夜视暗红），
    // 非夜视按压向画布压暗 12%，夜视保留提亮；禁用为透明底 + 不透明弱描边 + 可读暗红/ muted 字。
    val shape = RoundedCornerShape(8.dp)
    val fill = if (!enabled) {
        colors.primaryCDisabledFill
    } else {
        blendSrgb(colors.primaryCEnabledFill, colors.primaryCPressedFill, pressProgress)
    }
    val outline = if (!enabled) {
        colors.primaryCDisabledBorder
    } else {
        blendSrgb(colors.primaryCEnabledBorder, colors.primaryCPressedBorder, pressProgress)
    }
    val labelColor = if (!enabled) {
        colors.primaryCDisabledInk
    } else {
        blendSrgb(colors.primaryCEnabledInk, colors.primaryCPressedInk, pressProgress)
    }
    Box(
        modifier = Modifier
            .heightIn(min = StardustPrimaryCSpec.TOUCH_TARGET_DP.dp)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onClick = onClick,
            )
            // 48dp 热区包住 36dp 视觉实底（上下各 6dp 透明按压区）。
            .padding(vertical = ((StardustPrimaryCSpec.TOUCH_TARGET_DP - StardustPrimaryCSpec.VISUAL_HEIGHT_DP) / 2).dp)
            .height(StardustPrimaryCSpec.VISUAL_HEIGHT_DP.dp)
            .clip(shape)
            .background(fill, shape)
            .border(
                width = 1.dp,
                color = outline,
                shape = shape,
            )
            .padding(horizontal = 20.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = StardustType.bodyCompact,
            color = labelColor,
            maxLines = 1,
            softWrap = false,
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
