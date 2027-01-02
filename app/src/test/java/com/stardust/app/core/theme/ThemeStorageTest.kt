package com.stardust.app.core.theme

import com.stardust.app.core.export.JsonValue
import com.stardust.app.core.export.StardustJson
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemeStorageTest {
    private val defaults = ThemeTestSupport.defaults()
    private val directories = ArrayList<File>()

    @After
    fun cleanup() {
        directories.forEach { it.deleteRecursively() }
    }

    private fun tempDir(): File =
        Files.createTempDirectory("stardust-theme-test").toFile().also { directories += it }

    private fun withColor(spec: ThemeSpec, vararg path: String, hex: String): JsonValue.Obj =
        replace(JsonValue.Obj(spec.toJson().fields), path.toList(), JsonValue.Str(hex))

    private fun replace(node: JsonValue.Obj, path: List<String>, value: JsonValue): JsonValue.Obj {
        val key = path.first()
        val next = path.drop(1)
        val out = LinkedHashMap(node.fields)
        out[key] = if (next.isEmpty()) {
            value
        } else {
            replace(node.fields.getValue(key) as JsonValue.Obj, next, value)
        }
        return JsonValue.Obj(out)
    }

    private fun expectedObsidian(): ThemeSpec = defaults.preset("obsidian")!!.spec

    @Test
    fun savePersistsAcrossRepositoryRestart() = runBlocking {
        val dir = tempDir()
        val repository = ThemeRepository(defaults, ThemeFileStore(dir, defaults))
        val silver = defaults.preset("silverGelatin")!!.spec
        val result = repository.save(expectedVersion = 0, raw = silver.toJson())
        assertTrue(result is ThemeWriteResult.Success)
        assertEquals(1L, (result as ThemeWriteResult.Success).state.version)

        val reloaded = ThemeRepository(defaults, ThemeFileStore(dir, defaults))
        assertEquals(1L, reloaded.current().version)
        assertEquals(silver.canonicalJson(), reloaded.current().spec.canonicalJson())
        assertNull(reloaded.current().diagnostic)
    }

    @Test
    fun staleExpectedVersionIsRejectedBeforeValidationAndWrite() = runBlocking {
        val dir = tempDir()
        val repository = ThemeRepository(defaults, ThemeFileStore(dir, defaults))
        val first = repository.save(0, defaults.preset("amberObservatory")!!.spec.toJson())
        assertTrue(first is ThemeWriteResult.Success)
        assertFalse(File(dir, ThemeFileStore.THEME_FILE_NAME).readText().isEmpty())
        val before = File(dir, ThemeFileStore.THEME_FILE_NAME).readText()

        // Even a deliberately invalid payload is a conflict, not a 422, once the version is stale.
        val stale = repository.save(0, JsonValue.Obj(emptyMap()))
        assertTrue(stale is ThemeWriteResult.Conflict)
        assertEquals(1L, (stale as ThemeWriteResult.Conflict).current.version)
        assertEquals(before, File(dir, ThemeFileStore.THEME_FILE_NAME).readText())
    }

    @Test
    fun invalidSpecDoesNotChangeInMemoryVersionOrFile() = runBlocking {
        val dir = tempDir()
        val repository = ThemeRepository(defaults, ThemeFileStore(dir, defaults))
        val bad = withColor(expectedObsidian(), "palette", "text", "muted", hex = "#06070A")
        val result = repository.save(0, bad)
        assertTrue(result is ThemeWriteResult.Invalid)
        assertTrue((result as ThemeWriteResult.Invalid).violations.any { it.code == "CONTRAST_BELOW_AA" })
        assertEquals(0L, repository.current().version)
        assertEquals(expectedObsidian().canonicalJson(), repository.current().spec.canonicalJson())
        assertFalse(File(dir, ThemeFileStore.THEME_FILE_NAME).exists())
    }

    @Test
    fun resetRestoresObsidianAndAdvancesVersion() = runBlocking {
        val dir = tempDir()
        val repository = ThemeRepository(defaults, ThemeFileStore(dir, defaults))
        assertTrue(repository.applyPreset("nightVision", 0) is ThemeWriteResult.Success)
        val reset = repository.reset(expectedVersion = 1)
        assertTrue(reset is ThemeWriteResult.Success)
        reset as ThemeWriteResult.Success
        assertEquals(2L, reset.state.version)
        assertEquals("obsidian", reset.state.spec.origin)
        assertEquals(expectedObsidian().canonicalJson(), reset.state.spec.canonicalJson())
        assertEquals("obsidian", ThemeRepository(defaults, ThemeFileStore(dir, defaults)).current().spec.origin)
    }

    @Test
    fun staleResetIsRejectedWithoutWritingOrPublishing() = runBlocking {
        val dir = tempDir()
        val repository = ThemeRepository(defaults, ThemeFileStore(dir, defaults))
        val silver = defaults.preset("silverGelatin")!!.spec
        assertTrue(repository.save(0, silver.toJson()) is ThemeWriteResult.Success)
        val themeFile = File(dir, ThemeFileStore.THEME_FILE_NAME)
        val beforeFile = themeFile.readText()
        val beforeState = repository.current()
        val published = ArrayList<Long>()
        val collector = launch(Dispatchers.Unconfined) { repository.state.collect { published += it.version } }
        try {
            val stale = repository.reset(expectedVersion = 0)
            assertTrue(stale is ThemeWriteResult.Conflict)
            stale as ThemeWriteResult.Conflict
            assertEquals(1L, stale.current.version)
            assertEquals(silver.canonicalJson(), stale.current.spec.canonicalJson())
            assertEquals(beforeFile, themeFile.readText())
            assertEquals(beforeState, repository.current())
            assertEquals(listOf(1L), published)
        } finally {
            collector.cancel()
        }
        assertTrue(repository.reset(expectedVersion = 1) is ThemeWriteResult.Success)
    }

    @Test
    fun nightVisionPresetKeepsItsLockedPaletteAndIsNotAutoTuned() = runBlocking {
        val dir = tempDir()
        val repository = ThemeRepository(defaults, ThemeFileStore(dir, defaults))
        val result = repository.applyPreset("nightVision", 0) as ThemeWriteResult.Success
        val spec = result.state.spec
        assertEquals("nightVision", spec.appearance)
        assertEquals("#834B47", spec.string("nightVision.text.muted"))
        assertEquals("#B85E58", spec.string("nightVision.accent.primary"))
        assertEquals("#120606", spec.string("nightVision.accent.onPrimary"))
        assertEquals("#A84440", spec.string("nightVision.danger.stroke"))
        assertEquals("#C77A74", spec.string("nightVision.danger.text"))
        assertEquals("#8C3F3A", spec.string("nightVision.starRamp.low"))
        assertEquals("#CB6F68", spec.string("nightVision.starRamp.high"))
        assertEquals(0.30, spec.number("nightVision.starRamp.luminanceMin"), 0.0)
        assertEquals(0.72, spec.number("nightVision.starRamp.luminanceMax"), 0.0)
        assertEquals("#788296", spec.string("palette.text.muted"))
        assertEquals(spec.canonicalJson(), ThemeRepository(defaults, ThemeFileStore(dir, defaults)).current().spec.canonicalJson())
    }

    @Test
    fun nightVisionIsExemptFromAutoTuneWhileItsLockedBlockStaysImmutable() = runBlocking {
        val dir = tempDir()
        val repository = ThemeRepository(defaults, ThemeFileStore(dir, defaults))
        val night = defaults.preset("nightVision")!!.spec
        val lowContrastStandardPalette = withColor(night, "palette", "text", "muted", hex = "#06070A")
        val accepted = repository.save(0, lowContrastStandardPalette)
        assertTrue(accepted is ThemeWriteResult.Success)
        assertEquals("#06070A", (accepted as ThemeWriteResult.Success).state.spec.string("palette.text.muted"))

        val mutatedLock = replace(
            JsonValue.Obj(night.toJson().fields),
            listOf("nightVision", "text", "muted"),
            JsonValue.Str("#834B48"),
        )
        val rejected = repository.save(1, mutatedLock)
        assertTrue(rejected is ThemeWriteResult.Invalid)
        rejected as ThemeWriteResult.Invalid
        assertTrue(rejected.violations.any { it.code == "LOCKED_VALUE" && it.path.endsWith(".nightVision.text.muted") })
        assertEquals(1L, repository.current().version)
    }

    @Test
    fun failedSyncedWriteKeepsPreviousFileAndCleansTemporaryFile() = runBlocking {
        val dir = tempDir()
        var fail = false
        val store = ThemeFileStore(
            directory = dir,
            defaults = defaults,
            nowMillis = { 1000L },
            newNonce = { "test" },
            writeSynced = { file, bytes -> if (fail) error("simulated disk full") else file.writeBytes(bytes) },
            atomicMove = { source, target ->
                Files.move(
                    source.toPath(),
                    target.toPath(),
                    java.nio.file.StandardCopyOption.ATOMIC_MOVE,
                    java.nio.file.StandardCopyOption.REPLACE_EXISTING,
                )
            },
        )
        val repository = ThemeRepository(defaults, store)
        assertTrue(repository.applyPreset("silverGelatin", 0) is ThemeWriteResult.Success)
        val before = File(dir, ThemeFileStore.THEME_FILE_NAME).readText()
        fail = true
        val failed = repository.applyPreset("amberObservatory", 1)
        assertTrue(failed is ThemeWriteResult.Failure)
        assertEquals(1L, repository.current().version)
        assertEquals("silverGelatin", repository.current().spec.origin)
        assertEquals(before, File(dir, ThemeFileStore.THEME_FILE_NAME).readText())
        assertTrue(dir.listFiles()!!.none { it.name.contains(".tmp-") })
    }

    @Test
    fun failedAtomicMoveLeavesOldEnvelopeAndDoesNotPublishState() = runBlocking {
        val dir = tempDir()
        var failMove = false
        val store = ThemeFileStore(
            directory = dir,
            defaults = defaults,
            nowMillis = { 1000L },
            newNonce = { "move" },
            writeSynced = { file, bytes -> file.writeBytes(bytes) },
            atomicMove = { source, target ->
                if (failMove) error("simulated atomic move failure") else Files.move(
                    source.toPath(),
                    target.toPath(),
                    java.nio.file.StandardCopyOption.ATOMIC_MOVE,
                    java.nio.file.StandardCopyOption.REPLACE_EXISTING,
                )
            },
        )
        val repository = ThemeRepository(defaults, store)
        assertTrue(repository.applyPreset("silverGelatin", 0) is ThemeWriteResult.Success)
        val before = File(dir, ThemeFileStore.THEME_FILE_NAME).readText()
        failMove = true
        assertTrue(repository.applyPreset("amberObservatory", 1) is ThemeWriteResult.Failure)
        assertEquals(before, File(dir, ThemeFileStore.THEME_FILE_NAME).readText())
        assertEquals("silverGelatin", ThemeRepository(defaults, store).current().spec.origin)
        assertTrue(dir.listFiles()!!.none { it.name.contains(".tmp-") })
    }

    @Test
    fun corruptFileIsBackedUpAndFallsBackToObsidianWithoutOverwritingIt() {
        val dir = tempDir()
        val corrupt = "{ definitely not valid json"
        File(dir, ThemeFileStore.THEME_FILE_NAME).writeText(corrupt)
        val store = ThemeFileStore(dir, defaults, nowMillis = { 4242L })
        val loaded = store.load()
        assertNull(loaded.record)
        assertEquals("THEME_FILE_CORRUPT", loaded.diagnostic!!.code)
        assertFalse(loaded.diagnostic!!.message.contains(dir.absolutePath))
        val backup = File(dir, "theme.corrupt.4242.json")
        assertTrue(backup.exists())
        assertEquals(corrupt, backup.readText())
        assertEquals(corrupt, File(dir, ThemeFileStore.THEME_FILE_NAME).readText())
        val repository = ThemeRepository(defaults, store)
        assertEquals(0L, repository.current().version)
        assertEquals("obsidian", repository.current().spec.origin)
        assertEquals("THEME_FILE_CORRUPT", repository.current().diagnostic!!.code)
    }

    @Test
    fun oversizedStoredFileFallsBackWithPathFreeDiagnostic() {
        val dir = tempDir()
        File(dir, ThemeFileStore.THEME_FILE_NAME).writeText("x".repeat(70 * 1024))
        val loaded = ThemeFileStore(dir, defaults).load()
        assertNull(loaded.record)
        assertEquals("THEME_FILE_UNREADABLE", loaded.diagnostic!!.code)
        assertFalse(loaded.diagnostic.message.contains(dir.absolutePath))
    }

    @Test
    fun packRoundTripPreservesSpecAndStrictEnvelope() {
        val spec = defaults.preset("amberObservatory")!!.spec
        val encoded = ThemePackCodec.encode(spec, exportedAt = 1_797_000_000_000L)
        val decoded = ThemePackCodec.decode(encoded, defaults)
        assertTrue(decoded is ThemePackDecodeResult.Ok)
        decoded as ThemePackDecodeResult.Ok
        assertEquals(spec.canonicalJson(), decoded.pack.spec.canonicalJson())
        assertEquals(1_797_000_000_000L, decoded.pack.exportedAt)
        assertTrue(encoded.startsWith("{") && encoded.endsWith("\n"))
    }

    @Test
    fun packRejectsDuplicateKeysSyntaxTrailingDataAndWrongEnvelope() {
        val spec = defaults.preset("obsidian")!!.spec.canonicalJson()
        val valid = ThemePackCodec.encode(defaults.preset("obsidian")!!.spec, 5L)
        val duplicate = "{\"kind\":\"stardust-theme\",\"kind\":\"stardust-theme\",\"schemaVersion\":1,\"exportedAt\":5,\"spec\":$spec}"
        assertTrue(ThemePackCodec.decode(duplicate, defaults) is ThemePackDecodeResult.Invalid)
        val trailing = valid.trimEnd() + " trailing"
        assertTrue(ThemePackCodec.decode(trailing, defaults) is ThemePackDecodeResult.Invalid)
        assertTrue(ThemePackCodec.decode(valid.replace("\"stardust-theme\"", "\"other\""), defaults) is ThemePackDecodeResult.Invalid)
        assertTrue(ThemePackCodec.decode(valid.replace("\"schemaVersion\": 1", "\"schemaVersion\": 2"), defaults) is ThemePackDecodeResult.Invalid)
        assertTrue(ThemePackCodec.decode(valid.replace("\"exportedAt\": 5", "\"exportedAt\": -1"), defaults) is ThemePackDecodeResult.Invalid)
        assertTrue(ThemePackCodec.decode(" ".repeat(ThemePackCodec.MAX_BYTES + 1), defaults) is ThemePackDecodeResult.Invalid)
    }

    @Test
    fun packAcceptsBareSpecAndRejectsSchemaInvalidSpecWithViolations() {
        val bare = defaults.preset("silverGelatin")!!.spec
        val ok = ThemePackCodec.decode(bare.canonicalJson(), defaults)
        assertTrue(ok is ThemePackDecodeResult.Ok)
        assertNull((ok as ThemePackDecodeResult.Ok).pack.exportedAt)

        val lowContrast = withColor(expectedObsidian(), "palette", "text", "muted", hex = "#050608")
        val invalid = ThemePackCodec.decode(StardustJson.stringify(lowContrast), defaults)
        assertTrue(invalid is ThemePackDecodeResult.Invalid)
        invalid as ThemePackDecodeResult.Invalid
        assertTrue(invalid.violations.any { it.code == "CONTRAST_BELOW_AA" && it.path == "$.palette.text.muted" })
        assertNotNull(invalid.message)
    }

    @Test
    fun storedLegacyNightVisionDangerTextLoadsCanonicallyWithoutRewritingFile() {
        val dir = tempDir()
        val legacy = replace(
            defaults.preset("nightVision")!!.spec.toJson(),
            listOf("nightVision", "danger", "text"),
            JsonValue.Str("#cc625d"),
        )
        val envelope = JsonValue.Obj(
            linkedMapOf(
                "formatVersion" to JsonValue.Num(1.0),
                "revision" to JsonValue.Num(7.0),
                "spec" to legacy,
            ),
        )
        val themeFile = File(dir, ThemeFileStore.THEME_FILE_NAME)
        val before = StardustJson.stringify(envelope)
        themeFile.writeText(before)

        val repository = ThemeRepository(defaults, ThemeFileStore(dir, defaults))
        val record = ThemeFileStore(dir, defaults).load().record
        assertNotNull(record)
        assertEquals(7L, repository.current().version)
        assertEquals("#C77A74", repository.current().spec.string("nightVision.danger.text"))
        assertEquals("#C77A74", record!!.spec.string("nightVision.danger.text"))
        assertNull(repository.current().diagnostic)
        assertEquals("loading must not rewrite the legacy file", before, themeFile.readText())
        assertEquals(listOf(ThemeFileStore.THEME_FILE_NAME), dir.list()!!.toList())
    }

    @Test
    fun legacyNightVisionDangerTextIsAcceptedByEnvelopeAndBareThemePackImport() {
        val legacy = replace(
            defaults.preset("nightVision")!!.spec.toJson(),
            listOf("nightVision", "danger", "text"),
            JsonValue.Str("#CC625D"),
        )
        val envelope = ThemePackCodec.decode(ThemePackCodec.encode(ThemeSpec.fromJson(legacy), 42L), defaults)
        assertTrue(envelope is ThemePackDecodeResult.Ok)
        envelope as ThemePackDecodeResult.Ok
        assertEquals("#C77A74", envelope.pack.spec.string("nightVision.danger.text"))
        assertEquals(42L, envelope.pack.exportedAt)

        val bare = ThemePackCodec.decode(StardustJson.stringify(legacy), defaults)
        assertTrue(bare is ThemePackDecodeResult.Ok)
        bare as ThemePackDecodeResult.Ok
        assertEquals("#C77A74", bare.pack.spec.string("nightVision.danger.text"))
        assertNull(bare.pack.exportedAt)
    }

    @Test
    fun nonLegacyNightVisionDangerTextIsStillRejectedOnLoadAndImport() {
        val invalid = replace(
            defaults.preset("nightVision")!!.spec.toJson(),
            listOf("nightVision", "danger", "text"),
            JsonValue.Str("#00FF00"),
        )
        val bare = ThemePackCodec.decode(StardustJson.stringify(invalid), defaults)
        assertTrue(bare is ThemePackDecodeResult.Invalid)
        assertTrue((bare as ThemePackDecodeResult.Invalid).violations.any { it.path == "$.nightVision.danger.text" })

        val dir = tempDir()
        val envelope = JsonValue.Obj(
            linkedMapOf(
                "formatVersion" to JsonValue.Num(1.0),
                "revision" to JsonValue.Num(3.0),
                "spec" to invalid,
            ),
        )
        val themeFile = File(dir, ThemeFileStore.THEME_FILE_NAME)
        val before = StardustJson.stringify(envelope)
        themeFile.writeText(before)
        val loaded = ThemeFileStore(dir, defaults).load()
        assertNull(loaded.record)
        assertEquals("THEME_FILE_CORRUPT", loaded.diagnostic!!.code)
        assertEquals(before, themeFile.readText())
        assertTrue(dir.list()!!.any { it.startsWith("theme.corrupt.") })
    }
}
