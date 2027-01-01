package com.agy.remote.data

import com.agy.remote.model.Bookmark
import java.net.URI
import java.net.URISyntaxException
import java.util.Locale

/**
 * Pure-Kotlin strict validator and canonicalizer for Session Bookmarks per ADR-005 §3 and ADR-004 §3.
 *
 * Baseline policy:
 * - Exact scheme `https`
 * - Exact host `antigravity.google.com` (ASCII, normalized via Locale.ROOT)
 * - Default port (-1) or 443 only
 * - No userinfo, no query, no fragment, no backslashes, no control/whitespace chars
 * - Path must be `/remote` or a clean child path `/remote/...` without traversal or ambiguous encoding
 */
object BookmarkUrlValidator {

    const val REMOTE_HOST = "antigravity.google.com"
    const val REMOTE_HOME_URL = "https://antigravity.google.com/remote"
    private const val REMOTE_PATH_PREFIX = "/remote"

    sealed class Result {
        data class Valid(val canonicalUrl: String) : Result()
        data class Invalid(val reason: String) : Result()
    }

    fun validate(rawUrl: String?): Result {
        if (rawUrl.isNullOrEmpty()) {
            return Result.Invalid("URL bookmark kosong.")
        }
        if (rawUrl.length > Bookmark.MAX_URL_LENGTH) {
            return Result.Invalid("URL melebihi batas ${Bookmark.MAX_URL_LENGTH} karakter.")
        }
        for (ch in rawUrl) {
            if (ch.code <= 0x20 || ch.code == 0x7F) {
                return Result.Invalid("URL mengandung karakter kontrol atau spasi tidak valid.")
            }
            if (ch == '\\') {
                return Result.Invalid("URL mengandung backslash yang tidak diizinkan.")
            }
        }
        if (rawUrl.contains('?') || rawUrl.contains('#')) {
            return Result.Invalid(
                "URL dengan query atau fragment tidak didukung untuk bookmark demi keamanan sesi."
            )
        }

        val uri = try {
            URI(rawUrl)
        } catch (_: URISyntaxException) {
            return Result.Invalid("Format URL tidak valid.")
        }

        if (!uri.isAbsolute) {
            return Result.Invalid("URL harus absolut.")
        }

        val scheme = uri.scheme?.lowercase(Locale.ROOT)
        if (scheme != "https") {
            return Result.Invalid("Hanya skema HTTPS yang diizinkan untuk bookmark.")
        }

        if (uri.rawUserInfo != null || uri.userInfo != null) {
            return Result.Invalid("URL bookmark tidak boleh mengandung userinfo.")
        }

        val rawAuthority = uri.rawAuthority
        if (rawAuthority.isNullOrEmpty() || rawAuthority.contains('@')) {
            return Result.Invalid("Authority URL tidak valid atau ambigu.")
        }

        val host = uri.host?.lowercase(Locale.ROOT)
        if (host.isNullOrEmpty() || !isAsciiHost(host)) {
            return Result.Invalid("Host URL tidak valid.")
        }
        if (host != REMOTE_HOST) {
            return Result.Invalid("Hanya URL pada https://$REMOTE_HOST yang dapat disimpan.")
        }

        // Reject ambiguous authority syntax (e.g. empty port "host:" or multiple colons)
        val colonIndex = rawAuthority.indexOf(':')
        if (colonIndex >= 0) {
            val portPart = rawAuthority.substring(colonIndex + 1)
            if (portPart.isEmpty() || !portPart.all { it in '0'..'9' }) {
                return Result.Invalid("Port pada URL tidak valid.")
            }
        }

        val port = uri.port
        if (port != -1 && port != 443) {
            return Result.Invalid("Hanya port HTTPS standar (443) yang diizinkan.")
        }

        if (uri.rawQuery != null || uri.rawFragment != null) {
            return Result.Invalid("Query dan fragment tidak diizinkan pada bookmark.")
        }

        val rawPath = uri.rawPath ?: ""
        val normalizedPath = validateAndNormalizePath(rawPath)
            ?: return Result.Invalid(
                "Hanya rute $REMOTE_PATH_PREFIX atau sub-rute $REMOTE_PATH_PREFIX/... yang valid."
            )

        return Result.Valid("https://$REMOTE_HOST$normalizedPath")
    }

    fun isBookmarkable(rawUrl: String?): Boolean = validate(rawUrl) is Result.Valid

    private fun isAsciiHost(host: String): Boolean {
        for (ch in host) {
            if (ch.code > 0x7F) return false
        }
        return true
    }

    private fun validateAndNormalizePath(rawPath: String): String? {
        if (rawPath.isEmpty() || !rawPath.startsWith("/")) return null
        if (rawPath.contains("//")) return null

        // Verify percent-encoding integrity and reject encoded separators/traversal/null bytes
        var i = 0
        while (i < rawPath.length) {
            if (rawPath[i] == '%') {
                if (i + 2 >= rawPath.length) return null
                val h1 = rawPath[i + 1]
                val h2 = rawPath[i + 2]
                if (!isHexDigit(h1) || !isHexDigit(h2)) return null
                val byteVal = ((hexValue(h1) shl 4) or hexValue(h2))
                // Reject %00, control bytes, encoded '/', encoded '\', encoded '?' / '#'
                if (byteVal <= 0x20 || byteVal == 0x7F || byteVal == 0x2F || byteVal == 0x5C ||
                    byteVal == 0x3F || byteVal == 0x23
                ) {
                    return null
                }
                i += 3
            } else {
                i++
            }
        }

        val trimmedTrailing = if (rawPath.length > 1 && rawPath.endsWith("/")) {
            rawPath.substring(0, rawPath.length - 1)
        } else {
            rawPath
        }

        if (trimmedTrailing != REMOTE_PATH_PREFIX &&
            !trimmedTrailing.startsWith("$REMOTE_PATH_PREFIX/")
        ) {
            return null
        }

        val segments = trimmedTrailing.substring(1).split('/')
        for (segment in segments) {
            if (segment.isEmpty()) return null
            val lowerSegment = segment.lowercase(Locale.ROOT)
            if (lowerSegment == "." || lowerSegment == ".." ||
                lowerSegment == "%2e" || lowerSegment == "%2e%2e" ||
                lowerSegment == ".%2e" || lowerSegment == "%2e."
            ) {
                return null
            }
        }

        return trimmedTrailing
    }

    private fun isHexDigit(ch: Char): Boolean =
        ch in '0'..'9' || ch in 'a'..'f' || ch in 'A'..'F'

    private fun hexValue(ch: Char): Int = when (ch) {
        in '0'..'9' -> ch - '0'
        in 'a'..'f' -> 10 + (ch - 'a')
        in 'A'..'F' -> 10 + (ch - 'A')
        else -> -1
    }
}
