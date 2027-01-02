package com.stardust.app.platform.update

import com.stardust.app.core.update.ReleaseSource
import com.stardust.app.core.update.UpdateException
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/**
 * Anonymous, read-only GET of the single public "latest release" document.
 * No token, cookie or device identifier is attached. The caller only invokes
 * this after the user taps the manual check button.
 */
class GitHubReleaseSource(private val versionName: String) : ReleaseSource {
    override suspend fun fetchLatestReleaseJson(): String = withContext(Dispatchers.IO) {
        currentCoroutineContext().ensureActive()
        val connection = try {
            URL(API_ENDPOINT).openConnection() as HttpURLConnection
        } catch (e: IOException) {
            throw UpdateException("无法连接 GitHub，请检查网络后重试")
        }
        try {
            connection.requestMethod = "GET"
            connection.connectTimeout = CONNECT_TIMEOUT_MS
            connection.readTimeout = READ_TIMEOUT_MS
            connection.instanceFollowRedirects = false
            connection.useCaches = false
            connection.setRequestProperty("Accept", "application/vnd.github+json")
            connection.setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
            connection.setRequestProperty("User-Agent", "Stardust/$versionName")
            val code = connection.responseCode
            if (code != HttpURLConnection.HTTP_OK) throw UpdateException(GitHubReleaseHttp.message(code))
            currentCoroutineContext().ensureActive()
            readBounded(connection.inputStream)
        } catch (e: UpdateException) {
            throw e
        } catch (e: SocketTimeoutException) {
            throw UpdateException("检查更新超时，请稍后重试")
        } catch (e: IOException) {
            throw UpdateException("无法连接 GitHub，请检查网络后重试")
        } finally {
            connection.disconnect()
        }
    }

    private fun readBounded(stream: InputStream): String {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(8 * 1024)
        var total = 0
        stream.use { input ->
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                total += read
                if (total > MAX_RESPONSE_BYTES) {
                    throw UpdateException("GitHub 返回的更新信息过长，已停止解析")
                }
                output.write(buffer, 0, read)
            }
        }
        return output.toString(Charsets.UTF_8.name())
    }

    companion object {
        const val API_ENDPOINT = "https://api.github.com/repos/zhiyunzzz/stardust/releases/latest"
        const val CONNECT_TIMEOUT_MS = 10_000
        const val READ_TIMEOUT_MS = 20_000
        const val MAX_RESPONSE_BYTES = 1_000_000
    }
}

/**
 * HTTP 状态码到可读提示的纯映射。403/429 单独提示匿名限流，避免用户把
 * GitHub 的限流误判为网络故障而反复重试；不包含任何重试退避或自动轮询。
 */
internal object GitHubReleaseHttp {
    fun message(code: Int): String = when {
        code == 403 || code == 429 ->
            "GitHub 请求受限（HTTP $code，匿名访问可能已被限流），请稍后再试"
        code == 404 -> "仓库暂无可用 Release（HTTP 404）"
        code in 300..399 -> "GitHub 返回了意外重定向（HTTP $code），已停止检查"
        code in 500..599 -> "GitHub 服务暂时不可用（HTTP $code），请稍后重试"
        else -> "检查更新失败（HTTP $code），请稍后重试"
    }
}
