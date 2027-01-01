package com.agy.remote.core

import android.content.Context
import androidx.webkit.WebViewCompat

enum class ProviderStatus {
    OK,
    OUTDATED,
    UNKNOWN_VERSION,
    MISSING_PROVIDER
}

data class WebViewProviderInfo(
    val packageName: String?,
    val versionName: String?,
    val majorVersion: Int?,
    val status: ProviderStatus
) {
    val shouldWarn: Boolean
        get() = status != ProviderStatus.OK
}

/**
 * Inspects Android System WebView provider compatibility across API 21-35 (ADR-001 & EC-01).
 * Pure-Kotlin parsing logic is separated from Android Context lookup for JVM testing.
 */
object WebViewVersionGuard {

    const val MIN_RECOMMENDED_MAJOR: Int = 90
    const val PLAY_STORE_WEBVIEW_PACKAGE: String = "com.google.android.webview"

    fun parseMajorVersion(versionName: String?): Int? {
        if (versionName.isNullOrBlank()) return null
        val firstToken = versionName.trim().substringBefore('.').takeWhile { it.isDigit() }
        if (firstToken.isEmpty()) return null
        return firstToken.toIntOrNull()?.takeIf { it > 0 }
    }

    fun evaluateProvider(packageName: String?, versionName: String?): WebViewProviderInfo {
        val cleanPackage = packageName?.trim()?.takeIf { it.isNotEmpty() }
        val cleanVersion = versionName?.trim()?.takeIf { it.isNotEmpty() }
        if (cleanPackage == null) {
            return WebViewProviderInfo(
                packageName = null,
                versionName = cleanVersion,
                majorVersion = null,
                status = ProviderStatus.MISSING_PROVIDER
            )
        }
        val major = parseMajorVersion(cleanVersion)
        val status = when {
            major == null -> ProviderStatus.UNKNOWN_VERSION
            major < MIN_RECOMMENDED_MAJOR -> ProviderStatus.OUTDATED
            else -> ProviderStatus.OK
        }
        return WebViewProviderInfo(
            packageName = cleanPackage,
            versionName = cleanVersion,
            majorVersion = major,
            status = status
        )
    }

    fun inspect(context: Context): WebViewProviderInfo {
        return try {
            val pkg = WebViewCompat.getCurrentWebViewPackage(context.applicationContext)
            evaluateProvider(pkg?.packageName, pkg?.versionName)
        } catch (_: Throwable) {
            evaluateProvider(packageName = null, versionName = null)
        }
    }

    /**
     * Safe diagnostics summary without device identifiers or session data (ADR-001).
     */
    fun buildDiagnosticsSummary(
        sdkInt: Int,
        appVersionName: String,
        providerInfo: WebViewProviderInfo
    ): String {
        val providerLabel = providerInfo.packageName ?: "unavailable"
        val versionLabel = providerInfo.versionName ?: "unknown"
        return "App v$appVersionName | Android API $sdkInt | WebView $providerLabel ($versionLabel)"
    }
}
