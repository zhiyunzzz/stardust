package com.stardust.app.core.update

import java.net.MalformedURLException
import java.net.URL
import java.util.Locale

/**
 * Update traffic is limited to GitHub's HTTPS release endpoints. Redirects
 * must stay on the allow-list (asset downloads normally hop from github.com to
 * a release-assets / objects host).
 */
object UpdateUrlPolicy {
    const val MAX_REDIRECTS = 5
    val ALLOWED_HOSTS: Set<String> = setOf(
        "github.com",
        "objects.githubusercontent.com",
        "release-assets.githubusercontent.com",
    )

    fun isAllowed(raw: String): Boolean = parseAllowed(raw) != null

    /** Resolves a redirect Location against the current URL, or returns null if it leaves the allow-list. */
    fun resolveAllowed(base: String, location: String): String? {
        val baseUrl = parseAllowed(base) ?: return null
        val target = try {
            URL(baseUrl, location)
        } catch (_: MalformedURLException) {
            return null
        }
        return if (isAllowedTarget(target)) target.toString() else null
    }

    private fun parseAllowed(raw: String): URL? {
        val parsed = try {
            URL(raw.trim())
        } catch (_: MalformedURLException) {
            return null
        }
        return if (isAllowedTarget(parsed)) parsed else null
    }

    private fun isAllowedTarget(url: URL): Boolean {
        if (!url.protocol.equals("https", ignoreCase = true)) return false
        if (url.userInfo != null) return false
        if (url.port != -1 && url.port != 443) return false
        val host = url.host.lowercase(Locale.ROOT)
        return host in ALLOWED_HOSTS
    }
}
