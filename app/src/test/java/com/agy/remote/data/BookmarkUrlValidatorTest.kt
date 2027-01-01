package com.agy.remote.data

import com.agy.remote.model.Bookmark
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BookmarkUrlValidatorTest {

    @Test
    fun acceptsValidRemoteHomeAndChildPathsAndCanonicalizes() {
        val home = BookmarkUrlValidator.validate("https://antigravity.google.com/remote")
        assertEquals(
            BookmarkUrlValidator.Result.Valid("https://antigravity.google.com/remote"),
            home
        )

        val trailingSlash = BookmarkUrlValidator.validate("https://antigravity.google.com/remote/")
        assertEquals(
            BookmarkUrlValidator.Result.Valid("https://antigravity.google.com/remote"),
            trailingSlash
        )

        val uppercaseAndDefaultPort =
            BookmarkUrlValidator.validate("HTTPS://ANTIGRAVITY.GOOGLE.COM:443/remote/session-42/")
        assertEquals(
            BookmarkUrlValidator.Result.Valid("https://antigravity.google.com/remote/session-42"),
            uppercaseAndDefaultPort
        )
    }

    @Test
    fun rejectsUntrustedHostsAndGoogleNonRemoteOrigins() {
        val blocked = listOf(
            "https://accounts.google.com/",
            "https://accounts.google.com/signin",
            "https://www.gstatic.com/remote",
            "https://example.org/remote",
            "https://antigravity.google.com.example.org/remote",
            "https://sub.antigravity.google.com/remote",
            "https://antigravity.google.com/",
            "https://antigravity.google.com/login",
            "https://antigravity.google.com/remote2"
        )
        for (url in blocked) {
            assertFalse("Expected invalid bookmark URL: $url", BookmarkUrlValidator.isBookmarkable(url))
        }
    }

    @Test
    fun rejectsNonHttpsNonStandardPortUserInfoQueryFragmentAndDangerousSchemes() {
        val blocked = listOf(
            "",
            "   ",
            "http://antigravity.google.com/remote",
            "https://antigravity.google.com:8443/remote",
            "https://antigravity.google.com:80/remote",
            "https://user:pass@antigravity.google.com/remote",
            "https://accounts.google.com@antigravity.google.com/remote",
            "https://antigravity.google.com/remote?token=secret",
            "https://antigravity.google.com/remote#section",
            "https://antigravity.google.com/remote/../other",
            "https://antigravity.google.com/remote/./a",
            "https://antigravity.google.com/remote//a",
            "https://antigravity.google.com/remote/%2e%2e/secret",
            "https://antigravity.google.com/remote/%2fsecret",
            "https://antigravity.google.com/remote/%00null",
            "https://antigravity.google.com/remote\\evil",
            "https://antigravity.google.com/remote\nnewline",
            "javascript:alert(1)",
            "file:///etc/passwd",
            "content://com.agy.remote/private",
            "intent://antigravity.google.com/remote"
        )
        for (url in blocked) {
            assertTrue(
                "Expected Invalid for $url",
                BookmarkUrlValidator.validate(url) is BookmarkUrlValidator.Result.Invalid
            )
        }
    }

    @Test
    fun rejectsOversizedUrlOverMaxLength() {
        val suffix = "a".repeat(Bookmark.MAX_URL_LENGTH)
        val oversized = "https://antigravity.google.com/remote/$suffix"
        assertTrue(BookmarkUrlValidator.validate(oversized) is BookmarkUrlValidator.Result.Invalid)
    }
}
