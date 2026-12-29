package com.stardust.app.core.update

import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

enum class UpdateRetry { CHECK, DOWNLOAD, INSTALL }

sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data class UpToDate(val currentVersion: String) : UpdateState
    data class Available(
        val release: UpdateRelease,
        val newVersion: SemanticVersion,
        val asset: UpdateAsset,
        val expectedSha256: String,
    ) : UpdateState
    data class Downloading(
        val release: UpdateRelease,
        val bytesDownloaded: Long,
        val totalBytes: Long?,
    ) : UpdateState
    data class Verifying(val release: UpdateRelease) : UpdateState
    data class NeedsInstallPermission(val release: UpdateRelease, val apkName: String) : UpdateState
    data class ReadyToInstall(val release: UpdateRelease, val apkName: String) : UpdateState
    data class Failed(val message: String, val retry: UpdateRetry) : UpdateState
}

sealed interface InstallLaunchResult {
    data object Opened : InstallLaunchResult
    data object PermissionRequired : InstallLaunchResult
    data class Failed(val message: String) : InstallLaunchResult
}

fun interface ReleaseSource {
    suspend fun fetchLatestReleaseJson(): String
}

fun interface UpdateDownloader {
    suspend fun download(
        url: String,
        destination: File,
        onProgress: (bytesDownloaded: Long, totalBytes: Long?) -> Unit,
    )
}

interface ApkInstaller {
    fun canRequestPackageInstalls(): Boolean
    fun openInstallPermissionSettings(): Boolean
    fun launchInstaller(apkFile: File): InstallLaunchResult
}

/**
 * Manual-only update state machine: check -> download -> verify -> hand off to
 * the system installer. No periodic work, no silent download, and the installer
 * is never invoked unless the downloaded bytes match the release's SHA-256.
 */
class UpdateCoordinator(
    private val versionName: String,
    cacheDir: File?,
    private val source: ReleaseSource,
    private val downloader: UpdateDownloader,
    private val installer: ApkInstaller,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val mainDispatcher: CoroutineDispatcher = Dispatchers.Main,
    private val progressStepBytes: Long = 64L * 1024L,
) {
    private val workDir: File? = cacheDir?.let { File(it, "updates") }
    private val _state = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val state: StateFlow<UpdateState> = _state.asStateFlow()

    // Read by progress callbacks on the IO dispatcher and written by cancel() on
    // the main thread; volatile keeps cancellation/generation checks visible.
    @Volatile
    private var generation = 0L
    private var activeJob: Job? = null
    private var pendingRelease: UpdateRelease? = null
    private var pendingAsset: UpdateAsset? = null
    private var pendingSha256: String? = null
    private var cachedApk: File? = null

    /**
     * Cancels any in-flight check/download/verification and clears cached update
     * artifacts. Safe to call from UI disposal or when the user starts over.
     */
    fun cancel() {
        generation += 1
        activeJob?.cancel()
        activeJob = null
        pendingRelease = null
        pendingAsset = null
        pendingSha256 = null
        cachedApk = null
        deleteWorkFiles()
        _state.value = UpdateState.Idle
    }

    fun dispose() = cancel()

    private fun begin(job: Job?): Long {
        generation += 1
        val previous = activeJob
        if (previous != null && previous !== job) previous.cancel()
        activeJob = job
        return generation
    }

    private fun deleteWorkFiles() {
        val dir = workDir ?: return
        try {
            dir.listFiles()?.forEach { if (it.isFile) it.delete() }
        } catch (_: SecurityException) {
            // Best-effort cache cleanup; the next operation reports real I/O failures.
        }
    }

    suspend fun checkForUpdates() {
        val job = currentCoroutineContext()[Job]
        val gen = begin(job)
        pendingRelease = null
        pendingAsset = null
        pendingSha256 = null
        cachedApk = null
        deleteWorkFiles()
        _state.value = UpdateState.Checking
        try {
            val raw = withContext(ioDispatcher) {
                currentCoroutineContext().ensureActive()
                source.fetchLatestReleaseJson()
            }
            val release = ReleaseParser.parse(raw)
            currentCoroutineContext().ensureActive()
            if (generation != gen) return
            when (ReleaseVersion.verdict(versionName, release.tagName)) {
                VersionVerdict.UP_TO_DATE -> {
                    _state.value = UpdateState.UpToDate(versionName)
                }
                VersionVerdict.UNRECOGNIZED -> {
                    _state.value = UpdateState.Failed(
                        "无法识别发布版本「${release.tagName}」，未执行更新",
                        UpdateRetry.CHECK,
                    )
                }
                VersionVerdict.UPDATE_AVAILABLE -> {
                    val remoteVersion = ReleaseVersion.parseTag(release.tagName)
                    if (remoteVersion == null) {
                        _state.value = UpdateState.Failed(
                            "无法识别发布版本「${release.tagName}」，未执行更新",
                            UpdateRetry.CHECK,
                        )
                        return
                    }
                    when (val selection = ReleasePlanner.selectApkAsset(release.assets)) {
                        ApkAssetSelection.NoApk -> _state.value = UpdateState.Failed(
                            "该版本未附带 APK 安装包，未下载",
                            UpdateRetry.CHECK,
                        )
                        is ApkAssetSelection.Ambiguous -> _state.value = UpdateState.Failed(
                            "发布中存在多个 APK（${selection.names.joinToString("、")}），无法确定要下载的安装包",
                            UpdateRetry.CHECK,
                        )
                        is ApkAssetSelection.Selected -> {
                            val expected = ReleasePlanner.expectedSha256(release, selection.asset)
                            if (expected == null) {
                                _state.value = UpdateState.Failed(
                                    "该 Release 未提供可核验的 SHA-256，未下载、未安装",
                                    UpdateRetry.CHECK,
                                )
                            } else {
                                pendingRelease = release
                                pendingAsset = selection.asset
                                pendingSha256 = expected
                                _state.value = UpdateState.Available(
                                    release = release,
                                    newVersion = remoteVersion,
                                    asset = selection.asset,
                                    expectedSha256 = expected,
                                )
                            }
                        }
                    }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: ReleaseFormatException) {
            if (generation == gen) {
                _state.value = UpdateState.Failed(
                    e.message ?: "发布数据格式异常，无法检查更新",
                    UpdateRetry.CHECK,
                )
            }
        } catch (e: UpdateException) {
            if (generation == gen) {
                _state.value = UpdateState.Failed(
                    e.message ?: "检查更新失败，请重试",
                    UpdateRetry.CHECK,
                )
            }
        } catch (e: Exception) {
            if (generation == gen) {
                _state.value = UpdateState.Failed("检查更新失败，请重试", UpdateRetry.CHECK)
            }
        } finally {
            if (generation == gen) activeJob = null
        }
    }

    suspend fun downloadAndVerify() {
        val release = pendingRelease
        val asset = pendingAsset
        val expected = pendingSha256
        if (release == null || asset == null || expected == null) {
            if (_state.value is UpdateState.Available) {
                _state.value = UpdateState.Failed("更新信息已失效，请重新检查更新", UpdateRetry.CHECK)
            }
            return
        }
        val dir = workDir
        if (dir == null) {
            _state.value = UpdateState.Failed("无法访问应用缓存目录，已停止下载", UpdateRetry.DOWNLOAD)
            return
        }
        val job = currentCoroutineContext()[Job]
        val gen = begin(job)
        val safeTag = release.tagName.replace(Regex("[^A-Za-z0-9._-]"), "_")
        val partial = File(dir, "stardust-$safeTag.apk.part")
        val finalApk = File(dir, "stardust-$safeTag.apk")
        cachedApk = null
        _state.value = UpdateState.Downloading(release, bytesDownloaded = 0L, totalBytes = asset.sizeBytes)
        var lastReported = 0L
        var observedTotal = asset.sizeBytes
        try {
            withContext(ioDispatcher) {
                currentCoroutineContext().ensureActive()
                deleteWorkFiles()
                if (!dir.exists() && !dir.mkdirs()) {
                    throw UpdateException("无法访问应用缓存目录，已停止下载")
                }
                partial.delete()
                finalApk.delete()
                downloader.download(asset.downloadUrl, partial) { bytes, total ->
                    if (generation != gen) return@download
                    if (total != null && total > 0) observedTotal = total
                    val reportedTotal = observedTotal ?: total?.takeIf { it > 0 }
                    val completed = reportedTotal != null && bytes >= reportedTotal
                    if (bytes < 0) return@download
                    if (bytes == 0L || bytes - lastReported >= progressStepBytes || completed) {
                        lastReported = bytes
                        _state.value = UpdateState.Downloading(release, bytes, reportedTotal)
                    }
                }
                currentCoroutineContext().ensureActive()
                if (generation != gen) return@withContext
                val length = partial.length()
                if (asset.sizeBytes != null && length != asset.sizeBytes) {
                    throw UpdateException("安装包大小与发布信息不一致，已删除下载内容并阻止安装")
                }
                _state.value = UpdateState.Downloading(release, length, observedTotal)
                _state.value = UpdateState.Verifying(release)
                val actual = partial.inputStream().use { ApkDigest.sha256Hex(it) }
                if (!ApkDigest.constantTimeEqualsHex(expected, actual)) {
                    throw UpdateException("安装包 SHA-256 校验未通过，已删除下载内容并阻止安装")
                }
                finalApk.delete()
                if (!partial.renameTo(finalApk)) {
                    throw UpdateException("无法保存已校验的安装包，请重试")
                }
            }
            if (generation != gen) return
            cachedApk = finalApk
            if (!installer.canRequestPackageInstalls()) {
                _state.value = UpdateState.NeedsInstallPermission(release, finalApk.name)
                return
            }
            launchVerified(release, finalApk, gen)
        } catch (e: CancellationException) {
            if (generation == gen) {
                partial.delete()
                finalApk.delete()
                cachedApk = null
            }
            throw e
        } catch (e: UpdateException) {
            failDownload(gen, e.message ?: "下载或校验失败，请重试")
        } catch (e: Exception) {
            failDownload(gen, "下载或校验失败，请检查网络后重试")
        } finally {
            if (generation == gen) activeJob = null
        }
    }

    private fun failDownload(gen: Long, message: String) {
        if (generation != gen) return
        deleteWorkFiles()
        cachedApk = null
        _state.value = UpdateState.Failed(message, UpdateRetry.DOWNLOAD)
    }

    /**
     * Re-hashes the cached APK before every installer hand-off, including after
     * returning from the "install unknown apps" settings page.
     */
    suspend fun installVerified() {
        val release = pendingRelease
        val apk = cachedApk
        val expected = pendingSha256
        if (release == null || apk == null || expected == null || !apk.isFile) {
            _state.value = UpdateState.Failed("安装包已失效，请重新检查更新", UpdateRetry.CHECK)
            return
        }
        val job = currentCoroutineContext()[Job]
        val gen = begin(job)
        try {
            _state.value = UpdateState.Verifying(release)
            val valid = withContext(ioDispatcher) {
                currentCoroutineContext().ensureActive()
                if (!apk.isFile) {
                    false
                } else {
                    val actual = apk.inputStream().use { ApkDigest.sha256Hex(it) }
                    ApkDigest.constantTimeEqualsHex(expected, actual)
                }
            }
            if (generation != gen) return
            if (!valid) {
                apk.delete()
                cachedApk = null
                _state.value = UpdateState.Failed(
                    "安装包 SHA-256 校验未通过，已删除文件并阻止安装",
                    UpdateRetry.CHECK,
                )
                return
            }
            if (!installer.canRequestPackageInstalls()) {
                _state.value = UpdateState.NeedsInstallPermission(release, apk.name)
                return
            }
            launchVerified(release, apk, gen)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (generation == gen) {
                _state.value = UpdateState.Failed("重新校验安装包失败，请重试", UpdateRetry.INSTALL)
            }
        } finally {
            if (generation == gen) activeJob = null
        }
    }

    private suspend fun launchVerified(release: UpdateRelease, apk: File, gen: Long) {
        val result = try {
            withContext(mainDispatcher) { installer.launchInstaller(apk) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: SecurityException) {
            InstallLaunchResult.Failed("无法授予系统安装器读取安装包的权限，已停止安装")
        } catch (e: Exception) {
            InstallLaunchResult.Failed("未能打开系统安装器，请重试")
        }
        if (generation != gen) return
        when (result) {
            InstallLaunchResult.Opened -> _state.value = UpdateState.ReadyToInstall(release, apk.name)
            InstallLaunchResult.PermissionRequired -> {
                _state.value = UpdateState.NeedsInstallPermission(release, apk.name)
            }
            is InstallLaunchResult.Failed -> {
                _state.value = UpdateState.Failed(result.message, UpdateRetry.INSTALL)
            }
        }
    }

    /** Called when the settings host resumes; only completes the previously blocked permission step. */
    suspend fun onHostResumed() {
        val current = _state.value
        if (current is UpdateState.NeedsInstallPermission && installer.canRequestPackageInstalls()) {
            installVerified()
        }
    }

    suspend fun requestInstallPermission() {
        val opened = try {
            withContext(mainDispatcher) { installer.openInstallPermissionSettings() }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            false
        }
        if (!opened) {
            _state.value = UpdateState.Failed(
                "无法打开「安装未知应用」授权页，请到系统设置手动允许",
                UpdateRetry.INSTALL,
            )
        }
    }
}
