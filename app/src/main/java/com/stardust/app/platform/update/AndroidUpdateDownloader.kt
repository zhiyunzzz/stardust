package com.stardust.app.platform.update

import com.stardust.app.core.update.UpdateDownloader
import com.stardust.app.core.update.UpdateException
import com.stardust.app.core.update.UpdateUrlPolicy
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/**
 * Streams the chosen release asset into the app-private cache. Every hop,
 * including redirects, must be HTTPS on the GitHub allow-list; credentials and
 * cookies are never attached.
 */
class AndroidUpdateDownloader(private val versionName: String) : UpdateDownloader {
    override suspend fun download(
        url: String,
        destination: File,
        onProgress: (bytesDownloaded: Long, totalBytes: Long?) -> Unit,
    ) = withContext(Dispatchers.IO) {
        currentCoroutineContext().ensureActive()
        if (!UpdateUrlPolicy.isAllowed(url)) {
            throw UpdateException("下载地址不在允许的 GitHub HTTPS 主机范围内，已停止下载")
        }
        var currentUrl = url.trim()
        var redirects = 0
        while (true) {
            val connection = try {
                URL(currentUrl).openConnection() as HttpURLConnection
            } catch (e: IOException) {
                throw UpdateException("无法连接安装包下载地址，请检查网络后重试")
            }
            var followRedirect = false
            try {
                connection.requestMethod = "GET"
                connection.connectTimeout = CONNECT_TIMEOUT_MS
                connection.readTimeout = READ_TIMEOUT_MS
                connection.instanceFollowRedirects = false
                connection.useCaches = false
                connection.setRequestProperty("Accept", "application/octet-stream")
                connection.setRequestProperty("User-Agent", "Stardust/$versionName")
                val code = connection.responseCode
                if (code in REDIRECT_CODES) {
                    redirects += 1
                    if (redirects > UpdateUrlPolicy.MAX_REDIRECTS) {
                        throw UpdateException("下载重定向次数过多，已停止下载")
                    }
                    val location = connection.getHeaderField("Location")
                        ?: throw UpdateException("下载重定向缺少目标地址，已停止下载")
                    currentUrl = UpdateUrlPolicy.resolveAllowed(currentUrl, location)
                        ?: throw UpdateException("下载被重定向到不允许的地址，已停止下载")
                    followRedirect = true
                } else {
                    if (code != HttpURLConnection.HTTP_OK) throw UpdateException(downloadHttpMessage(code))
                    val total = connection.contentLengthLong.takeIf { it > 0L }
                    var downloaded = 0L
                    val buffer = ByteArray(32 * 1024)
                    connection.inputStream.use { input ->
                        destination.outputStream().use { output ->
                            while (true) {
                                currentCoroutineContext().ensureActive()
                                val read = input.read(buffer)
                                if (read < 0) break
                                if (read == 0) continue
                                output.write(buffer, 0, read)
                                downloaded += read
                                onProgress(downloaded, total)
                            }
                        }
                    }
                    onProgress(downloaded, total)
                    return@withContext
                }
            } catch (e: UpdateException) {
                throw e
            } catch (e: SocketTimeoutException) {
                throw UpdateException("下载超时，请检查网络后重试")
            } catch (e: IOException) {
                throw UpdateException("下载失败，请检查网络后重试")
            } finally {
                connection.disconnect()
            }
            if (!followRedirect) throw UpdateException("下载未能开始，请重试")
        }
    }

    private fun downloadHttpMessage(code: Int): String = when {
        code == 403 || code == 429 -> "安装包下载受限（HTTP $code），请稍后再试"
        code == 404 -> "安装包已不存在（HTTP 404），请重新检查更新"
        code in 300..399 -> "安装包下载重定向异常（HTTP $code），已停止下载"
        code in 500..599 -> "GitHub 下载服务暂时不可用（HTTP $code），请稍后重试"
        else -> "安装包下载失败（HTTP $code），请稍后重试"
    }

    companion object {
        const val CONNECT_TIMEOUT_MS = 15_000
        const val READ_TIMEOUT_MS = 30_000
        private val REDIRECT_CODES = setOf(301, 302, 303, 307, 308)
    }
}
