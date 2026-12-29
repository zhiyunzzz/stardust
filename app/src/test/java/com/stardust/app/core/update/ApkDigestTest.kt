package com.stardust.app.core.update

import java.io.ByteArrayInputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ApkDigestTest {
    private val abcSha = "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"

    @Test
    fun hashesBytesAndStreamsToTheSameLowercaseHex() {
        val bytes = "abc".toByteArray()
        assertEquals(abcSha, ApkDigest.sha256Hex(bytes))
        assertEquals(abcSha, ApkDigest.sha256Hex(ByteArrayInputStream(bytes)))
        assertEquals(
            "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855",
            ApkDigest.sha256Hex(ByteArray(0)),
        )
    }

    @Test
    fun comparisonRequiresExactFullDigestIgnoringCaseAndSurroundingSpace() {
        assertTrue(ApkDigest.constantTimeEqualsHex(abcSha, abcSha))
        assertTrue(ApkDigest.constantTimeEqualsHex(" $abcSha ", abcSha.uppercase()))
        assertFalse(ApkDigest.constantTimeEqualsHex(abcSha, abcSha.dropLast(1)))
        assertFalse(ApkDigest.constantTimeEqualsHex(abcSha, abcSha.dropLast(1) + "e"))
        assertFalse(ApkDigest.constantTimeEqualsHex(abcSha, ""))
    }
}
