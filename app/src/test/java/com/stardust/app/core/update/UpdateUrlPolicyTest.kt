package com.stardust.app.core.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateUrlPolicyTest {
    @Test
    fun allowsOnlyHttpsOnExplicitGitHubHosts() {
        assertTrue(UpdateUrlPolicy.isAllowed("https://github.com/zhiyunzzz/stardust/releases/latest"))
        assertTrue(UpdateUrlPolicy.isAllowed("https://OBJECTS.githubusercontent.com/a.apk"))
        assertTrue(UpdateUrlPolicy.isAllowed("https://release-assets.githubusercontent.com/a.apk?sig=1"))
        assertTrue(UpdateUrlPolicy.isAllowed("https://github.com:443/a"))
        assertFalse(UpdateUrlPolicy.isAllowed("http://github.com/a"))
        assertFalse(UpdateUrlPolicy.isAllowed("https://github.com:8443/a"))
        assertFalse(UpdateUrlPolicy.isAllowed("https://user:pass@github.com/a"))
        assertFalse(UpdateUrlPolicy.isAllowed("https://github.com.evil.example/a"))
        assertFalse(UpdateUrlPolicy.isAllowed("https://evil.example/github.com/a"))
        assertFalse(UpdateUrlPolicy.isAllowed("https://api.github.com/repos/a/b/releases/latest"))
        assertFalse(UpdateUrlPolicy.isAllowed("file:///tmp/a.apk"))
        assertFalse(UpdateUrlPolicy.isAllowed("not a url"))
    }

    @Test
    fun redirectsMustResolveInsideTheAllowList() {
        val base = "https://github.com/zhiyunzzz/stardust/releases/download/v1.0.3/app-release-signed.apk"
        assertEquals(
            "https://release-assets.githubusercontent.com/github-production-release-asset/1",
            UpdateUrlPolicy.resolveAllowed(base, "https://release-assets.githubusercontent.com/github-production-release-asset/1"),
        )
        assertEquals("https://github.com/other", UpdateUrlPolicy.resolveAllowed(base, "/other"))
        assertNull(UpdateUrlPolicy.resolveAllowed(base, "http://release-assets.githubusercontent.com/a"))
        assertNull(UpdateUrlPolicy.resolveAllowed(base, "https://evil.example/a"))
        assertNull(UpdateUrlPolicy.resolveAllowed(base, "//evil.example/a"))
        assertNull(UpdateUrlPolicy.resolveAllowed("https://evil.example/base", "https://github.com/a"))
        assertNull(UpdateUrlPolicy.resolveAllowed(base, "https://user@github.com/a"))
        assertEquals(5, UpdateUrlPolicy.MAX_REDIRECTS)
    }
}
