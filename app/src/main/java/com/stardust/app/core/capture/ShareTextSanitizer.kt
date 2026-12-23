package com.stardust.app.core.capture

/** Result of turning a `text/plain` share payload into a star body. */
sealed interface ShareTextResult {
    data object Empty : ShareTextResult
    data class Ready(val text: String, val truncated: Boolean) : ShareTextResult
}

/**
 * Pure S4 share-text cleaning. `ACTION_SEND` payloads are untrusted: plain
 * text only (no HTML interpretation), no NUL / control characters, no bidi
 * overrides or zero-width smuggling, CRLF normalised, trimmed, and capped at
 * the same 2000 code-point budget as the quick-capture editor.
 */
object ShareTextSanitizer {
    const val ACTION_SEND: String = "android.intent.action.SEND"
    const val TEXT_PLAIN: String = "text/plain"
    const val MAX_LENGTH: Int = QuickCaptureRules.MAX_CONTENT_LENGTH

    /** Accept only the single-item `ACTION_SEND` with a `text/plain` MIME. */
    fun isSupportedShare(action: String?, mimeType: String?): Boolean {
        if (action != ACTION_SEND) return false
        val normalized = mimeType?.substringBefore(';')?.trim()?.lowercase() ?: return false
        return normalized == TEXT_PLAIN
    }

    fun sanitize(raw: CharSequence?, limit: Int = MAX_LENGTH): ShareTextResult {
        require(limit > 0) { "limit must be positive" }
        if (raw == null) return ShareTextResult.Empty
        val source = raw.toString().replace("\r\n", "\n").replace('\r', '\n')
        val cleaned = StringBuilder(source.length)
        for (ch in source) {
            when {
                ch == '\n' -> cleaned.append('\n')
                ch == '\t' -> cleaned.append(' ')
                ch == '\uFEFF' || ch == '\u200B' || ch == '\u200C' ||
                    ch == '\u200E' || ch == '\u200F' || ch == '\u061C' -> Unit
                ch in '\u202A'..'\u202E' || ch in '\u2060'..'\u2069' -> Unit
                Character.isISOControl(ch) -> Unit
                else -> cleaned.append(ch)
            }
        }
        val trimmed = cleaned.toString().trim()
        if (trimmed.isEmpty()) return ShareTextResult.Empty
        val total = trimmed.codePointCount(0, trimmed.length)
        if (total <= limit) return ShareTextResult.Ready(trimmed, truncated = false)
        val end = trimmed.offsetByCodePoints(0, limit)
        val head = trimmed.substring(0, end).trimEnd()
        if (head.isEmpty()) return ShareTextResult.Empty
        return ShareTextResult.Ready(head, truncated = true)
    }
}
