package com.stardust.app.core.capture

import com.stardust.app.data.local.entity.StarStatus

/** Upper bound for a quick-captured star's trimmed plain text. */
const val QUICK_CAPTURE_MAX_LENGTH = 2000

/** Content of the shared L1 quick-capture draft (sheet now, activity in S4). */
data class QuickCaptureDraft(
    val content: String = "",
    val categoryId: String? = null,
    val parentId: String? = null,
    val status: StarStatus = StarStatus.RAW,
    val isMother: Boolean = false,
    val isWhisper: Boolean = false,
) {
    val trimmedContent: String get() = content.trim()
}

enum class QuickCaptureError {
    EMPTY_CONTENT,
    TOO_LONG,
}

/** Pure validation used by both quick-capture entry points. */
object QuickCaptureRules {
    const val MAX_CONTENT_LENGTH = QUICK_CAPTURE_MAX_LENGTH

    fun validate(draft: QuickCaptureDraft): QuickCaptureError? {
        val text = draft.trimmedContent
        return when {
            text.isEmpty() -> QuickCaptureError.EMPTY_CONTENT
            text.length > MAX_CONTENT_LENGTH -> QuickCaptureError.TOO_LONG
            else -> null
        }
    }

    fun errorMessage(error: QuickCaptureError): String = when (error) {
        QuickCaptureError.EMPTY_CONTENT -> "先写下一句星记"
        QuickCaptureError.TOO_LONG -> "正文最多 $MAX_CONTENT_LENGTH 字"
    }
}

/**
 * Process-scoped draft shared by the S3 bottom sheet and the future
 * QuickCaptureActivity (Slice 4). The activity is not created in S3; it only
 * gets the same contract: read/write [draft], guard a submission with
 * [tryBeginSubmit], then call [endSubmit] with the result. A second submit
 * while one is in flight is refused, so the two entry points can never create
 * duplicate stars from the same draft.
 */
class QuickCaptureDraftStore {
    var draft: QuickCaptureDraft = QuickCaptureDraft()
        private set

    var submitting: Boolean = false
        private set

    fun update(transform: (QuickCaptureDraft) -> QuickCaptureDraft) {
        if (submitting) return
        draft = transform(draft)
    }

    fun tryBeginSubmit(): Boolean {
        if (submitting) return false
        submitting = true
        return true
    }

    fun endSubmit(succeeded: Boolean) {
        submitting = false
        if (succeeded) draft = QuickCaptureDraft()
    }

    /** Drop an abandoned draft (used by tests and explicit "清空草稿"). */
    fun reset() {
        draft = QuickCaptureDraft()
        submitting = false
    }
}
