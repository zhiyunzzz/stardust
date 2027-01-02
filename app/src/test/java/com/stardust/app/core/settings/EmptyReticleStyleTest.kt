package com.stardust.app.core.settings

import org.junit.Assert.assertEquals
import org.junit.Test

class EmptyReticleStyleTest {
    @Test
    fun defaultAndStableStorageKeys_areOrderedAsDeclared() {
        assertEquals(EmptyReticleStyle.SURVEY_RING, EmptyReticleStyle.DEFAULT)
        assertEquals(
            listOf("survey_ring" to "分度环", "hexagram" to "六芒星仪"),
            EmptyReticleStyle.entries.map { it.storageKey to it.displayName },
        )
    }

    @Test
    fun fromStored_acceptsOnlyExactKnownKeys() {
        assertEquals(EmptyReticleStyle.SURVEY_RING, EmptyReticleStyle.fromStored("survey_ring"))
        assertEquals(EmptyReticleStyle.HEXAGRAM, EmptyReticleStyle.fromStored("hexagram"))
        for (raw in listOf(null, "", " ", "hexagram ", " Hexagram", "SURVEY_RING", "unknown")) {
            assertEquals("raw=$raw", EmptyReticleStyle.SURVEY_RING, EmptyReticleStyle.fromStored(raw))
        }
    }
}
