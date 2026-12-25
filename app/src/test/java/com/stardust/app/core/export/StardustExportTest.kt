package com.stardust.app.core.export

import com.stardust.app.data.local.entity.CategoryEntity
import com.stardust.app.data.local.entity.FocusSessionEntity
import com.stardust.app.data.local.entity.StarEntity
import com.stardust.app.data.local.entity.StarStatus
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class StardustExportTest {
    private fun star(
        id: String,
        created: Long,
        content: String = id,
        parent: String? = null,
        category: String? = null,
        status: StarStatus = StarStatus.RAW,
        landedAt: Long? = null,
        version: Int = 1,
        posX: Double = 0.0,
        posY: Double = 0.0,
        manual: Boolean = false,
        constellation: String? = null,
        attachmentMeta: String = StarEntity.DEFAULT_ATTACHMENT_META_JSON,
        externalRef: String? = null,
        debugSeed: Boolean = false,
        last: Long = created,
    ) = StarEntity(
        id = id,
        content = content,
        categoryId = category,
        parentId = parent,
        constellationName = constellation,
        status = status,
        posX = posX,
        posY = posY,
        isManualPos = manual,
        version = version,
        createdAt = created,
        updatedAt = created,
        lastInteractedAt = last,
        landedAt = landedAt,
        attachmentMetaJson = attachmentMeta,
        externalRef = externalRef,
        isDebugSeed = debugSeed,
    )

    private fun category(
        id: String,
        name: String = id,
        color: String = "#DFC088",
        sort: Int = 0,
        created: Long = 1,
    ) = CategoryEntity(id, name, color, sort, created)

    private fun request(
        stars: List<StarEntity> = emptyList(),
        categories: List<CategoryEntity> = emptyList(),
        sessions: List<FocusSessionEntity> = emptyList(),
        generatedAt: Long = 1_700_000_000_000L,
    ) = ExportRequest(stars, categories, generatedAt, sessions)

    @Test
    fun json_roundTripsEscapesAndNestedValues() {
        val value = JsonValue.Obj(
            linkedMapOf(
                "text" to JsonValue.Str("line1\nline2 \"quote\" \\ slash 😀 \u0001"),
                "number" to JsonValue.Num(12.5),
                "flag" to JsonValue.Bool(true),
                "nothing" to JsonValue.Null,
                "array" to JsonValue.Arr(listOf(JsonValue.Num(1.0), JsonValue.Str("x"))),
                "empty" to JsonValue.Obj(emptyMap()),
            ),
        )
        val compact = StardustJson.stringify(value)
        val pretty = StardustJson.stringify(value, pretty = true)
        assertEquals(value, StardustJson.parse(compact))
        assertEquals(value, StardustJson.parse(pretty))
        assertTrue(pretty.contains("\n"))
        assertFalse(compact.contains("\n"))
    }

    @Test
    fun json_rejectsMalformedDuplicateKeyNonFiniteNumbersAndExcessDepth() {
        val tooDeep = "[".repeat(65) + "]".repeat(65)
        listOf(
            "{}{}",
            "{\"a\":1,\"a\":2}",
            "[1,]",
            "{\"a\":NaN}",
            "\"unterminated",
            "{\"a\":1e999}",
            tooDeep,
        ).forEach { bad ->
            assertThrows(JsonParseException::class.java) { StardustJson.parse(bad) }
        }
        assertThrows(IllegalArgumentException::class.java) {
            StardustJson.stringify(JsonValue.Num(Double.POSITIVE_INFINITY))
        }
    }

    @Test
    fun backupCodec_roundTripsAllEntityFields() {
        val payload = BackupPayload(
            exportedAtMillis = 1_700_000_000_123L,
            categories = listOf(category("c1", "工作", "#DFC088", sort = 1, created = 5)),
            stars = listOf(
                star(
                    id = "root",
                    created = 100,
                    content = "根 \"星\"\n第二行 🌱",
                    category = "c1",
                    constellation = "猎户",
                    manual = true,
                    posX = 0.25,
                    posY = -0.75,
                    version = 4,
                    attachmentMeta = "{\"schema\":1,\"items\":[{\"kind\":\"text\"}]}",
                    externalRef = "ref-1",
                    debugSeed = true,
                    last = 120,
                ),
                star(
                    id = "child",
                    created = 200,
                    parent = "root",
                    category = "c1",
                    status = StarStatus.LANDED,
                    landedAt = 250,
                    version = 2,
                    last = 260,
                ),
            ),
            focusSessions = listOf(
                FocusSessionEntity(
                    id = "f1",
                    startedAt = 300,
                    endedAt = 900,
                    plannedMinutes = 25,
                    actualMinutes = 10,
                    completed = false,
                    focusCategoryId = "c1",
                    starsCreatedCount = 2,
                    airplaneModeAtStart = true,
                ),
            ),
        )
        val text = StardustBackupCodec.encode(payload)
        assertTrue(text.contains("\"schemaVersion\": 1"))
        assertEquals(BackupDecodeResult.Success(payload), StardustBackupCodec.decode(text))
    }

    @Test
    fun backupCodec_missingOptionalSessionsMeansEmpty() {
        val minimal = """{"schema":"stardust.backup","schemaVersion":1,"exportedAt":42,"stars":[],"categories":[]}"""
        val decoded = StardustBackupCodec.decode(minimal)
        assertTrue(decoded is BackupDecodeResult.Success)
        val payload = (decoded as BackupDecodeResult.Success).payload
        assertEquals(42L, payload.exportedAtMillis)
        assertTrue(payload.stars.isEmpty())
        assertTrue(payload.categories.isEmpty())
        assertTrue(payload.focusSessions.isEmpty())
    }

    @Test
    fun backupCodec_rejectsWrongVersionDuplicateIdsBadStatusAndBadFields() {
        val good = BackupPayload(
            exportedAtMillis = 42,
            stars = listOf(star("same", 1)),
            categories = listOf(category("c1", name = "工作")),
        )
        val encoded = StardustBackupCodec.encode(good)
        fun failure(json: String): List<String> {
            val result = StardustBackupCodec.decode(json)
            assertTrue("expected Failure, got $result", result is BackupDecodeResult.Failure)
            return (result as BackupDecodeResult.Failure).errors
        }

        assertTrue(failure(encoded.replace("\"schemaVersion\": 1", "\"schemaVersion\": 2")).single().contains("版本"))
        assertTrue(failure(encoded.replace("\"schema\": \"stardust.backup\"", "\"schema\": \"other\"")).single().contains("格式"))
        assertTrue(failure(encoded.replace("\"status\": \"RAW\"", "\"status\": \"BOGUS\"")).single().contains("status"))
        assertTrue(failure("{\"schema\":\"stardust.backup\"}").isNotEmpty())

        val duplicateStars = good.copy(stars = listOf(star("same", 1), star("same", 2)))
        assertTrue(failure(StardustBackupCodec.encode(duplicateStars)).any { it.contains("重复") })

        val invalidFields = good.copy(
            stars = listOf(star("bad", 1, version = 0, posX = Double.NaN)),
            categories = listOf(category("c1", name = "  ")),
            focusSessions = listOf(FocusSessionEntity(id = "f", startedAt = 1, plannedMinutes = -1)),
        )
        assertThrows(IllegalArgumentException::class.java) { StardustBackupCodec.encode(invalidFields) }
        val negativeOnly = invalidFields.copy(
            stars = listOf(star("bad", 1, version = 0)),
            focusSessions = listOf(FocusSessionEntity(id = "f", startedAt = 1, plannedMinutes = -1)),
        )
        val errors = failure(StardustBackupCodec.encode(negativeOnly))
        assertTrue(errors.any { it.contains("version") })
        assertTrue(errors.any { it.contains("name") })
        assertTrue(errors.any { it.contains("plannedMinutes") })
    }

    @Test
    fun exportTree_ordersRootsAndChildrenChronologically_andNeverDropsCycleNodes() {
        val ordered = ExportTree.orderedRows(
            listOf(
                star("r2", 20),
                star("r1", 10),
                star("c2", 40, parent = "r1"),
                star("g1", 50, parent = "c1"),
                star("c1", 30, parent = "r1"),
            ),
        )
        assertEquals(listOf("r1", "c1", "g1", "c2", "r2"), ordered.map { it.star.id })
        assertEquals(listOf(0, 1, 2, 1, 0), ordered.map { it.depth })

        val cyclic = ExportTree.orderedRows(
            listOf(
                star("root", 0),
                star("a", 1, parent = "b"),
                star("b", 2, parent = "a"),
                star("self", 3, parent = "self"),
            ),
        )
        assertEquals(listOf("root", "self", "a", "b"), cyclic.map { it.star.id })
        assertEquals(cyclic.map { it.star.id }.toSet().size, cyclic.size)
        assertTrue(ExportTree.orderedRows(emptyList()).isEmpty())
    }

    @Test
    fun markdownAdapter_rendersIndentedTreeEscapesTextAndIndexesCategories() = runBlocking {
        val adapter = MarkdownExportAdapter()
        val artifact = adapter.export(
            request(
                stars = listOf(
                    star("root", 10, content = "根 [x]|*b*\n正文<tag> & _y_", category = "c1"),
                    star("child", 20, content = "子星", parent = "root", status = StarStatus.LANDED, landedAt = 30),
                ),
                categories = listOf(category("c1", "工作", "#DFC088", sort = 1)),
            ),
        )
        assertEquals(ExportFormat.MARKDOWN, artifact.format)
        assertEquals("text/markdown", artifact.mimeType)
        assertEquals("stardust-outline.md", artifact.fileName)
        assertTrue(artifact.content.startsWith("---\n"))
        assertTrue(artifact.content.contains("- [[根 ［x］｜*b*]] · 原星 · 工作 · `root`"))
        assertTrue(artifact.content.contains("    根 \\[x\\]\\|\\*b\\*"))
        assertTrue(artifact.content.contains("正文\\<tag\\> & \\_y\\_"))
        assertTrue(artifact.content.contains("  - [[子星]] · 已落地 · 未分类 · `child`"))
        assertTrue(artifact.content.contains("## 分类索引"))
        assertTrue(artifact.content.contains("- 工作 · `#DFC088` · 排序 1"))

        val empty = MarkdownExportAdapter().export(request())
        assertTrue(empty.content.contains("这份星图中还没有星点"))
        assertFalse(empty.content.contains("## 分类索引"))
    }

    @Test
    fun offlineHtml_escapesUserTextAndProducesBalancedNestedLists() = runBlocking {
        val artifact = OfflineHtmlExportAdapter().export(
            request(
                stars = listOf(
                    star("r", 1, content = "<script>alert(\"x\")</script> & 'q'", category = "c1"),
                    star("c", 2, content = "child", parent = "r"),
                    star("g", 3, content = "grand", parent = "c"),
                    star("s", 4, content = "sibling", parent = "r"),
                    star("next", 5, content = "next root"),
                ),
                categories = listOf(category("c1", "<b>工作</b>", "red;url(javascript:x)", sort = 2)),
                generatedAt = 0,
            ),
        )
        assertEquals(ExportFormat.OFFLINE_HTML, artifact.format)
        assertEquals("text/html", artifact.mimeType)
        assertEquals("stardust-snapshot.html", artifact.fileName)
        assertFalse(artifact.content.contains("<script>"))
        assertFalse(artifact.content.contains("<b>工作</b>"))
        assertTrue(artifact.content.contains("&lt;script&gt;alert(&quot;x&quot;)&lt;/script&gt; &amp; &#39;q&#39;"))
        assertTrue(artifact.content.contains("&lt;b&gt;工作&lt;/b&gt;"))
        assertTrue(artifact.content.contains("background:#758196"))
        assertFalse(artifact.content.contains("javascript:"))
        assertTrue(artifact.content.contains("Content-Security-Policy"))

        val tree = "<ul class=\"tree\">" + artifact.content
            .substringAfter("<ul class=\"tree\">")
            .substringBefore("<footer>")
        val stack = ArrayDeque<String>()
        Regex("<(/?)(ul|li)\\b[^>]*>").findAll(tree).forEach { match ->
            val tag = match.groupValues[2]
            if (match.groupValues[1].isEmpty()) {
                stack.addLast(tag)
            } else {
                assertTrue("unexpected closing </$tag> with stack=$stack in:\n$tree", stack.isNotEmpty())
                assertEquals("mismatched closing tag $tag in:\n$tree", tag, stack.removeLast())
            }
        }
        assertTrue("unclosed list tags: $stack", stack.isEmpty())
        assertEquals(5, Regex("<article class=\"star\">").findAll(tree).count())
        assertTrue(tree.contains("<ul>\n<li>"))
        assertTrue(tree.contains("</ul></li>"))

        val empty = OfflineHtmlExportAdapter().export(request())
        assertTrue(empty.content.contains("class=\"empty\""))
        assertFalse(empty.content.contains("class=\"tree\""))
    }

    @Test
    fun offlineHtml_tracksTheObsidianPaletteAndDropsRetiredValues() = runBlocking {
        val artifact = OfflineHtmlExportAdapter().export(request())
        val css = artifact.content.substringAfter("<style>").substringBefore("</style>")
        assertTrue(css.contains("background:#050607"))
        assertTrue(css.contains("color:#E9EBEF"))
        assertTrue(css.contains("color:#969DAA"))
        assertTrue(css.contains("color:#7E8694"))
        assertTrue(css.contains("background:#16181E"))
        assertTrue(css.contains("background:#101216"))
        assertTrue(css.contains("#FFFFFF12"))
        assertTrue(css.contains("#FFFFFF24"))
        // The template's own ink must not reuse the safeCssColor fallback hex.
        assertFalse(css.contains("#758196"))
        for (retired in listOf(
            "#07080B", "#101218", "#15171E", "#E8EAEE", "#8B92A0", "#C7CBD3",
            "rgba(255,255,255,.0",
        )) {
            assertFalse("retired value $retired still in the export template", css.contains(retired))
        }
    }

    @Test
    fun jsonBackupAdapter_roundTripsThroughCodec() = runBlocking {
        val artifact = JsonBackupExportAdapter().export(
            request(
                stars = listOf(star("s", 10, content = "备份")),
                categories = listOf(category("c", "分类")),
            ),
        )
        assertEquals(ExportFormat.JSON, artifact.format)
        assertEquals("application/json", artifact.mimeType)
        assertEquals("stardust-backup.json", artifact.fileName)
        val decoded = StardustBackupCodec.decode(artifact.content)
        assertTrue(decoded is BackupDecodeResult.Success)
        val payload = (decoded as BackupDecodeResult.Success).payload
        assertEquals(1_700_000_000_000L, payload.exportedAtMillis)
        assertEquals(listOf("s"), payload.stars.map { it.id })
        assertEquals(listOf("c"), payload.categories.map { it.id })
    }
}
