package com.stardust.app.core.update

import java.io.InputStream
import java.security.MessageDigest
import java.util.Locale

/** Streaming SHA-256 helper; never loads a whole APK into memory. */
object ApkDigest {
    private val HEX = "0123456789abcdef".toCharArray()

    fun sha256Hex(bytes: ByteArray): String = sha256Hex(bytes.inputStream())

    fun sha256Hex(input: InputStream): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(16 * 1024)
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            if (read > 0) digest.update(buffer, 0, read)
        }
        return toHex(digest.digest())
    }

    /** Compares two hex strings in time independent of where they differ. */
    fun constantTimeEqualsHex(expected: String, actual: String): Boolean {
        val a = expected.trim().lowercase(Locale.ROOT).toByteArray(Charsets.US_ASCII)
        val b = actual.trim().lowercase(Locale.ROOT).toByteArray(Charsets.US_ASCII)
        return MessageDigest.isEqual(a, b)
    }

    internal fun toHex(bytes: ByteArray): String {
        val out = CharArray(bytes.size * 2)
        for ((index, byte) in bytes.withIndex()) {
            val value = byte.toInt() and 0xFF
            out[index * 2] = HEX[value ushr 4]
            out[index * 2 + 1] = HEX[value and 0x0F]
        }
        return String(out)
    }
}
