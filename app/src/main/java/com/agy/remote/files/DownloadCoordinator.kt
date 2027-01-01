package com.agy.remote.files

import android.app.Activity
import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import android.os.Environment
import androidx.appcompat.app.AlertDialog
import com.agy.remote.R
import com.agy.remote.security.NavigationPolicy
import com.agy.remote.ui.WindowPolicy
import java.net.URI
import java.net.URLDecoder
import java.util.Locale

enum class DownloadRoute {
    DIRECT_DOWNLOAD_MANAGER,
    OPEN_IN_BROWSER_FALLBACK,
    REJECT
}

/**
 * Coordinates safe WebView file downloads without exporting WebView credentials (ADR-004 §6).
 *
 * - Never copies Cookie, Authorization, or session tokens to DownloadManager
 * - Uses app-specific external files directory (API 21+ safe, no storage permission needed)
 * - Routes blob:/data: downloads to browser fallback explanation
 * - Sanitizes untrusted Content-Disposition filenames against path traversal & control chars (CR-03)
 */
class DownloadCoordinator(
    private val isPrivacyShieldEnabled: () -> Boolean = { false },
    private val onUserMessage: (String) -> Unit
) {

    companion object {
        const val MAX_FILENAME_LENGTH: Int = 120
        private const val DEFAULT_FILENAME: String = "download"

        private val DISPOSITION_EXT_REGEX =
            Regex("filename\\*\\s*=\\s*(?:UTF-8''|utf-8'')([^;\\r\\n]+)", RegexOption.IGNORE_CASE)
        private val DISPOSITION_QUOTED_REGEX =
            Regex("filename\\s*=\\s*\"([^\"]+)\"", RegexOption.IGNORE_CASE)
        private val DISPOSITION_PLAIN_REGEX =
            Regex("filename\\s*=\\s*([^;\\r\\n]+)", RegexOption.IGNORE_CASE)
        private val EXECUTABLE_EXTENSIONS = setOf(".apk", ".xapk", ".apkm", ".dex", ".so")

        fun classifyDownload(pageUrl: String?, downloadUrl: String?): DownloadRoute {
            if (!NavigationPolicy.isInternalAllowed(pageUrl)) {
                return DownloadRoute.REJECT
            }
            val trimmed = downloadUrl?.trim().orEmpty()
            if (trimmed.isEmpty()) {
                return DownloadRoute.REJECT
            }
            val lower = trimmed.lowercase(Locale.ROOT)
            if (lower.startsWith("blob:") || lower.startsWith("data:")) {
                return DownloadRoute.OPEN_IN_BROWSER_FALLBACK
            }
            return if (NavigationPolicy.isSafeDirectDownloadUrl(trimmed)) {
                DownloadRoute.DIRECT_DOWNLOAD_MANAGER
            } else {
                DownloadRoute.REJECT
            }
        }

        fun sanitizeFilename(
            contentDisposition: String?,
            url: String?,
            mimeType: String? = null
        ): String {
            val rawCandidate = extractFromContentDisposition(contentDisposition)
                ?: extractFromUrlPath(url)
                ?: DEFAULT_FILENAME

            // Strip any path prefix using both Unix and Windows separators.
            val baseName = rawCandidate
                .substringAfterLast('/')
                .substringAfterLast('\\')

            val cleanedBuilder = StringBuilder(baseName.length)
            for (ch in baseName) {
                val code = ch.code
                if (code <= 0x1F || code == 0x7F) continue
                when (ch) {
                    '<', '>', ':', '"', '|', '?', '*', '/', '\\' -> cleanedBuilder.append('_')
                    else -> cleanedBuilder.append(ch)
                }
            }

            val strippedDots = cleanedBuilder.toString().trim()
            // CR-03: Reject candidates consisting solely of dots/whitespace (".", "..", "...", etc.)
            // BEFORE replacing traversal sequences so "..." maps cleanly to "download".
            var cleaned = if (strippedDots.isEmpty() || strippedDots.all { it == '.' || it.isWhitespace() }) {
                DEFAULT_FILENAME
            } else {
                var normalized = strippedDots
                while (normalized.contains("..")) {
                    normalized = normalized.replace("..", "_")
                }
                normalized = normalized.trim().trim('.')
                if (normalized.isEmpty() || normalized.none { it.isLetterOrDigit() }) {
                    DEFAULT_FILENAME
                } else {
                    normalized
                }
            }

            if (cleaned.length > MAX_FILENAME_LENGTH) {
                val dotIndex = cleaned.lastIndexOf('.')
                cleaned = if (dotIndex in 1 until cleaned.length - 1 && (cleaned.length - dotIndex) <= 12) {
                    val ext = cleaned.substring(dotIndex)
                    cleaned.substring(0, MAX_FILENAME_LENGTH - ext.length) + ext
                } else {
                    cleaned.substring(0, MAX_FILENAME_LENGTH)
                }
            }

            if (!cleaned.contains('.') && !mimeType.isNullOrBlank()) {
                val ext = extensionForSafeMime(mimeType)
                if (ext != null && cleaned.length + ext.length <= MAX_FILENAME_LENGTH) {
                    cleaned += ext
                }
            }

            return cleaned
        }

        fun isExecutableOrApkFilename(filename: String): Boolean {
            val lower = filename.lowercase(Locale.ROOT)
            return EXECUTABLE_EXTENSIONS.any { lower.endsWith(it) }
        }

        private fun extractFromContentDisposition(disposition: String?): String? {
            if (disposition.isNullOrBlank()) return null
            DISPOSITION_EXT_REGEX.find(disposition)?.groupValues?.getOrNull(1)?.let { encoded ->
                return try {
                    URLDecoder.decode(encoded.trim(), "UTF-8")
                } catch (_: Throwable) {
                    encoded.trim()
                }
            }
            DISPOSITION_QUOTED_REGEX.find(disposition)?.groupValues?.getOrNull(1)?.let {
                return it.trim()
            }
            DISPOSITION_PLAIN_REGEX.find(disposition)?.groupValues?.getOrNull(1)?.let {
                return it.trim().trim('"')
            }
            return null
        }

        private fun extractFromUrlPath(url: String?): String? {
            if (url.isNullOrBlank()) return null
            return try {
                val path = URI(url).path ?: return null
                path.substringAfterLast('/').takeIf { it.isNotBlank() }
            } catch (_: Throwable) {
                null
            }
        }

        private fun extensionForSafeMime(mimeType: String): String? {
            return when (mimeType.substringBefore(';').trim().lowercase(Locale.ROOT)) {
                "text/plain" -> ".txt"
                "application/json" -> ".json"
                "application/pdf" -> ".pdf"
                "image/png" -> ".png"
                "image/jpeg" -> ".jpg"
                "application/zip" -> ".zip"
                else -> null
            }
        }
    }

    fun handleDownload(
        activity: Activity,
        pageUrl: String?,
        url: String?,
        contentDisposition: String?,
        mimeType: String?,
        onOpenInBrowserFallback: () -> Unit
    ) {
        if (activity.isFinishing || activity.isDestroyed) return

        when (classifyDownload(pageUrl, url)) {
            DownloadRoute.REJECT -> {
                onUserMessage(activity.getString(R.string.navigation_blocked_message))
                return
            }
            DownloadRoute.OPEN_IN_BROWSER_FALLBACK -> {
                val dialog = AlertDialog.Builder(activity)
                    .setTitle(R.string.download_browser_required_title)
                    .setMessage(R.string.download_browser_required_message)
                    .setPositiveButton(R.string.action_open_in_browser) { _, _ ->
                        onOpenInBrowserFallback()
                    }
                    .setNegativeButton(R.string.action_cancel, null)
                    .create()
                WindowPolicy.applyPrivacyShield(dialog.window, isPrivacyShieldEnabled())
                dialog.show()
                return
            }
            DownloadRoute.DIRECT_DOWNLOAD_MANAGER -> {
                val safeUrl = url ?: return
                val safeFilename = sanitizeFilename(contentDisposition, safeUrl, mimeType)
                val safeOrigin = NavigationPolicy.extractSafeOriginForDisplay(safeUrl)

                val dialog = AlertDialog.Builder(activity)
                    .setTitle(R.string.download_confirm_title)
                    .setMessage(
                        activity.getString(
                            R.string.download_confirm_message,
                            safeFilename,
                            safeOrigin
                        )
                    )
                    .setPositiveButton(R.string.action_download) { _, _ ->
                        enqueueAppSpecificDownload(activity, safeUrl, safeFilename, mimeType)
                    }
                    .setNeutralButton(R.string.action_open_in_browser) { _, _ ->
                        onOpenInBrowserFallback()
                    }
                    .setNegativeButton(R.string.action_cancel, null)
                    .create()
                WindowPolicy.applyPrivacyShield(dialog.window, isPrivacyShieldEnabled())
                dialog.show()
            }
        }
    }

    private fun enqueueAppSpecificDownload(
        context: Context,
        url: String,
        safeFilename: String,
        mimeType: String?
    ) {
        try {
            val downloadManager =
                context.getSystemService(Context.DOWNLOAD_SERVICE) as? DownloadManager
            if (downloadManager == null) {
                onUserMessage(context.getString(R.string.download_failed_message))
                return
            }

            // ADR-004 §6: Do NOT copy Cookie, Authorization, or WebView headers.
            val request = DownloadManager.Request(Uri.parse(url)).apply {
                setTitle(safeFilename)
                if (!mimeType.isNullOrBlank() && !isExecutableOrApkFilename(safeFilename)) {
                    setMimeType(mimeType.substringBefore(';').trim())
                }
                setNotificationVisibility(
                    DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED
                )
                setDestinationInExternalFilesDir(
                    context.applicationContext,
                    Environment.DIRECTORY_DOWNLOADS,
                    safeFilename
                )
            }
            downloadManager.enqueue(request)
            onUserMessage(context.getString(R.string.download_started_message, safeFilename))
        } catch (_: Throwable) {
            onUserMessage(context.getString(R.string.download_failed_message))
        }
    }
}
