package com.stardust.app.core.theme

import com.stardust.app.core.export.JsonParseException
import com.stardust.app.core.export.JsonValue
import com.stardust.app.core.export.StardustJson
import com.stardust.app.core.export.asObject
import com.stardust.app.core.export.asString
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.UUID

data class ThemeRecord(val revision: Long, val spec: ThemeSpec)

/** Public, path-free diagnostics surfaced by the repository state. */
data class ThemeDiagnostic(val code: String, val message: String)

data class ThemeLoadResult(val record: ThemeRecord?, val diagnostic: ThemeDiagnostic?)

class ThemeStoreException(message: String, cause: Throwable? = null) : Exception(message, cause)

/**
 * Durable single-file theme storage (never Room).
 *
 * Writes go to a sibling temporary file, are fsynced, then moved with
 * ATOMIC_MOVE + REPLACE_EXISTING. A failure leaves the previous envelope and
 * in-memory revision untouched. Reads never overwrite a corrupt file: they
 * make a best-effort timestamped backup and fall back to defaults.
 */
class ThemeFileStore internal constructor(
    private val directory: File,
    private val defaults: ThemeDefaults,
    private val nowMillis: () -> Long,
    private val newNonce: () -> String,
    private val writeSynced: (File, ByteArray) -> Unit,
    private val atomicMove: (File, File) -> Unit,
) {
    constructor(
        directory: File,
        defaults: ThemeDefaults,
        nowMillis: () -> Long = System::currentTimeMillis,
        newNonce: () -> String = { UUID.randomUUID().toString() },
    ) : this(
        directory = directory,
        defaults = defaults,
        nowMillis = nowMillis,
        newNonce = newNonce,
        writeSynced = ::defaultSyncedWrite,
        atomicMove = ::defaultAtomicMove,
    )

    private val themeFile: File = File(directory, THEME_FILE_NAME)

    fun load(): ThemeLoadResult {
        if (!themeFile.exists()) return ThemeLoadResult(null, null)
        val text = try {
            if (themeFile.length() > MAX_STORED_FILE_BYTES) throw ThemeStoreException("theme file too large")
            themeFile.readText(Charsets.UTF_8)
        } catch (_: Throwable) {
            return ThemeLoadResult(
                null,
                ThemeDiagnostic("THEME_FILE_UNREADABLE", "主题配置无法读取，已回退默认曜石"),
            )
        }
        val decoded = decodeStored(text)
        if (decoded != null) return ThemeLoadResult(decoded, null)
        quarantineCorruptFile()
        return ThemeLoadResult(
            null,
            ThemeDiagnostic("THEME_FILE_CORRUPT", "主题配置已损坏，已备份并回退默认曜石"),
        )
    }

    fun write(record: ThemeRecord) {
        if (record.revision < 0) throw ThemeStoreException("revision must not be negative")
        val specBytes = record.spec.canonicalJson().toByteArray(Charsets.UTF_8)
        if (specBytes.size >= MAX_SPEC_BYTES) throw ThemeStoreException("主题规格超过 32 KiB 上限")
        val envelope = JsonValue.Obj(
            linkedMapOf(
                "formatVersion" to JsonValue.Num(FORMAT_VERSION.toDouble()),
                "revision" to JsonValue.Num(record.revision.toDouble()),
                "spec" to record.spec.toJson(),
            ),
        )
        val bytes = (StardustJson.stringify(envelope) + "\n").toByteArray(Charsets.UTF_8)
        if (!directory.exists() && !directory.mkdirs() && !directory.isDirectory) {
            throw ThemeStoreException("unable to create theme directory")
        }
        if (!directory.isDirectory) throw ThemeStoreException("theme destination is not a directory")
        val temp = File(directory, "$THEME_FILE_NAME.tmp-${newNonce()}")
        try {
            writeSynced(temp, bytes)
            atomicMove(temp, themeFile)
        } catch (error: Throwable) {
            runCatching { if (temp.exists()) temp.delete() }
            if (error is ThemeStoreException) throw error
            throw ThemeStoreException("主题原子写入失败", error)
        } finally {
            runCatching { if (temp.exists()) temp.delete() }
        }
    }

    private fun decodeStored(text: String): ThemeRecord? {
        val root = try {
            StardustJson.parse(text) as? JsonValue.Obj ?: return null
        } catch (_: JsonParseException) {
            return null
        }
        if (root.fields.keys != setOf("formatVersion", "revision", "spec")) return null
        val format = (root.fields["formatVersion"] as? JsonValue.Num)?.value ?: return null
        if (format != FORMAT_VERSION.toDouble()) return null
        val revisionNum = (root.fields["revision"] as? JsonValue.Num)?.value ?: return null
        if (!revisionNum.isFinite() || revisionNum < 0 || revisionNum % 1.0 != 0.0) return null
        val revision = revisionNum.toLong()
        if (revision.toDouble() != revisionNum) return null
        val specObj = root.fields["spec"] as? JsonValue.Obj ?: return null
        val validated = ThemeValidator.validate(specObj, defaults)
        val canonical = validated.spec ?: return null
        if (!validated.ok) return null
        return ThemeRecord(revision, canonical)
    }

    private fun quarantineCorruptFile() {
        runCatching {
            var target = File(directory, "theme.corrupt.${nowMillis()}.json")
            var suffix = 1
            while (target.exists()) {
                target = File(directory, "theme.corrupt.${nowMillis()}-${suffix++}.json")
            }
            themeFile.copyTo(target, overwrite = false)
        }
    }

    companion object {
        const val THEME_FILE_NAME = "theme.json"
        const val MAX_SPEC_BYTES = 32 * 1024
        private const val MAX_STORED_FILE_BYTES = 64 * 1024
        private const val FORMAT_VERSION = 1
    }
}

private fun defaultSyncedWrite(file: File, bytes: ByteArray) {
    FileOutputStream(file).use { out ->
        out.write(bytes)
        out.flush()
        out.fd.sync()
    }
}

private fun defaultAtomicMove(source: File, target: File) {
    Files.move(
        source.toPath(),
        target.toPath(),
        StandardCopyOption.ATOMIC_MOVE,
        StandardCopyOption.REPLACE_EXISTING,
    )
}
