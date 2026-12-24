package com.stardust.app.core.export

import com.stardust.app.data.local.entity.CategoryEntity
import com.stardust.app.data.local.entity.StarEntity
import com.stardust.app.data.local.entity.StarStatus
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

/** Pure Markdown / JSON / offline-HTML exporters for the S6 export entry. */
class MarkdownExportAdapter : CreationExportAdapter {
    override val format: ExportFormat = ExportFormat.MARKDOWN

    override suspend fun export(request: ExportRequest): ExportArtifact {
        val categories = request.categories.associateBy { it.id }
        val rows = ExportTree.orderedRows(request.stars)
        val text = buildString {
            append("---\n")
            append("title: ").append(ExportText.yamlString("星记 · 星座大纲")).append('\n')
            append("schema: ").append(ExportText.yamlString("stardust.markdown.v1")).append('\n')
            append("exported_at: ").append(ExportText.yamlString(ExportText.formatUtc(request.generatedAtMillis))).append('\n')
            append("exported_at_ms: ").append(request.generatedAtMillis).append('\n')
            append("star_count: ").append(request.stars.size).append('\n')
            append("category_count: ").append(request.categories.size).append('\n')
            append("---\n\n")
            append("# 星记 · 星座大纲\n\n")
            append("> 每一行是一颗星点，缩进表示父子层级；[[短标题]] 为双向链接锚点。\n\n")
            if (rows.isEmpty()) {
                append("_这份星图中还没有星点。_\n")
            } else {
                for (row in rows) {
                    val star = row.star
                    val category = star.categoryId?.let(categories::get)?.name ?: "未分类"
                    val indent = "  ".repeat(row.depth)
                    append(indent)
                    append("- [[")
                    append(ExportText.wikiTarget(star.content))
                    append("]] · ")
                    append(ExportText.markdownInline(starStatusLabel(star.status)))
                    append(" · ")
                    append(ExportText.markdownInline(category))
                    append(" · `")
                    append(star.id)
                    append("`\n")
                    val body = star.content.trim()
                    if (body.isNotEmpty()) {
                        val bodyIndent = "  ".repeat(row.depth + 1) + "  "
                        append(bodyIndent)
                        append(ExportText.markdownBody(body).replace("\n", "  \n$bodyIndent"))
                        append('\n')
                    }
                }
            }
            if (request.categories.isNotEmpty()) {
                append("\n## 分类索引\n\n")
                for (category in request.categories.sortedWith(compareBy<CategoryEntity> { it.sortOrder }.thenBy { it.createdAt }.thenBy { it.id })) {
                    append("- ")
                    append(ExportText.markdownInline(category.name))
                    append(" · `")
                    append(category.colorHex)
                    append("` · 排序 ")
                    append(category.sortOrder)
                    append('\n')
                }
            }
        }
        return ExportArtifact(format, "stardust-outline.md", text)
    }
}

class JsonBackupExportAdapter : CreationExportAdapter {
    override val format: ExportFormat = ExportFormat.JSON

    override suspend fun export(request: ExportRequest): ExportArtifact {
        val payload = BackupPayload(
            exportedAtMillis = request.generatedAtMillis,
            stars = request.stars,
            categories = request.categories,
            focusSessions = request.focusSessions,
        )
        return ExportArtifact(format, "stardust-backup.json", StardustBackupCodec.encode(payload))
    }
}

class OfflineHtmlExportAdapter : CreationExportAdapter {
    override val format: ExportFormat = ExportFormat.OFFLINE_HTML

    override suspend fun export(request: ExportRequest): ExportArtifact {
        val categories = request.categories.sortedWith(
            compareBy<CategoryEntity> { it.sortOrder }.thenBy { it.createdAt }.thenBy { it.id },
        )
        val categoryMap = categories.associateBy { it.id }
        val rows = ExportTree.orderedRows(request.stars)
        val html = buildString {
            append("<!doctype html>\n<html lang=\"zh-CN\">\n<head>\n")
            append("<meta charset=\"utf-8\">\n")
            append("<meta name=\"viewport\" content=\"width=device-width, initial-scale=1\">\n")
            append("<meta http-equiv=\"Content-Security-Policy\" content=\"default-src 'none'; style-src 'unsafe-inline'\">\n")
            append("<title>星记 · 离线星图快照</title>\n")
            append("<style>\n")
            append(":root{color-scheme:dark}*{box-sizing:border-box}")
            append("body{margin:0;background:#07080B;color:#E8EAEE;font:15px/1.65 -apple-system,'Segoe UI','Noto Sans SC','Microsoft YaHei',sans-serif;padding:28px 18px 56px}")
            append("main{max-width:880px;margin:0 auto}header{border-bottom:1px solid rgba(255,255,255,.10);padding-bottom:20px;margin-bottom:24px}")
            append("h1{font-size:26px;font-weight:600;letter-spacing:.02em;margin:0 0 8px}p{margin:6px 0;color:#8B92A0}")
            append(".meta{font-size:12px;color:#758196;font-variant-numeric:tabular-nums}")
            append(".categories{display:flex;flex-wrap:wrap;gap:8px;margin:16px 0 0;padding:0;list-style:none}")
            append(".categories li{border:1px solid rgba(255,255,255,.09);background:#15171E;border-radius:8px;padding:6px 10px;font-size:12px}")
            append(".dot{display:inline-block;width:8px;height:8px;border-radius:50%;margin-right:6px;vertical-align:1px}")
            append(".tree,.tree ul{list-style:none;margin:0;padding:0}.tree{padding-left:2px}.tree ul{padding-left:22px;border-left:1px solid rgba(255,255,255,.07);margin-left:5px}")
            append(".tree>li{padding:10px 0}.tree ul>li{padding:8px 0 0 12px}")
            append(".star{border:1px solid rgba(255,255,255,.07);background:#101218;border-radius:10px;padding:12px 14px}")
            append(".title{font-weight:600;color:#E8EAEE}.badge{font-size:11px;color:#8B92A0;border:1px solid rgba(255,255,255,.09);border-radius:6px;padding:2px 6px;margin-left:8px}")
            append(".status{font-size:11px;color:#B85E58;margin-left:8px}.content{white-space:pre-wrap;color:#C7CBD3;margin:8px 0 0;overflow-wrap:anywhere}")
            append(".empty{color:#758196;border:1px dashed rgba(255,255,255,.12);border-radius:10px;padding:24px;text-align:center}")
            append("footer{margin-top:28px;padding-top:16px;border-top:1px solid rgba(255,255,255,.07);font-size:12px;color:#758196}")
            append("</style>\n</head>\n<body>\n<main>\n<header>\n")
            append("<h1>星记 · 离线星图快照</h1>\n")
            append("<p>离线只读备份，不加载脚本、远程字体或外部资源。</p>\n")
            append("<p class=\"meta\">导出于 ").append(ExportText.escapeHtml(ExportText.formatUtc(request.generatedAtMillis)))
            append(" · ").append(request.stars.size).append(" 颗星 · ").append(request.categories.size).append(" 个分类</p>\n")
            if (categories.isNotEmpty()) {
                append("<ul class=\"categories\">\n")
                for (category in categories) {
                    append("<li><span class=\"dot\" style=\"background:")
                    append(ExportText.safeCssColor(category.colorHex))
                    append("\"></span>")
                    append(ExportText.escapeHtml(category.name))
                    append("</li>\n")
                }
                append("</ul>\n")
            }
            append("</header>\n")
            if (rows.isEmpty()) {
                append("<div class=\"empty\">这份星图中还没有星点。</div>\n")
            } else {
                append("<ul class=\"tree\">\n")
                var previousDepth = 0
                for ((index, row) in rows.withIndex()) {
                    if (index == 0) {
                        append("<li>")
                    } else if (row.depth > previousDepth) {
                        repeat(row.depth - previousDepth) { append("<ul>\n<li>") }
                    } else {
                        append("</li>\n")
                        repeat(previousDepth - row.depth) { append("</ul></li>\n") }
                        append("<li>")
                    }
                    append("<article class=\"star\">")
                    append("<div><span class=\"title\">")
                    append(ExportText.escapeHtml(ExportTree.shortTitle(row.star.content)))
                    append("</span><span class=\"status\">")
                    append(ExportText.escapeHtml(starStatusLabel(row.star.status)))
                    append("</span>")
                    if (row.star.categoryId != null) {
                        val category = categoryMap[row.star.categoryId]
                        append("<span class=\"badge\">")
                        append(ExportText.escapeHtml(category?.name ?: "未分类"))
                        append("</span>")
                    } else {
                        append("<span class=\"badge\">未分类</span>")
                    }
                    append("</div>")
                    append("<div class=\"content\">")
                    append(ExportText.escapeHtml(row.star.content))
                    append("</div></article>")
                    previousDepth = row.depth
                }
                append("</li>\n")
                repeat(previousDepth) { append("</ul></li>\n") }
                append("</ul>\n")
            }
            append("<footer>星记 Stardust · schema v").append(StardustBackupSchema.VERSION).append("</footer>\n")
            append("</main>\n</body>\n</html>\n")
        }
        return ExportArtifact(format, "stardust-snapshot.html", html)
    }
}

internal fun starStatusLabel(status: StarStatus): String = when (status) {
    StarStatus.RAW -> "原星"
    StarStatus.INCUBATING -> "孵化"
    StarStatus.LANDED -> "已落地"
}

internal data class ExportTreeRow(val star: StarEntity, val depth: Int)

internal object ExportTree {
    fun shortTitle(content: String): String {
        val firstLine = content.lineSequence().firstOrNull { it.isNotBlank() }?.trim().orEmpty()
        if (firstLine.isEmpty()) return "未命名星点"
        val count = firstLine.codePointCount(0, firstLine.length)
        if (count <= 13) return firstLine
        return firstLine.substring(0, firstLine.offsetByCodePoints(0, 13)) + "…"
    }

    /** Iterative pre-order; orphans and cycle leftovers become roots, never dropped. */
    fun orderedRows(stars: List<StarEntity>): List<ExportTreeRow> {
        if (stars.isEmpty()) return emptyList()
        val ordered = stars.sortedWith(compareBy<StarEntity> { it.createdAt }.thenBy { it.id })
        val ids = ordered.mapTo(HashSet()) { it.id }
        val children = ordered.groupBy { star -> star.parentId?.takeIf { it != star.id && it in ids } }
        val visited = HashSet<String>()
        val rows = ArrayList<ExportTreeRow>(ordered.size)
        val stack = ArrayDeque<Pair<StarEntity, Int>>()
        fun pushRoots() {
            ordered.asReversed().forEach { star ->
                val parent = star.parentId
                if ((parent == null || parent == star.id || parent !in ids) && star.id !in visited) {
                    stack.addLast(star to 0)
                }
            }
        }
        fun drain() {
            while (stack.isNotEmpty()) {
                val (star, depth) = stack.removeLast()
                if (!visited.add(star.id)) continue
                rows += ExportTreeRow(star, depth)
                val kids = children[star.id].orEmpty().filter { it.id !in visited }
                for (index in kids.indices.reversed()) stack.addLast(kids[index] to depth + 1)
            }
        }
        pushRoots()
        drain()
        if (rows.size < ordered.size) {
            ordered.asReversed().forEach { star ->
                if (star.id !in visited) stack.addLast(star to 0)
            }
            drain()
        }
        return rows
    }
}

internal object ExportText {
    fun yamlString(value: String): String = StardustJson.stringify(JsonValue.Str(value))

    fun formatUtc(millis: Long): String = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss 'UTC'")
        .withZone(ZoneOffset.UTC)
        .format(Instant.ofEpochMilli(millis))

    fun wikiTarget(content: String): String = shortTitle(content)
        .replace("|", "｜")
        .replace("[", "［")
        .replace("]", "］")
        .replace("\n", " ")

    private fun shortTitle(content: String): String = ExportTree.shortTitle(content)

    fun markdownInline(value: String): String = escapeMarkdown(value.replace('\n', ' ').trim())

    fun markdownBody(value: String): String = value.split('\n').joinToString("\n") { line ->
        escapeMarkdown(line)
    }

    private fun escapeMarkdown(value: String): String = buildString(value.length + 8) {
        for (ch in value) {
            when (ch) {
                '\\', '`', '*', '_', '[', ']', '<', '>', '#', '|' -> append('\\').append(ch)
                else -> append(ch)
            }
        }
    }

    fun escapeHtml(value: String): String = buildString(value.length + 16) {
        for (ch in value) {
            when (ch) {
                '&' -> append("&amp;")
                '<' -> append("&lt;")
                '>' -> append("&gt;")
                '"' -> append("&quot;")
                '\'' -> append("&#39;")
                else -> append(ch)
            }
        }
    }

    fun safeCssColor(value: String): String {
        val trimmed = value.trim()
        return if (Regex("^#([0-9a-fA-F]{3}|[0-9a-fA-F]{6}|[0-9a-fA-F]{8})$").matches(trimmed)) {
            trimmed
        } else {
            "#758196"
        }
    }
}
