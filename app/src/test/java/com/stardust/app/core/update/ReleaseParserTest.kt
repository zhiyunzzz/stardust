package com.stardust.app.core.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class ReleaseParserTest {
    private val sha = "A1".repeat(32)

    @Test
    fun versionVerdictComparesOnlyStrictSemverTags() {
        assertEquals(VersionVerdict.UPDATE_AVAILABLE, ReleaseVersion.verdict("1.0.2", "v1.0.3"))
        assertEquals(VersionVerdict.UPDATE_AVAILABLE, ReleaseVersion.verdict("1.0.2", "1.10.0"))
        assertEquals(VersionVerdict.UP_TO_DATE, ReleaseVersion.verdict("1.0.2", "v1.0.2"))
        assertEquals(VersionVerdict.UP_TO_DATE, ReleaseVersion.verdict("1.0.2", "v1.0.1"))
        assertEquals(VersionVerdict.UNRECOGNIZED, ReleaseVersion.verdict("1.0.2", "v1.0.3-beta"))
        assertEquals(VersionVerdict.UNRECOGNIZED, ReleaseVersion.verdict("dev", "v1.0.3"))
        assertEquals(SemanticVersion(1, 10, 0), ReleaseVersion.parseTag(" v1.10.0 "))
        assertNull(ReleaseVersion.parseTag("v1.0"))
    }

    @Test
    fun parsesReleasePayloadAndAssetDigest() {
        val json = """
            {
              "tag_name": " v1.0.3 ",
              "name": "星记 v1.0.3",
              "body": "手动更新检查\u000a修复若干问题",
              "html_url": "https://github.com/zhiyunzzz/stardust/releases/tag/v1.0.3",
              "assets": [
                {"name": "stardust-1.0.3.apk", "browser_download_url": "https://github.com/zhiyunzzz/stardust/releases/download/v1.0.3/stardust-1.0.3.apk", "size": 1234, "digest": "sha256:$sha"},
                {"name": "notes.txt", "browser_download_url": "https://github.com/zhiyunzzz/stardust/releases/download/v1.0.3/notes.txt", "size": 12, "digest": null}
              ]
            }
        """.trimIndent()
        val release = ReleaseParser.parse(json)
        assertEquals("v1.0.3", release.tagName)
        assertEquals("星记 v1.0.3", release.title)
        assertTrue(release.notes.contains("手动更新检查\n修复"))
        assertEquals(2, release.assets.size)
        val asset = release.assets.first()
        assertEquals(1234L, asset.sizeBytes)
        assertNull(release.assets[1].digest)
        assertEquals(sha.lowercase(), ReleasePlanner.expectedSha256(release, asset))
        assertEquals(ApkAssetSelection.Selected(asset), ReleasePlanner.selectApkAsset(release.assets))
    }

    @Test
    fun assetSelectionPrefersSignedApkAndFailsOnAmbiguity() {
        fun asset(name: String) = UpdateAsset(name, "https://github.com/a/$name", null, null)
        val signed = asset("app-release-signed.apk")
        val debug = asset("app-debug.apk")
        assertEquals(ApkAssetSelection.Selected(signed), ReleasePlanner.selectApkAsset(listOf(debug, signed)))
        assertEquals(ApkAssetSelection.NoApk, ReleasePlanner.selectApkAsset(listOf(asset("notes.txt"))))
        val ambiguous = ReleasePlanner.selectApkAsset(listOf(debug, asset("app-release-aligned.apk")))
        assertTrue(ambiguous is ApkAssetSelection.Ambiguous)
        assertEquals(2, (ambiguous as ApkAssetSelection.Ambiguous).names.size)
    }

    @Test
    fun digestFallsBackToUnambiguousReleaseNotesOnly() {
        val asset = UpdateAsset("app-release-signed.apk", "https://github.com/a/b", null, null)
        fun release(body: String) = UpdateRelease("v1.0.3", "t", body, "https://github.com/r", listOf(asset))
        assertEquals(sha.lowercase(), ReleasePlanner.expectedSha256(release("SHA-256: $sha"), asset))
        assertEquals(sha.lowercase(), ReleasePlanner.expectedSha256(release("app-release-signed.apk (2.3 MB) $sha"), asset))
        assertNull(ReleasePlanner.expectedSha256(release("no checksum here"), asset))
        expectFormatError {
            ReleasePlanner.expectedSha256(release("sha256: $sha\nsha256: ${"B2".repeat(32)}"), asset)
        }
        expectFormatError {
            ReleasePlanner.expectedSha256(release("sha256: $sha"), asset.copy(digest = "md5:${"C3".repeat(32)}"))
        }
        expectFormatError {
            ReleasePlanner.expectedSha256(release("sha256: $sha"), asset.copy(digest = "sha256:1234"))
        }
        // Asset digest wins over conflicting notes when it is valid.
        val other = "D4".repeat(32)
        assertEquals(
            other.lowercase(),
            ReleasePlanner.expectedSha256(release("sha256: $sha"), asset.copy(digest = "sha256:$other")),
        )
    }

    @Test
    fun malformedPayloadsFailClosed() {
        listOf(
            "",
            "[]",
            """{"tag_name":"v1.0.3","html_url":"https://github.com/r"}""",
            """{"tag_name":"v1.0.3","html_url":"https://github.com/r","assets":{}}""",
            """{"tag_name":"v1.0.3","html_url":"https://github.com/r","assets":[{"name":"a.apk"}]}""",
            """{"tag_name":"v1.0.3","html_url":"https://github.com/r","assets":[{"name":"a.apk","browser_download_url":"https://github.com/a","size":-1}]}""",
            """{"tag_name":"v1.0.3","html_url":"https://github.com/r","assets":[{"name":"a.apk","browser_download_url":"https://github.com/a","size":1.5}]}""",
            """{"tag_name":"v1.0.3","html_url":"https://github.com/r","assets":[]} trailing""",
        ).forEach { json ->
            expectFormatError { ReleaseParser.parse(json) }
        }
        assertEquals("v1.0.3", ReleaseParser.parse(
            """{"tag_name":"v1.0.3","html_url":"https://github.com/r","assets":[]}""",
        ).title)
    }

    private fun expectFormatError(block: () -> Unit) {
        try {
            block()
            fail("Expected ReleaseFormatException")
        } catch (_: ReleaseFormatException) {
            // expected
        }
    }
}
