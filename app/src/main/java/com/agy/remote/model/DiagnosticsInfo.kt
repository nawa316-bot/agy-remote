package com.agy.remote.model

/**
 * Sanitized device & WebView diagnostics for Settings sheet per ADR-001 §7 and UI_SPEC §3.6.
 * Contains no device identifiers, account information, or session contents.
 */
data class DiagnosticsInfo(
    val appVersionName: String,
    val androidApiLevel: Int,
    val webViewPackageName: String?,
    val webViewVersionName: String?,
    val isWebViewOutdated: Boolean
)
