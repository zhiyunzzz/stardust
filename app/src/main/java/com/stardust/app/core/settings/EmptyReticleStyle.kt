package com.stardust.app.core.settings

/**
 * Quiet empty-state reticle choice. Storage keys are the only stable persisted
 * identifiers; unknown, malformed or mismatched casing falls back to the ring.
 */
enum class EmptyReticleStyle(val storageKey: String, val displayName: String) {
    SURVEY_RING("survey_ring", "分度环"),
    HEXAGRAM("hexagram", "六芒星仪"),
    ;

    companion object {
        val DEFAULT: EmptyReticleStyle = SURVEY_RING

        fun fromStored(raw: String?): EmptyReticleStyle =
            entries.firstOrNull { it.storageKey == raw } ?: DEFAULT
    }
}
