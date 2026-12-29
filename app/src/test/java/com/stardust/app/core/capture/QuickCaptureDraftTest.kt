package com.stardust.app.core.capture

import com.stardust.app.data.local.entity.StarStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class QuickCaptureDraftTest {
    @Test
    fun validate_trimsAndRejectsBlankOrOverlongContent() {
        assertEquals(
            QuickCaptureError.EMPTY_CONTENT,
            QuickCaptureRules.validate(QuickCaptureDraft(content = "   \n\t ")),
        )
        assertEquals(
            QuickCaptureError.TOO_LONG,
            QuickCaptureRules.validate(QuickCaptureDraft(content = "a".repeat(2001))),
        )
        assertNull(QuickCaptureRules.validate(QuickCaptureDraft(content = "  星  ")))
        // Trailing whitespace does not count after trim.
        val exact = " " + "a".repeat(QUICK_CAPTURE_MAX_LENGTH) + "  "
        assertNull(QuickCaptureRules.validate(QuickCaptureDraft(content = exact)))
        assertEquals(
            QuickCaptureError.TOO_LONG,
            QuickCaptureRules.validate(QuickCaptureDraft(content = " " + "a".repeat(2001))),
        )
    }

    @Test
    fun errorMessages_areShortChineseCopy() {
        assertEquals("先写下一句星记", QuickCaptureRules.errorMessage(QuickCaptureError.EMPTY_CONTENT))
        assertEquals("正文最多 2000 字", QuickCaptureRules.errorMessage(QuickCaptureError.TOO_LONG))
    }

    @Test
    fun draftStore_guardPreventsDoubleSubmit_andKeepsDraftOnFailure() {
        val store = QuickCaptureDraftStore()
        store.update {
            it.copy(
                content = "  一瞬的灵感 ",
                categoryId = "c1",
                parentId = "p1",
                status = StarStatus.INCUBATING,
                isMother = true,
                isWhisper = true,
            )
        }
        assertEquals("一瞬的灵感", store.draft.trimmedContent)
        assertEquals("c1", store.draft.categoryId)
        assertEquals("p1", store.draft.parentId)
        assertEquals(StarStatus.INCUBATING, store.draft.status)
        assertTrue(store.draft.isMother)
        assertTrue(store.draft.isWhisper)

        assertTrue(store.tryBeginSubmit())
        assertTrue(store.submitting)
        assertFalse("a second entry point must not submit the same draft", store.tryBeginSubmit())
        store.update { it.copy(content = "submitting edits must be ignored") }
        assertEquals("  一瞬的灵感 ", store.draft.content)

        store.endSubmit(succeeded = false)
        assertFalse(store.submitting)
        assertEquals("a failed write keeps the draft for retry", "一瞬的灵感", store.draft.trimmedContent)
        assertEquals("p1", store.draft.parentId)

        assertTrue(store.tryBeginSubmit())
        store.endSubmit(succeeded = true)
        assertFalse(store.submitting)
        assertEquals(QuickCaptureDraft(), store.draft)
        assertNull(store.draft.categoryId)
        assertEquals(StarStatus.RAW, store.draft.status)
        assertFalse(store.draft.isMother)
        assertFalse(store.draft.isWhisper)
    }

    @Test
    fun rolesSurviveAFailedInsertButAreClearedAfterSuccess() {
        val store = QuickCaptureDraftStore()
        store.update { it.copy(content = "母星与碎碎念", isMother = true, isWhisper = true) }
        assertTrue(store.tryBeginSubmit())
        store.endSubmit(succeeded = false)
        assertTrue(store.draft.isMother)
        assertTrue(store.draft.isWhisper)

        store.update { it.copy(isWhisper = false) }
        assertTrue(store.tryBeginSubmit())
        store.endSubmit(succeeded = true)
        assertEquals(QuickCaptureDraft(), store.draft)
    }

    @Test
    fun reset_dropsRetainedDraftAndReopensSubmission() {
        val store = QuickCaptureDraftStore()
        store.update { it.copy(content = "留到下次") }
        assertTrue(store.tryBeginSubmit())
        store.reset()
        assertEquals(QuickCaptureDraft(), store.draft)
        assertFalse(store.submitting)
        assertTrue(store.tryBeginSubmit())
    }
}
