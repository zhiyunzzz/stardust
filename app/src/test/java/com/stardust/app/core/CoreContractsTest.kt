package com.stardust.app.core

import com.stardust.app.core.capture.AttachmentMeta
import com.stardust.app.core.capture.CapturePayload
import com.stardust.app.core.capture.CaptureSource
import com.stardust.app.core.export.ExportArtifact
import com.stardust.app.core.export.ExportFormat
import com.stardust.app.core.export.ExportRequest
import com.stardust.app.core.export.ImportConflictPolicy
import com.stardust.app.core.export.ImportPreview
import com.stardust.app.core.export.ImportValidation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pure JVM contract checks for the S1c `core/capture` and `core/export` skeletons. */
class CoreContractsTest {
    @Test
    fun capturePayload_hasInAppDefaultsAndOptionalRouting() {
        val default = CapturePayload(content = "一句话灵感")
        assertEquals("一句话灵感", default.content)
        assertEquals(CaptureSource.InApp, default.source)
        assertNull(default.categoryId)
        assertNull(default.parentId)
        assertEquals(1, default.attachments.schema)
        assertTrue(default.attachments.items.isEmpty())

        val shared = CapturePayload(
            content = "来自分享",
            source = CaptureSource.ShareText,
            categoryId = "cat-1",
            parentId = "star-1",
            attachments = AttachmentMeta(
                items = listOf(
                    AttachmentMeta.AttachmentItem(
                        id = "att-1",
                        mimeType = "image/png",
                        uri = "content://stardust/attachments/att-1",
                        sizeBytes = 2_048L,
                    ),
                ),
            ),
        )
        assertEquals(CaptureSource.ShareText, shared.source)
        assertEquals("cat-1", shared.categoryId)
        assertEquals("star-1", shared.parentId)
        assertEquals(1, shared.attachments.items.size)
        assertEquals(2_048L, shared.attachments.items.single().sizeBytes)
        assertEquals(1, shared.attachments.schema)
    }

    @Test
    fun exportFormats_areExactlyTheThreeRequiredFormats() {
        assertEquals(
            listOf(ExportFormat.MARKDOWN, ExportFormat.JSON, ExportFormat.OFFLINE_HTML),
            ExportFormat.entries,
        )
        assertEquals("text/markdown", ExportFormat.MARKDOWN.mimeType)
        assertEquals("md", ExportFormat.MARKDOWN.fileExtension)
        assertEquals("application/json", ExportFormat.JSON.mimeType)
        assertEquals("json", ExportFormat.JSON.fileExtension)
        assertEquals("text/html", ExportFormat.OFFLINE_HTML.mimeType)
        assertEquals("html", ExportFormat.OFFLINE_HTML.fileExtension)

        val artifact = ExportArtifact(
            format = ExportFormat.MARKDOWN,
            fileName = "stardust.md",
            content = "# 星屑",
        )
        assertEquals("text/markdown", artifact.mimeType)
        val request = ExportRequest(
            stars = emptyList(),
            categories = emptyList(),
            generatedAtMillis = 42L,
        )
        assertEquals(42L, request.generatedAtMillis)
    }

    @Test
    fun importPolicyAndPreview_exposeAllThreePoliciesAndReadiness() {
        assertEquals(
            listOf(
                ImportConflictPolicy.SKIP,
                ImportConflictPolicy.OVERWRITE,
                ImportConflictPolicy.REGENERATE_IDS,
            ),
            ImportConflictPolicy.entries,
        )

        val clean = ImportPreview(
            policy = ImportConflictPolicy.OVERWRITE,
            starCount = 12,
            categoryCount = 3,
            conflictCount = 2,
            danglingParentCount = 0,
            missingCategoryCount = 0,
        )
        assertTrue(clean.canApply)
        assertEquals(12, clean.starCount)

        val blocked = ImportPreview(
            policy = ImportConflictPolicy.SKIP,
            starCount = 5,
            categoryCount = 1,
            conflictCount = 1,
            danglingParentCount = 1,
            missingCategoryCount = 0,
            issues = listOf("dangling parent: n3 -> ghost"),
        )
        assertFalse(blocked.canApply)

        val ready: ImportValidation = ImportValidation.Ready(clean)
        assertTrue(ready is ImportValidation.Ready)
        val rejected: ImportValidation = ImportValidation.Rejected(listOf("not valid JSON"))
        assertTrue(rejected is ImportValidation.Rejected)
        assertEquals(listOf("not valid JSON"), (rejected as ImportValidation.Rejected).errors)
    }
}
