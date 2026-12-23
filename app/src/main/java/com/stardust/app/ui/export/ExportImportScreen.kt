package com.stardust.app.ui.export

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.stardust.app.core.time.AppClock
import com.stardust.app.core.export.ExportArtifact
import com.stardust.app.core.export.ExportFormat
import com.stardust.app.core.export.ExportRequest
import com.stardust.app.core.export.ImportConflictPolicy
import com.stardust.app.core.export.ImportValidation
import com.stardust.app.core.export.JsonBackupExportAdapter
import com.stardust.app.core.export.MarkdownExportAdapter
import com.stardust.app.core.export.OfflineHtmlExportAdapter
import com.stardust.app.data.local.entity.CategoryEntity
import com.stardust.app.data.local.entity.FocusSessionEntity
import com.stardust.app.data.local.entity.StarEntity
import com.stardust.app.data.repository.ImportApplyResult
import com.stardust.app.data.repository.ImportRepository
import com.stardust.app.ui.components.StardustIconButton
import com.stardust.app.ui.icons.StardustIcons
import com.stardust.app.ui.starmap.ActionButton
import com.stardust.app.ui.starmap.ChoiceChip
import com.stardust.app.ui.starmap.InlineNote
import com.stardust.app.ui.starmap.SheetCard
import com.stardust.app.ui.theme.StardustTheme
import com.stardust.app.ui.theme.StardustType
import com.stardust.app.ui.theme.stardustHairline
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val TAG = "ExportImportScreen"
private const val MAX_BACKUP_CHARS = 5_000_000

/**
 * Offline export and JSON restore. Exports go through the system document
 * creator; imports are read, decoded and previewed (read-only) before the user
 * confirms the single transactional apply.
 */
@Composable
fun ExportImportScreen(
    stars: List<StarEntity>,
    categories: List<CategoryEntity>,
    focusSessions: List<FocusSessionEntity>,
    importRepository: ImportRepository,
    clock: AppClock,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = StardustTheme.colors
    val icons = StardustIcons
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val markdownAdapter = remember { MarkdownExportAdapter() }
    val jsonAdapter = remember { JsonBackupExportAdapter() }
    val htmlAdapter = remember { OfflineHtmlExportAdapter() }

    var busy by remember { mutableStateOf(false) }
    var pendingArtifact by remember { mutableStateOf<ExportArtifact?>(null) }
    var successMessage by remember { mutableStateOf<String?>(null) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    var importText by remember { mutableStateOf<String?>(null) }
    var importName by remember { mutableStateOf<String?>(null) }
    var importNonce by remember { mutableIntStateOf(0) }
    var policy by remember { mutableStateOf(ImportConflictPolicy.SKIP) }
    var validation by remember { mutableStateOf<ImportValidation?>(null) }

    val createDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        val artifact = pendingArtifact
        val uri = result.data?.data
        if (result.resultCode == Activity.RESULT_OK && artifact != null && uri != null) {
            scope.launch {
                try {
                    withContext(Dispatchers.IO) { writeExport(context, uri, artifact) }
                    successMessage = "已导出 ${artifact.fileName}"
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "Write export failed", e)
                    errorMessage = "写入失败，请重试"
                } finally {
                    pendingArtifact = null
                    busy = false
                }
            }
        } else {
            pendingArtifact = null
            busy = false
        }
    }

    val openDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            scope.launch {
                busy = true
                successMessage = null
                errorMessage = null
                validation = null
                importText = null
                importName = null
                try {
                    val (text, name) = withContext(Dispatchers.IO) {
                        readBackupText(context, uri) to queryDisplayName(context, uri)
                    }
                    policy = ImportConflictPolicy.SKIP
                    importText = text
                    importName = name ?: "所选 JSON 备份"
                    importNonce += 1
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "Read backup failed", e)
                    errorMessage = e.message?.takeIf { it.isNotBlank() } ?: "读取备份失败，请重试"
                } finally {
                    busy = false
                }
            }
        }
    }

    LaunchedEffect(importNonce, policy) {
        val text = importText ?: return@LaunchedEffect
        validation = null
        validation = try {
            withContext(Dispatchers.Default) { importRepository.preview(text, policy) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Import preview failed", e)
            ImportValidation.Rejected(listOf("预览失败，请检查备份内容后重试"))
        }
    }

    fun startExport(format: ExportFormat) {
        if (busy) return
        scope.launch {
            busy = true
            successMessage = null
            errorMessage = null
            val artifact = try {
                val request = ExportRequest(
                    stars = stars,
                    categories = categories,
                    generatedAtMillis = clock.nowMillis(),
                    focusSessions = focusSessions,
                )
                when (format) {
                    ExportFormat.MARKDOWN -> markdownAdapter.export(request)
                    ExportFormat.JSON -> jsonAdapter.export(request)
                    ExportFormat.OFFLINE_HTML -> htmlAdapter.export(request)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Render export failed", e)
                null
            }
            if (artifact == null) {
                busy = false
                errorMessage = "导出生成失败，请重试"
                return@launch
            }
            pendingArtifact = artifact
            try {
                createDocumentLauncher.launch(
                    Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                        addCategory(Intent.CATEGORY_OPENABLE)
                        type = artifact.mimeType
                        putExtra(Intent.EXTRA_TITLE, artifact.fileName)
                    },
                )
            } catch (e: Exception) {
                Log.w(TAG, "Open create-document picker failed", e)
                pendingArtifact = null
                busy = false
                errorMessage = "无法打开系统文件选择器，请重试"
            }
        }
    }

    fun applyImport() {
        val text = importText ?: return
        val preview = (validation as? ImportValidation.Ready)?.preview ?: return
        if (busy || !preview.canApply) return
        scope.launch {
            busy = true
            successMessage = null
            errorMessage = null
            try {
                when (
                    val result = withContext(Dispatchers.Default) {
                        importRepository.apply(text, policy, clock.nowMillis())
                    }
                ) {
                    is ImportApplyResult.Applied -> {
                        successMessage = "导入完成：星点新增 ${result.importedStars}、覆盖 ${result.overwrittenStars}、" +
                            "跳过 ${result.skippedStars}；分类新增 ${result.insertedCategories}、覆盖 ${result.overwrittenCategories}。"
                        importText = null
                        importName = null
                        validation = null
                    }
                    is ImportApplyResult.Rejected -> {
                        errorMessage = result.errors.joinToString("\n")
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Import apply failed", e)
                errorMessage = "导入失败，未写入任何数据，请重试"
            } finally {
                busy = false
            }
        }
    }

    BackHandler {
        if (!busy) onBack()
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.backgroundTop)
            .statusBarsPadding(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
                .padding(start = 8.dp, end = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            StardustIconButton(
                icon = icons.Back,
                contentDescription = "返回星图",
                onClick = { if (!busy) onBack() },
                enabled = !busy,
            )
            Spacer(Modifier.width(4.dp))
            Text(
                text = "导入 / 导出",
                style = StardustType.pageTitle,
                color = colors.textPrimary,
            )
            Spacer(Modifier.weight(1f))
            InlineNote("${stars.size} 颗 · ${categories.size} 分类")
        }
        HorizontalDivider(color = colors.hairline, thickness = stardustHairline())

        Column(
            modifier = Modifier
                .fillMaxSize()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(
                text = "导出离线文件",
                style = StardustType.pageTitle,
                color = colors.textPrimary,
            )
            InlineNote("生成只读文件，通过系统文件选择器保存到本机。不联网、不上传。")
            SheetCard {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ActionButton(
                        text = "导出 Markdown 大纲",
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !busy,
                        onClick = { startExport(ExportFormat.MARKDOWN) },
                    )
                    ActionButton(
                        text = "导出 JSON 备份",
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !busy,
                        onClick = { startExport(ExportFormat.JSON) },
                    )
                    ActionButton(
                        text = "导出离线 HTML 快照",
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !busy,
                        onClick = { startExport(ExportFormat.OFFLINE_HTML) },
                    )
                    InlineNote(
                        "JSON 备份归档星点、分类与专注记录；导入仅恢复星点与分类，" +
                            "专注记录不参与导入，仅随备份留存。MD / HTML 适合阅读与归档。",
                    )
                }
            }

            errorMessage?.let { message ->
                Text(
                    text = message,
                    style = StardustType.numericMeta,
                    color = colors.dangerText,
                )
            }
            successMessage?.let { message ->
                Text(
                    text = message,
                    style = StardustType.numericMeta,
                    color = colors.textPrimary,
                )
            }

            HorizontalDivider(color = colors.hairline, thickness = stardustHairline())

            Text(
                text = "导入 JSON 备份",
                style = StardustType.pageTitle,
                color = colors.textPrimary,
            )
            InlineNote("先读取并预览，再确认写入；预览不会修改现有星点、分类或专注记录。")
            ActionButton(
                text = if (importText == null) "选择 JSON 备份" else "重新选择 JSON 备份",
                modifier = Modifier.fillMaxWidth(),
                enabled = !busy,
                onClick = { openDocumentLauncher.launch(arrayOf("*/*")) },
            )

            if (importText != null) {
                SheetCard {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = "导入预览",
                                style = StardustType.pageTitle,
                                color = colors.textPrimary,
                            )
                            Spacer(Modifier.weight(1f))
                            InlineNote(importName ?: "JSON 备份")
                        }
                        when (val current = validation) {
                            null -> InlineNote("正在校验备份…")
                            is ImportValidation.Rejected -> {
                                Text(
                                    text = "这份备份暂时无法导入：",
                                    style = StardustType.numericMeta,
                                    color = colors.dangerText,
                                )
                                current.errors.forEach { error ->
                                    Text(
                                        text = "· $error",
                                        style = StardustType.numericMeta,
                                        color = colors.dangerText,
                                    )
                                }
                            }
                            is ImportValidation.Ready -> {
                                val preview = current.preview
                                InlineNote(
                                    "${preview.starCount} 颗星点 · ${preview.categoryCount} 个分类 · 冲突 ${preview.conflictCount} 项",
                                )
                                InlineNote(
                                    "悬空父星 ${preview.danglingParentCount} 颗将提为根星；缺失分类 ${preview.missingCategoryCount} 颗将置为未分类。",
                                )
                                preview.issues.forEach { issue ->
                                    Text(
                                        text = "· $issue",
                                        style = StardustType.numericMeta,
                                        color = colors.dangerText,
                                    )
                                }
                                Text(
                                    text = "冲突策略",
                                    style = StardustType.constellationLabel,
                                    color = colors.textMuted,
                                )
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    ImportConflictPolicy.entries.forEach { option ->
                                        ChoiceChip(
                                            label = policyLabel(option),
                                            selected = policy == option,
                                            onClick = { if (!busy) policy = option },
                                        )
                                    }
                                }
                                InlineNote(policyExplanation(policy))
                                if (!preview.canApply) {
                                    Text(
                                        text = "当前预览存在阻断问题，无法写入；请调整策略或修正备份。",
                                        style = StardustType.numericMeta,
                                        color = colors.dangerText,
                                    )
                                }
                                ActionButton(
                                    text = if (busy) "正在写入…" else "确认导入",
                                    modifier = Modifier.fillMaxWidth(),
                                    enabled = preview.canApply && !busy,
                                    onClick = { applyImport() },
                                )
                            }
                        }
                    }
                }
            }

            InlineNote("导入在一个数据库事务内完成；出现循环引用或校验失败时不会写入任何数据。")
        }
    }
}

private fun policyLabel(policy: ImportConflictPolicy): String = when (policy) {
    ImportConflictPolicy.SKIP -> "跳过已存在"
    ImportConflictPolicy.OVERWRITE -> "覆盖更新"
    ImportConflictPolicy.REGENERATE_IDS -> "重生成 UUID"
}

private fun policyExplanation(policy: ImportConflictPolicy): String = when (policy) {
    ImportConflictPolicy.SKIP ->
        "跳过已存在：保留库中同 ID 的星点与分类，只新增备份里独有的部分。"
    ImportConflictPolicy.OVERWRITE ->
        "覆盖更新：同 ID 的星点与分类以备份为准；缺失的父星或分类引用会置空。"
    ImportConflictPolicy.REGENERATE_IDS ->
        "重生成 UUID：所有导入星点与分类都使用新 ID 追加，父子关系会同步重映射。"
}

private fun readBackupText(context: Context, uri: Uri): String {
    val stream = context.contentResolver.openInputStream(uri)
        ?: error("无法读取所选文件")
    return stream.bufferedReader(Charsets.UTF_8).use { reader ->
        val out = StringBuilder()
        val buffer = CharArray(8_192)
        var total = 0
        while (true) {
            val count = reader.read(buffer)
            if (count < 0) break
            total += count
            if (total > MAX_BACKUP_CHARS) error("备份文件超过 5 MB 上限")
            out.append(buffer, 0, count)
        }
        val raw = out.toString()
        if (raw.startsWith('\uFEFF')) raw.substring(1) else raw
    }
}

private fun queryDisplayName(context: Context, uri: Uri): String? =
    runCatching {
        context.contentResolver.query(
            uri,
            arrayOf(OpenableColumns.DISPLAY_NAME),
            null,
            null,
            null,
        )?.use { cursor ->
            if (cursor.moveToFirst()) {
                val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (index >= 0) cursor.getString(index)?.takeIf { it.isNotBlank() } else null
            } else {
                null
            }
        }
    }.getOrNull()

private fun writeExport(context: Context, uri: Uri, artifact: ExportArtifact) {
    val stream = context.contentResolver.openOutputStream(uri, "w")
        ?: error("无法打开保存位置")
    stream.use { output ->
        output.write(artifact.content.toByteArray(Charsets.UTF_8))
        output.flush()
    }
}
