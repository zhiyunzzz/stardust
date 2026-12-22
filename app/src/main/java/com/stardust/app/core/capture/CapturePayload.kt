package com.stardust.app.core.capture

import androidx.compose.runtime.Immutable

/**
 * Raw capture input accepted by a future capture pipeline.
 *
 * The contract mirrors the S3 capture sheet: text is the only required field;
 * category and parent star are optional; attachments are metadata only. The
 * pipeline that turns this into a `RAW` star and the shared-draft mechanism
 * arrive in Slices 3–4 — Slice 1c freezes the boundary only.
 */
@Immutable
data class CapturePayload(
    val content: String,
    val source: CaptureSource = CaptureSource.InApp,
    val categoryId: String? = null,
    val parentId: String? = null,
    val attachments: AttachmentMeta = AttachmentMeta(),
)
