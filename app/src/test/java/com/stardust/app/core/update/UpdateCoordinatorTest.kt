package com.stardust.app.core.update

import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateCoordinatorTest {
    private val goodSha = "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"
    private val goodPayload = "abc".toByteArray()
    private val wrongSha = "0".repeat(64)
    private val tempDirs = mutableListOf<File>()

    @After
    fun cleanUp() {
        tempDirs.forEach { it.deleteRecursively() }
    }

    private class FakeInstaller(var permitted: Boolean = true) : ApkInstaller {
        var launchCount = 0
        var launched: File? = null
        var permissionOpenCount = 0
        var openPermissionResult = true
        var launchResult: InstallLaunchResult = InstallLaunchResult.Opened

        override fun canRequestPackageInstalls(): Boolean = permitted

        override fun openInstallPermissionSettings(): Boolean {
            permissionOpenCount += 1
            return openPermissionResult
        }

        override fun launchInstaller(apkFile: File): InstallLaunchResult {
            launchCount += 1
            launched = apkFile
            return launchResult
        }
    }

    private fun newDir(): File = Files.createTempDirectory("stardust-update-test").toFile().also { tempDirs += it }

    private fun releaseJson(
        tag: String = "v1.0.3",
        digest: String? = "sha256:$goodSha",
        size: Long? = goodPayload.size.toLong(),
        body: String = "修复若干问题",
        assetName: String = "app-release-signed.apk",
    ): String {
        val digestField = digest?.let { "\"digest\":\"$it\"" } ?: "\"digest\":null"
        val sizeField = size?.let { "\"size\":$it" } ?: "\"size\":null"
        return """
            {
              "tag_name": "$tag",
              "name": "星记 $tag",
              "body": "$body",
              "html_url": "https://github.com/zhiyunzzz/stardust/releases/tag/$tag",
              "assets": [
                {
                  "name": "$assetName",
                  "browser_download_url": "https://github.com/zhiyunzzz/stardust/releases/download/$tag/$assetName",
                  $sizeField,
                  $digestField
                }
              ]
            }
        """.trimIndent()
    }

    private fun newCoordinator(
        dir: File,
        installer: FakeInstaller,
        source: () -> String = { releaseJson() },
        downloader: UpdateDownloader = UpdateDownloader { _, destination, onProgress ->
            destination.parentFile?.mkdirs()
            destination.writeBytes(goodPayload)
            onProgress(goodPayload.size.toLong(), goodPayload.size.toLong())
        },
    ): UpdateCoordinator = UpdateCoordinator(
        versionName = "1.0.2",
        cacheDir = dir,
        source = ReleaseSource { source() },
        downloader = downloader,
        installer = installer,
        ioDispatcher = Dispatchers.Unconfined,
        mainDispatcher = Dispatchers.Unconfined,
        progressStepBytes = 1L,
    )

    @Test
    fun availableDownloadsVerifiesAndOpensInstaller() = runBlocking {
        val dir = newDir()
        val installer = FakeInstaller()
        var fetches = 0
        val coordinator = newCoordinator(
            dir = dir,
            installer = installer,
            source = {
                fetches += 1
                releaseJson()
            },
        )
        assertEquals(UpdateState.Idle, coordinator.state.value)

        coordinator.checkForUpdates()
        assertEquals(1, fetches)
        val available = coordinator.state.value as UpdateState.Available
        assertEquals(SemanticVersion(1, 0, 3), available.newVersion)
        assertEquals(goodSha, available.expectedSha256)
        assertEquals("app-release-signed.apk", available.asset.name)
        assertEquals(0, installer.launchCount)

        coordinator.downloadAndVerify()
        val ready = coordinator.state.value as UpdateState.ReadyToInstall
        assertEquals("stardust-v1.0.3.apk", ready.apkName)
        assertEquals(1, installer.launchCount)
        val launched = installer.launched!!
        assertTrue(launched.isFile)
        assertTrue(launched.canonicalPath.startsWith(File(dir, "updates").canonicalPath + File.separator))
        assertArrayEquals(goodPayload, launched.readBytes())

        coordinator.onHostResumed()
        assertEquals("already ready must not re-open installer on resume", 1, installer.launchCount)
        assertTrue(coordinator.state.value is UpdateState.ReadyToInstall)
    }

    @Test
    fun missingInstallPermissionIsResolvedOnlyAfterReValidatingOnResume() = runBlocking {
        val dir = newDir()
        val installer = FakeInstaller(permitted = false)
        val coordinator = newCoordinator(dir, installer)
        coordinator.checkForUpdates()
        coordinator.downloadAndVerify()
        val needs = coordinator.state.value as UpdateState.NeedsInstallPermission
        assertEquals("stardust-v1.0.3.apk", needs.apkName)
        assertEquals(0, installer.launchCount)
        assertTrue(File(File(dir, "updates"), needs.apkName).isFile)

        coordinator.onHostResumed()
        assertEquals(0, installer.launchCount)
        assertTrue(coordinator.state.value is UpdateState.NeedsInstallPermission)

        coordinator.requestInstallPermission()
        assertEquals(1, installer.permissionOpenCount)
        assertTrue(coordinator.state.value is UpdateState.NeedsInstallPermission)
        assertEquals(0, installer.launchCount)

        installer.permitted = true
        coordinator.onHostResumed()
        assertTrue(coordinator.state.value is UpdateState.ReadyToInstall)
        assertEquals(1, installer.launchCount)
        assertArrayEquals(goodPayload, installer.launched!!.readBytes())
    }

    @Test
    fun checksumMismatchDeletesArtifactAndNeverLaunchesInstaller() = runBlocking {
        val dir = newDir()
        val installer = FakeInstaller()
        val coordinator = newCoordinator(dir, installer, source = { releaseJson(digest = "sha256:$wrongSha") })
        coordinator.checkForUpdates()
        assertEquals(wrongSha, (coordinator.state.value as UpdateState.Available).expectedSha256)

        coordinator.downloadAndVerify()
        val failed = coordinator.state.value as UpdateState.Failed
        assertEquals(UpdateRetry.DOWNLOAD, failed.retry)
        assertTrue(failed.message.contains("SHA-256"))
        assertEquals(0, installer.launchCount)
        assertTrue(File(dir, "updates").listFiles().orEmpty().isEmpty())

        coordinator.installVerified()
        val expired = coordinator.state.value as UpdateState.Failed
        assertEquals(UpdateRetry.CHECK, expired.retry)
        assertEquals(0, installer.launchCount)
    }

    @Test
    fun sizeMismatchDeletesArtifactAndNeverLaunchesInstaller() = runBlocking {
        val dir = newDir()
        val installer = FakeInstaller()
        val coordinator = newCoordinator(dir, installer, source = { releaseJson(size = goodPayload.size + 1L) })
        coordinator.checkForUpdates()
        coordinator.downloadAndVerify()
        val failed = coordinator.state.value as UpdateState.Failed
        assertEquals(UpdateRetry.DOWNLOAD, failed.retry)
        assertTrue(failed.message.contains("大小"))
        assertEquals(0, installer.launchCount)
        assertTrue(File(dir, "updates").listFiles().orEmpty().isEmpty())
    }

    @Test
    fun tamperedCachedArtifactIsRejectedBeforeInstallerHandOff() = runBlocking {
        val dir = newDir()
        val installer = FakeInstaller(permitted = false)
        val coordinator = newCoordinator(dir, installer)
        coordinator.checkForUpdates()
        coordinator.downloadAndVerify()
        val apk = File(File(dir, "updates"), (coordinator.state.value as UpdateState.NeedsInstallPermission).apkName)
        assertTrue(apk.isFile)
        apk.writeBytes("tampered-after-verification".toByteArray())

        installer.permitted = true
        coordinator.onHostResumed()
        val failed = coordinator.state.value as UpdateState.Failed
        assertEquals(UpdateRetry.CHECK, failed.retry)
        assertTrue(failed.message.contains("SHA-256"))
        assertEquals(0, installer.launchCount)
        assertFalse(apk.exists())
    }

    @Test
    fun downloaderNetworkFailureReportsRetryableStateAndCleansPartialFile() = runBlocking {
        val dir = newDir()
        val installer = FakeInstaller()
        val downloader = UpdateDownloader { _, destination, _ ->
            destination.parentFile?.mkdirs()
            destination.writeText("partial")
            throw UpdateException("下载超时，请检查网络后重试")
        }
        val coordinator = newCoordinator(dir, installer, downloader = downloader)
        coordinator.checkForUpdates()
        coordinator.downloadAndVerify()
        val failed = coordinator.state.value as UpdateState.Failed
        assertEquals("下载超时，请检查网络后重试", failed.message)
        assertEquals(UpdateRetry.DOWNLOAD, failed.retry)
        assertEquals(0, installer.launchCount)
        assertTrue(File(dir, "updates").listFiles().orEmpty().isEmpty())
    }

    @Test
    fun permissionAndInstallerLaunchFailuresAreSurfaced() = runBlocking {
        val dir = newDir()
        val installer = FakeInstaller(permitted = false)
        installer.openPermissionResult = false
        val coordinator = newCoordinator(dir, installer)
        coordinator.checkForUpdates()
        coordinator.downloadAndVerify()
        assertTrue(coordinator.state.value is UpdateState.NeedsInstallPermission)

        coordinator.requestInstallPermission()
        val permissionFailed = coordinator.state.value as UpdateState.Failed
        assertEquals(UpdateRetry.INSTALL, permissionFailed.retry)
        assertTrue(permissionFailed.message.contains("授权页"))

        // Even if permission is now granted, resume alone only continues a pending
        // permission step; the explicit retry re-hashes and hands off.
        installer.permitted = true
        coordinator.onHostResumed()
        assertTrue(coordinator.state.value is UpdateState.Failed)
        assertEquals(0, installer.launchCount)
        installer.launchResult = InstallLaunchResult.Failed("未能打开系统安装器，请重试")
        coordinator.installVerified()
        val launchFailed = coordinator.state.value as UpdateState.Failed
        assertEquals("未能打开系统安装器，请重试", launchFailed.message)
        assertEquals(UpdateRetry.INSTALL, launchFailed.retry)
        assertEquals(1, installer.launchCount)

        installer.launchResult = InstallLaunchResult.Opened
        coordinator.installVerified()
        assertTrue(coordinator.state.value is UpdateState.ReadyToInstall)
        assertEquals(2, installer.launchCount)
    }

    @Test
    fun checkOutcomesCoverUpToDateUnrecognizedMissingAssetMissingDigestAndNetworkFailure() = runBlocking {
        val dir = newDir()
        val installer = FakeInstaller()
        var payload = releaseJson(tag = "v1.0.2")
        val coordinator = newCoordinator(dir, installer, source = { payload })

        coordinator.checkForUpdates()
        assertEquals(UpdateState.UpToDate("1.0.2"), coordinator.state.value)

        payload = releaseJson(tag = "v2.0.0-beta")
        coordinator.checkForUpdates()
        var failed = coordinator.state.value as UpdateState.Failed
        assertEquals(UpdateRetry.CHECK, failed.retry)
        assertTrue(failed.message.contains("无法识别发布版本"))

        payload = releaseJson(assetName = "notes.txt")
        coordinator.checkForUpdates()
        failed = coordinator.state.value as UpdateState.Failed
        assertEquals(UpdateRetry.CHECK, failed.retry)
        assertTrue(failed.message.contains("未附带 APK"))

        payload = releaseJson(digest = null, body = "当前版本没有校验值")
        coordinator.checkForUpdates()
        failed = coordinator.state.value as UpdateState.Failed
        assertEquals(UpdateRetry.CHECK, failed.retry)
        assertTrue(failed.message.contains("SHA-256"))

        payload = releaseJson(digest = "md5:${"a".repeat(32)}")
        coordinator.checkForUpdates()
        failed = coordinator.state.value as UpdateState.Failed
        assertEquals(UpdateRetry.CHECK, failed.retry)
        assertTrue(failed.message.contains("SHA-256"))

        payload = "{not json"
        coordinator.checkForUpdates()
        failed = coordinator.state.value as UpdateState.Failed
        assertEquals(UpdateRetry.CHECK, failed.retry)
        assertTrue(failed.message.contains("JSON"))

        payload = releaseJson(digest = null, body = "校验值：SHA-256: $goodSha")
        coordinator.checkForUpdates()
        val available = coordinator.state.value as UpdateState.Available
        assertEquals(goodSha, available.expectedSha256)

        // A failed re-check must invalidate the previously offered release.
        payload = "{broken"
        coordinator.checkForUpdates()
        assertEquals(UpdateRetry.CHECK, (coordinator.state.value as UpdateState.Failed).retry)
        coordinator.downloadAndVerify()
        assertTrue(coordinator.state.value is UpdateState.Failed)
        assertEquals(0, installer.launchCount)
        assertFalse(File(dir, "updates").exists())
    }

    @Test
    fun missingDigestBlocksDownloadAndInstallerHandOff() = runBlocking {
        val dir = newDir()
        val installer = FakeInstaller()
        var downloads = 0
        val downloader = UpdateDownloader { _, _, _ -> downloads += 1 }
        val coordinator = newCoordinator(
            dir,
            installer,
            source = { releaseJson(digest = null, body = "这一版没有提供任何校验值") },
            downloader = downloader,
        )
        coordinator.checkForUpdates()
        val failed = coordinator.state.value as UpdateState.Failed
        assertEquals(UpdateRetry.CHECK, failed.retry)
        assertTrue(failed.message.contains("SHA-256"))
        assertEquals("missing hash must not trigger a download", 0, downloads)
        assertFalse(File(dir, "updates").exists())
        assertEquals(0, installer.launchCount)
        coordinator.downloadAndVerify()
        assertTrue(coordinator.state.value is UpdateState.Failed)
        assertEquals(0, downloads)
        assertEquals(0, installer.launchCount)
    }

    @Test
    fun conflictingReleaseNoteHashesBlockDownloadAndInstallerHandOff() = runBlocking {
        val dir = newDir()
        val installer = FakeInstaller()
        var downloads = 0
        val downloader = UpdateDownloader { _, _, _ -> downloads += 1 }
        val other = "cd".repeat(32)
        val coordinator = newCoordinator(
            dir,
            installer,
            // JSON string escape: the two hashes are on separate lines of the release notes body.
            source = { releaseJson(digest = null, body = "sha256: $goodSha\\nsha256: $other") },
            downloader = downloader,
        )
        coordinator.checkForUpdates()
        val failed = coordinator.state.value as UpdateState.Failed
        assertEquals(UpdateRetry.CHECK, failed.retry)
        assertTrue(failed.message.contains("冲突"))
        assertEquals("conflicting hashes must not trigger a download", 0, downloads)
        assertFalse(File(dir, "updates").exists())
        assertEquals(0, installer.launchCount)
        coordinator.downloadAndVerify()
        assertTrue(coordinator.state.value is UpdateState.Failed)
        assertEquals(0, downloads)
        assertEquals(0, installer.launchCount)
    }

    @Test
    fun disposingCancelsPendingUpdateAndRemovesCachedArtifacts() = runBlocking {
        val dir = newDir()
        val installer = FakeInstaller(permitted = false)
        val coordinator = newCoordinator(dir, installer)
        coordinator.checkForUpdates()
        coordinator.downloadAndVerify()
        val updatesDir = File(dir, "updates")
        assertNotNull(updatesDir.listFiles()?.singleOrNull())

        coordinator.dispose()
        assertEquals(UpdateState.Idle, coordinator.state.value)
        assertTrue(updatesDir.listFiles().orEmpty().isEmpty())
        coordinator.installVerified()
        val failed = coordinator.state.value as UpdateState.Failed
        assertEquals(UpdateRetry.CHECK, failed.retry)
        assertEquals(0, installer.launchCount)
    }
}
