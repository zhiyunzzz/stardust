package com.stardust.app.core.capture

import androidx.compose.runtime.Immutable

/**
 * Contract model for the JSON stored in `stars.attachment_meta_json`.
 *
 * Schema v1 is exactly `{"schema":1,"items":[]}` for a star without
 * attachments. No serializer or persistence logic is implemented in Slice 1c;
 * multimodal capture and serialization land in later slices.
 */
@Immutable
data class AttachmentMeta(
    val schema: Int = CURRENT_SCHEMA,
    val items: List<AttachmentItem> = emptyList(),
) {
    /** A single attachment reference. The bytes stay outside the stars table. */
    @Immutable
    data class AttachmentItem(
        val id: String,
        val mimeType: String,
        val uri: String,
        val sizeBytes: Long? = null,
    )

    companion object {
        const val CURRENT_SCHEMA = 1
    }
}
