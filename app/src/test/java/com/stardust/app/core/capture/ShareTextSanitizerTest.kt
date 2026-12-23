package com.stardust.app.core.capture

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class ShareTextSanitizerTest {
    @Test
    fun onlySingleSendWithTextPlainIsSupported() {
        assertTrue(ShareTextSanitizer.isSupportedShare("android.intent.action.SEND", "text/plain"))
        assertTrue(ShareTextSanitizer.isSupportedShare("android.intent.action.SEND", "text/plain; charset=utf-8"))
        assertTrue(ShareTextSanitizer.isSupportedShare("android.intent.action.SEND", " TEXT/PLAIN "))
        assertFalse(ShareTextSanitizer.isSupportedShare("android.intent.action.SEND_MULTIPLE", "text/plain"))
        assertFalse(ShareTextSanitizer.isSupportedShare("android.intent.action.VIEW", "text/plain"))
        assertFalse(ShareTextSanitizer.isSupportedShare("android.intent.action.SEND", "text/html"))
        assertFalse(ShareTextSanitizer.isSupportedShare("android.intent.action.SEND", null))
    }

    @Test
    fun nullAndBlankPayloadsAreEmpty() {
        assertSame(ShareTextResult.Empty, ShareTextSanitizer.sanitize(null))
        assertSame(ShareTextResult.Empty, ShareTextSanitizer.sanitize(""))
        assertSame(ShareTextResult.Empty, ShareTextSanitizer.sanitize("   \n\t \u200B "))
        assertSame(ShareTextResult.Empty, ShareTextSanitizer.sanitize("\u0000\u0001\u202E"))
    }

    @Test
    fun normalizesLineEndingsAndStripsUnsafeControls() {
        val result = ShareTextSanitizer.sanitize(
            "\uFEFF  第一行\r\n第二行\rThird\u0000\u0007\tTabbed\u200B\u202E\u2066 end  ",
        )
        val ready = result as ShareTextResult.Ready
        assertEquals("第一行\n第二行\nThird Tabbed end", ready.text)
        assertFalse(ready.truncated)
    }

    @Test
    fun exactLimitIsNotTruncated() {
        val input = "星".repeat(QuickCaptureRules.MAX_CONTENT_LENGTH)
        val ready = ShareTextSanitizer.sanitize(input) as ShareTextResult.Ready
        assertEquals(input, ready.text)
        assertFalse(ready.truncated)
    }

    @Test
    fun overLimitIsTruncatedByCodePointWithoutSplittingSurrogates() {
        val prefix = "a".repeat(QuickCaptureRules.MAX_CONTENT_LENGTH - 1)
        val input = prefix + "😀" + "尾"
        val ready = ShareTextSanitizer.sanitize(input) as ShareTextResult.Ready
        assertTrue(ready.truncated)
        assertEquals(QuickCaptureRules.MAX_CONTENT_LENGTH, ready.text.codePointCount(0, ready.text.length))
        assertTrue("the complete surrogate pair must survive", ready.text.endsWith("😀"))
        assertFalse(ready.text.contains("尾"))
    }

    @Test
    fun customLimitAndTrailingWhitespaceAfterCut() {
        val ready = ShareTextSanitizer.sanitize("abcd  efg", limit = 5) as ShareTextResult.Ready
        assertTrue(ready.truncated)
        assertEquals("abcd", ready.text)
    }
}
