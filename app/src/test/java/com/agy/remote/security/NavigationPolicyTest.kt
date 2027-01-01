package com.agy.remote.security

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NavigationPolicyTest {

    @Test
    fun trustedRemoteAndGoogleOriginsAreAllowed() {
        assertEquals(
            NavigationDecision.ALLOW_REMOTE,
            NavigationPolicy.decide("https://antigravity.google.com/remote")
        )
        assertEquals(
            NavigationDecision.ALLOW_REMOTE,
            NavigationPolicy.decide("https://ANTIGRAVITY.GOOGLE.COM/remote/session-123")
        )
        assertEquals(
            NavigationDecision.ALLOW_REMOTE,
            NavigationPolicy.decide("https://antigravity.google.com:443/remote")
        )
        assertEquals(
            NavigationDecision.ALLOW_GOOGLE_WEB,
            NavigationPolicy.decide("https://accounts.google.com/")
        )
        assertEquals(
            NavigationDecision.ALLOW_GOOGLE_WEB,
            NavigationPolicy.decide("https://www.gstatic.com/")
        )
        assertEquals(
            NavigationDecision.ALLOW_GOOGLE_WEB,
            NavigationPolicy.decide("https://fonts.googleapis.com/css2?family=Inter")
        )
    }

    @Test
    fun externalOriginsAreNeverTreatedAsInternal() {
        val example = NavigationPolicy.evaluate("https://example.org/")
        assertEquals(NavigationDecision.OPEN_EXTERNAL, example.decision)
        assertEquals(ExternalLinkKind.HTTPS, example.externalLinkKind)

        val spoofingPrefix = NavigationPolicy.evaluate("https://antigravity.google.com.example.org/")
        assertEquals(NavigationDecision.OPEN_EXTERNAL, spoofingPrefix.decision)
        assertFalse(NavigationPolicy.isInternalAllowed("https://antigravity.google.com.example.org/"))

        val queryBypass = NavigationPolicy.evaluate("https://example.org/?next=accounts.google.com")
        assertEquals(NavigationDecision.OPEN_EXTERNAL, queryBypass.decision)
        assertFalse(NavigationPolicy.isInternalAllowed("https://example.org/?next=accounts.google.com"))

        val httpExternal = NavigationPolicy.evaluate("http://example.org/docs")
        assertEquals(NavigationDecision.OPEN_EXTERNAL, httpExternal.decision)
        assertEquals(ExternalLinkKind.HTTP_REQUIRES_CONFIRMATION, httpExternal.externalLinkKind)
    }

    @Test
    fun dangerousSchemesCleartextGoogleAndMalformedInputsAreBlocked() {
        val blockedInputs = listOf(
            null,
            "",
            "   ",
            "https://accounts.google.com@example.org/",
            "http://antigravity.google.com/remote",
            "http://accounts.google.com/",
            "https://antigravity.google.com:8443/remote",
            "https://accounts.google.com:8443/",
            "file:///etc/passwd",
            "javascript:alert(1)",
            "content://com.agy.remote/private",
            "intent://scan/#Intent;scheme=zxing;end",
            "data:text/html,<script>alert(1)</script>",
            "blob:https://antigravity.google.com/1234",
            "https://antigravity.google.com/remote\n",
            "https://antigravity.google.com/remote\r\n",
            "https://antigravity.google.com\\@example.org/",
            "https:///remote",
            "https://antigravity.google.com:99999/remote",
            "https://antigravity.google.com:abc/remote",
            "https://antigravity.google.com:0443/remote",
            "https://antigravity.google.com/remote/%ZZ",
            "https://antigravity.google.com/remote/%00",
            "https://antigravity.g\u043e\u043egle.com/remote",
            "not-a-url"
        )

        for (input in blockedInputs) {
            assertEquals(
                "Expected BLOCK for input: $input",
                NavigationDecision.BLOCK,
                NavigationPolicy.decide(input)
            )
        }
    }

    @Test
    fun bookmarkCanonicalizationEnforcesStrictRemoteRoutes() {
        assertEquals(
            "https://antigravity.google.com/remote",
            NavigationPolicy.canonicalizeBookmarkUrl("https://antigravity.google.com/remote")
        )
        assertEquals(
            "https://antigravity.google.com/remote",
            NavigationPolicy.canonicalizeBookmarkUrl("https://ANTIGRAVITY.GOOGLE.COM/remote/")
        )
        assertEquals(
            "https://antigravity.google.com/remote/sessions/abc-123",
            NavigationPolicy.canonicalizeBookmarkUrl("https://antigravity.google.com/remote/sessions/abc-123/")
        )

        val nonBookmarkable = listOf(
            "https://accounts.google.com/",
            "https://www.gstatic.com/",
            "https://antigravity.google.com/",
            "https://antigravity.google.com/other",
            "https://antigravity.google.com/remote?token=secret",
            "https://antigravity.google.com/remote#access_token=123",
            "https://antigravity.google.com/remote/../admin",
            "https://antigravity.google.com/remote//double",
            "https://antigravity.google.com/remote/%2f..",
            "https://example.org/remote"
        )
        for (url in nonBookmarkable) {
            assertNull("Expected non-bookmarkable: $url", NavigationPolicy.canonicalizeBookmarkUrl(url))
            assertFalse(NavigationPolicy.isBookmarkableRemoteUrl(url))
        }
    }

    @Test
    fun safeOriginDisplayRedactsQueryPathAndUserinfo() {
        assertEquals(
            "https://antigravity.google.com",
            NavigationPolicy.extractSafeOriginForDisplay(
                "https://antigravity.google.com/remote/session?secret=123#frag"
            )
        )
        assertEquals(
            "situs tidak dikenal",
            NavigationPolicy.extractSafeOriginForDisplay("javascript:alert(1)")
        )
    }

    @Test
    fun directDownloadAllowsHttpsOnlyAndBlocksCleartextOrScripts() {
        assertTrue(NavigationPolicy.isSafeDirectDownloadUrl("https://antigravity.google.com/files/report.txt"))
        assertTrue(NavigationPolicy.isSafeDirectDownloadUrl("https://storage.googleapis.com/bucket/a.zip"))
        assertTrue(NavigationPolicy.isSafeDirectDownloadUrl("https://example.org/file.pdf"))
        assertFalse(NavigationPolicy.isSafeDirectDownloadUrl("http://example.org/file.pdf"))
        assertFalse(NavigationPolicy.isSafeDirectDownloadUrl("blob:https://antigravity.google.com/abc"))
        assertFalse(NavigationPolicy.isSafeDirectDownloadUrl("file:///sdcard/a.txt"))
    }
}
