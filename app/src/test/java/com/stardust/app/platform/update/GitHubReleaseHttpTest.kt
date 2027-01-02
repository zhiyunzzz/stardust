package com.stardust.app.platform.update

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 更新检查的 HTTP 提示映射：403/429 必须明确是限流而不是普通网络失败。 */
class GitHubReleaseHttpTest {
    @Test
    fun forbiddenAndTooManyRequestsReportRateLimit() {
        listOf(403, 429).forEach { code ->
            val message = GitHubReleaseHttp.message(code)
            assertTrue("HTTP $code must mention rate limit: $message", message.contains("HTTP $code"))
            assertTrue("HTTP $code must mention 限流: $message", message.contains("限流"))
            assertTrue("HTTP $code must ask to retry later: $message", message.contains("稍后再试"))
        }
    }

    @Test
    fun otherStatusCodesKeepTheirOwnGuidance() {
        assertTrue(GitHubReleaseHttp.message(404).contains("暂无可用 Release"))
        assertTrue(GitHubReleaseHttp.message(301).contains("重定向"))
        assertTrue(GitHubReleaseHttp.message(503).contains("暂时不可用"))
        assertTrue(GitHubReleaseHttp.message(418).contains("HTTP 418"))
        assertFalse(GitHubReleaseHttp.message(404).contains("限流"))
        assertFalse(GitHubReleaseHttp.message(503).contains("限流"))
    }
}
