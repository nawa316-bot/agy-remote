package com.agy.remote.security

import java.net.URI
import java.net.URISyntaxException
import java.util.Locale

enum class NavigationDecision {
    ALLOW_REMOTE,
    ALLOW_GOOGLE_WEB,
    OPEN_EXTERNAL,
    BLOCK
}

enum class ExternalLinkKind {
    NONE,
    HTTPS,
    HTTP_REQUIRES_CONFIRMATION
}

data class NavigationAssessment(
    val decision: NavigationDecision,
    val normalizedUrl: String? = null,
    val normalizedHost: String? = null,
    val externalLinkKind: ExternalLinkKind = ExternalLinkKind.NONE,
    val reason: String = ""
)

/**
 * Pure-Kotlin single source of truth for top-level navigation, bookmark validation,
 * safe retry targets, and direct download URL checks (ADR-004 & ADR-005).
 */
object NavigationPolicy {

    const val REMOTE_HOME_URL: String = "https://antigravity.google.com/remote"
    const val REMOTE_HOST: String = "antigravity.google.com"
    const val AUTH_HOST: String = "accounts.google.com"
    const val MAX_URL_LENGTH: Int = 2048

    private val TRUSTED_GOOGLE_SUBDOMAIN_SUFFIXES: List<String> = listOf(
        ".google.com",
        ".googleapis.com",
        ".gstatic.com"
    )

    private val DANGEROUS_SCHEMES: Set<String> = setOf(
        "javascript",
        "file",
        "content",
        "intent",
        "data",
        "blob"
    )

    private val ASCII_HOST_REGEX = Regex("^[a-z0-9.-]+$")
    private val PORT_DIGITS_REGEX = Regex("^[1-9][0-9]{0,4}$")

    fun decide(rawUrl: String?): NavigationDecision = evaluate(rawUrl).decision

    fun evaluate(rawUrl: String?): NavigationAssessment {
        if (rawUrl.isNullOrEmpty()) {
            return NavigationAssessment(NavigationDecision.BLOCK, reason = "empty_url")
        }
        if (rawUrl.length > MAX_URL_LENGTH) {
            return NavigationAssessment(NavigationDecision.BLOCK, reason = "url_too_long")
        }
        if (hasForbiddenCharacters(rawUrl)) {
            return NavigationAssessment(NavigationDecision.BLOCK, reason = "forbidden_characters")
        }
        if (hasMalformedPercentEncoding(rawUrl)) {
            return NavigationAssessment(NavigationDecision.BLOCK, reason = "malformed_encoding")
        }

        val uri = try {
            URI(rawUrl)
        } catch (_: URISyntaxException) {
            return NavigationAssessment(NavigationDecision.BLOCK, reason = "invalid_uri_syntax")
        }

        if (!uri.isAbsolute) {
            return NavigationAssessment(NavigationDecision.BLOCK, reason = "not_absolute")
        }

        val scheme = uri.scheme?.lowercase(Locale.ROOT)
            ?: return NavigationAssessment(NavigationDecision.BLOCK, reason = "missing_scheme")

        if (scheme in DANGEROUS_SCHEMES) {
            return NavigationAssessment(NavigationDecision.BLOCK, reason = "dangerous_scheme")
        }

        if (scheme != "https" && scheme != "http") {
            return NavigationAssessment(NavigationDecision.BLOCK, reason = "disallowed_scheme")
        }

        val rawAuthority = uri.rawAuthority
        if (rawAuthority.isNullOrEmpty()) {
            return NavigationAssessment(NavigationDecision.BLOCK, reason = "missing_authority")
        }
        if (uri.rawUserInfo != null || rawAuthority.contains('@')) {
            return NavigationAssessment(NavigationDecision.BLOCK, reason = "userinfo_forbidden")
        }

        val rawHost = uri.host
        if (rawHost.isNullOrEmpty()) {
            return NavigationAssessment(NavigationDecision.BLOCK, reason = "missing_host")
        }

        val host = rawHost.lowercase(Locale.ROOT)
        if (!isValidAsciiHostname(host)) {
            return NavigationAssessment(NavigationDecision.BLOCK, reason = "invalid_host")
        }

        val validatedPort = validatePort(rawAuthority, uri.port)
            ?: return NavigationAssessment(NavigationDecision.BLOCK, reason = "invalid_port")

        val isRemote = isRemoteHost(host)
        val isGoogleWeb = !isRemote && isTrustedGoogleHost(host)

        if (isRemote || isGoogleWeb) {
            if (scheme != "https") {
                return NavigationAssessment(
                    decision = NavigationDecision.BLOCK,
                    normalizedHost = host,
                    reason = "cleartext_trusted_host"
                )
            }
            if (validatedPort != -1 && validatedPort != 443) {
                return NavigationAssessment(
                    decision = NavigationDecision.BLOCK,
                    normalizedHost = host,
                    reason = "non_standard_port_trusted_host"
                )
            }
            return NavigationAssessment(
                decision = if (isRemote) NavigationDecision.ALLOW_REMOTE else NavigationDecision.ALLOW_GOOGLE_WEB,
                normalizedUrl = rawUrl,
                normalizedHost = host,
                reason = if (isRemote) "trusted_remote" else "trusted_google_web"
            )
        }

        val linkKind = if (scheme == "https") {
            ExternalLinkKind.HTTPS
        } else {
            ExternalLinkKind.HTTP_REQUIRES_CONFIRMATION
        }
        return NavigationAssessment(
            decision = NavigationDecision.OPEN_EXTERNAL,
            normalizedUrl = rawUrl,
            normalizedHost = host,
            externalLinkKind = linkKind,
            reason = "external_origin"
        )
    }

    fun isInternalAllowed(rawUrl: String?): Boolean {
        val decision = decide(rawUrl)
        return decision == NavigationDecision.ALLOW_REMOTE || decision == NavigationDecision.ALLOW_GOOGLE_WEB
    }

    fun isAuthOrigin(rawUrl: String?): Boolean {
        val assessment = evaluate(rawUrl)
        return assessment.decision == NavigationDecision.ALLOW_GOOGLE_WEB &&
            assessment.normalizedHost == AUTH_HOST
    }

    /**
     * Strict Session Bookmark validator & canonicalizer (ADR-005 §3):
     * - HTTPS on exact host `antigravity.google.com`, default or 443 port
     * - Path `/remote` or child `/remote/...` with no traversal or double slashes
     * - No query, no fragment, no userinfo, no encoded path separators
     */
    fun canonicalizeBookmarkUrl(rawUrl: String?): String? {
        val assessment = evaluate(rawUrl)
        if (assessment.decision != NavigationDecision.ALLOW_REMOTE) {
            return null
        }

        val uri = try {
            URI(rawUrl)
        } catch (_: URISyntaxException) {
            return null
        }

        if (uri.rawQuery != null || uri.rawFragment != null) {
            return null
        }

        val rawPath = uri.rawPath ?: return null
        if (rawPath.isEmpty() || rawPath.contains("//")) {
            return null
        }
        val lowerPath = rawPath.lowercase(Locale.ROOT)
        if (lowerPath.contains("%2f") ||
            lowerPath.contains("%5c") ||
            lowerPath.contains("%00") ||
            lowerPath.contains("%2e")
        ) {
            return null
        }

        val trimmedPath = if (rawPath.length > "/remote".length && rawPath.endsWith("/")) {
            rawPath.dropLast(1)
        } else {
            rawPath
        }

        val normalizedPath = if (trimmedPath == "/remote/") "/remote" else trimmedPath
        if (normalizedPath != "/remote" && !normalizedPath.startsWith("/remote/")) {
            return null
        }

        val segments = normalizedPath.split('/').drop(1)
        if (segments.any { it.isEmpty() || it == "." || it == ".." }) {
            return null
        }

        val canonical = "https://$REMOTE_HOST$normalizedPath"
        return if (canonical.length <= MAX_URL_LENGTH) canonical else null
    }

    fun isBookmarkableRemoteUrl(rawUrl: String?): Boolean = canonicalizeBookmarkUrl(rawUrl) != null

    /**
     * Safe GET target for retryMainFrame() and session recovery (ADR-002 & ADR-004).
     */
    fun isSafeRemoteRetryUrl(rawUrl: String?): Boolean {
        val assessment = evaluate(rawUrl)
        if (assessment.decision != NavigationDecision.ALLOW_REMOTE) {
            return false
        }
        val uri = try {
            URI(rawUrl)
        } catch (_: URISyntaxException) {
            return false
        }
        val path = uri.rawPath ?: return false
        return path == "/remote" || path.startsWith("/remote/")
    }

    /**
     * Direct DownloadManager target validation (ADR-004 §6): HTTPS only, no credentials/userinfo.
     */
    fun isSafeDirectDownloadUrl(rawUrl: String?): Boolean {
        val assessment = evaluate(rawUrl)
        return when (assessment.decision) {
            NavigationDecision.ALLOW_REMOTE,
            NavigationDecision.ALLOW_GOOGLE_WEB -> true
            NavigationDecision.OPEN_EXTERNAL -> assessment.externalLinkKind == ExternalLinkKind.HTTPS
            NavigationDecision.BLOCK -> false
        }
    }

    /**
     * Extracts sanitized `scheme://host` for dialogs and debug logs without path, query, or fragment.
     */
    fun extractSafeOriginForDisplay(rawUrl: String?): String {
        if (rawUrl.isNullOrBlank()) return "situs tidak dikenal"
        return try {
            val uri = URI(rawUrl)
            val scheme = uri.scheme?.lowercase(Locale.ROOT)
            val host = uri.host?.lowercase(Locale.ROOT)
            if ((scheme == "https" || scheme == "http") && !host.isNullOrBlank() && isValidAsciiHostname(host)) {
                "$scheme://$host"
            } else {
                "situs tidak dikenal"
            }
        } catch (_: URISyntaxException) {
            "situs tidak dikenal"
        }
    }

    private fun isRemoteHost(host: String): Boolean = host == REMOTE_HOST

    private fun isTrustedGoogleHost(host: String): Boolean {
        if (host == AUTH_HOST) return true
        return TRUSTED_GOOGLE_SUBDOMAIN_SUFFIXES.any { suffix ->
            host.endsWith(suffix) && host.length > suffix.length
        }
    }

    private fun hasForbiddenCharacters(input: String): Boolean {
        for (ch in input) {
            val code = ch.code
            if (code <= 0x20 || code == 0x7F || ch == '\\') {
                return true
            }
        }
        return false
    }

    private fun hasMalformedPercentEncoding(input: String): Boolean {
        var i = 0
        while (i < input.length) {
            if (input[i] == '%') {
                if (i + 2 >= input.length) return true
                val h1 = input[i + 1]
                val h2 = input[i + 2]
                if (!isHexDigit(h1) || !isHexDigit(h2)) return true
                val byteVal = ((hexValue(h1) shl 4) or hexValue(h2))
                if (byteVal <= 0x1F || byteVal == 0x7F) return true
                i += 3
            } else {
                i++
            }
        }
        return false
    }

    private fun isHexDigit(c: Char): Boolean =
        (c in '0'..'9') || (c in 'a'..'f') || (c in 'A'..'F')

    private fun hexValue(c: Char): Int = when (c) {
        in '0'..'9' -> c - '0'
        in 'a'..'f' -> c - 'a' + 10
        else -> c - 'A' + 10
    }

    private fun isValidAsciiHostname(host: String): Boolean {
        if (host.isEmpty() || host.length > 253) return false
        if (!ASCII_HOST_REGEX.matches(host)) return false
        if (host.startsWith('.') || host.endsWith('.') || host.contains("..")) return false
        val labels = host.split('.')
        if (labels.size < 2) return false
        return labels.all { label ->
            label.isNotEmpty() &&
                label.length <= 63 &&
                !label.startsWith('-') &&
                !label.endsWith('-')
        }
    }

    private fun validatePort(rawAuthority: String, uriPort: Int): Int? {
        val colonIndex = rawAuthority.indexOf(':')
        if (colonIndex == -1) {
            return if (uriPort == -1) -1 else null
        }
        if (rawAuthority.indexOf(':', colonIndex + 1) != -1) {
            return null
        }
        val portText = rawAuthority.substring(colonIndex + 1)
        if (!PORT_DIGITS_REGEX.matches(portText)) {
            return null
        }
        val parsed = portText.toIntOrNull() ?: return null
        if (parsed !in 1..65535 || parsed != uriPort) {
            return null
        }
        return parsed
    }
}
