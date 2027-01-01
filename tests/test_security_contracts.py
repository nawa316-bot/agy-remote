"""Static security contract tests for AGY Remote (proj-41e685d5).

Deterministic, stdlib-only regression suite executed inside WorkspaceSandbox
(no Android SDK / Gradle required). Every assertion maps to ADR-004 security
boundary and the QA_VERIFICATION focus:
  - WebView hardening across API 21-35
  - Strict domain allowlist (no subdomain/scheme confusion)
  - JS / scheme injection prevention (no @JavascriptInterface, no JS eval)
  - FLAG_SECURE privacy shield wiring
  - OAuth integrity WITHOUT any CAPTCHA bypass

Run:  python3 -m unittest discover -s tests -v
"""

import re
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
MAIN = ROOT / "app" / "src" / "main"

WEBVIEW_KT = "app/src/main/java/com/agy/remote/core/RemoteWebView.kt"
POLICY_KT = "app/src/main/java/com/agy/remote/security/NavigationPolicy.kt"
CLIENT_KT = "app/src/main/java/com/agy/remote/core/RemoteWebViewClient.kt"
MANIFEST_XML = "app/src/main/AndroidManifest.xml"
NSC_XML = "app/src/main/res/xml/network_security_config.xml"
WINDOW_POLICY_KT = "app/src/main/java/com/agy/remote/ui/WindowPolicy.kt"
DOWNLOAD_KT = "app/src/main/java/com/agy/remote/files/DownloadCoordinator.kt"
FILECHOOSER_KT = "app/src/main/java/com/agy/remote/files/FileChooserCoordinator.kt"
MAIN_ACTIVITY_KT = "app/src/main/java/com/agy/remote/MainActivity.kt"
APP_SETTINGS_KT = "app/src/main/java/com/agy/remote/model/AppSettings.kt"

FORBIDDEN_TOKENS = (
    "recaptcha",
    "captcha_token",
    "solvecaptcha",
    "autofill_credentials",
    "autosubmit",
    "bypass_captcha",
    "ignore_ssl",
    "proceed_on_ssl",
)


def read(rel_path):
    return (ROOT / rel_path).read_text(encoding="utf-8")


def kotlin_sources():
    return sorted((MAIN / "java").rglob("*.kt"))


def all_kotlin_text():
    return {p.relative_to(ROOT).as_posix(): p.read_text(encoding="utf-8") for p in kotlin_sources()}


class WebViewHardeningTest(unittest.TestCase):
    """MASVS-PLATFORM-2 / ADR-004 §2: strict WebSettings baseline."""

    def setUp(self):
        self.src = read(WEBVIEW_KT)

    def test_file_access_disabled(self):
        self.assertIn("allowFileAccess = false", self.src)

    def test_file_url_bridge_disabled(self):
        self.assertIn("allowFileAccessFromFileURLs = false", self.src)
        self.assertIn("allowUniversalAccessFromFileURLs = false", self.src)

    def test_mixed_content_never_allowed(self):
        self.assertIn("mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW", self.src)

    def test_password_manager_disabled(self):
        self.assertIn("savePassword = false", self.src)

    def test_popup_windows_disabled(self):
        self.assertIn("javaScriptCanOpenWindowsAutomatically = false", self.src)
        self.assertIn("setSupportMultipleWindows(false)", self.src)

    def test_debugging_bound_to_build_config_only(self):
        self.assertIn("WebView.setWebContentsDebuggingEnabled(BuildConfig.DEBUG)", self.src)
        self.assertNotIn("setWebContentsDebuggingEnabled(true)", self.src)

    def test_safe_browsing_enabled_when_supported(self):
        self.assertIn("WebViewFeature.SAFE_BROWSING_ENABLE", self.src)
        self.assertIn("setSafeBrowsingEnabled(this, true)", self.src)

    def test_user_agent_not_spoofed(self):
        # ADR-003 Decision 1: spoofing UA would break third-party content negotiation.
        self.assertNotIn("userAgentString =", self.src)


class JsInjectionSurfaceTest(unittest.TestCase):
    """MASVS-CODE-4 / ADR-004 §4: zero native<->JS bridge surface."""

    def setUp(self):
        self.sources = all_kotlin_text()

    def test_no_javascript_interface_exposed(self):
        for name, text in self.sources.items():
            self.assertNotIn("addJavascriptInterface", text, msg=name)
            self.assertNotIn("@JavascriptInterface", text, msg=name)

    def test_no_javascript_evaluation(self):
        for name, text in self.sources.items():
            self.assertNotIn("evaluateJavascript", text, msg=name)
            self.assertNotIn("sendMessageToMainFrame", text, msg=name)
            self.assertIsNone(
                re.search(r'loadUrl\(\s*"\s*javascript:', text), msg=name
            )

    def test_no_posturl_navigation(self):
        for name, text in self.sources.items():
            self.assertNotIn(".postUrl(", text, msg=name)

    def test_no_dom_script_injection_helper(self):
        for name, text in self.sources.items():
            self.assertNotIn("createScript", text, msg=name)


class ManifestAndTransportSecurityTest(unittest.TestCase):
    """MASVS-NETWORK-1: cleartext denied everywhere, minimal permissions."""

    def setUp(self):
        self.manifest = read(MANIFEST_XML)
        self.nsc = read(NSC_XML)

    def test_cleartext_traffic_denied_in_manifest(self):
        self.assertIn('android:usesCleartextTraffic="false"', self.manifest)

    def test_network_security_config_attached(self):
        self.assertIn('android:networkSecurityConfig="@xml/network_security_config"', self.manifest)

    def test_backup_disabled(self):
        self.assertIn('android:allowBackup="false"', self.manifest)

    def test_nsc_denies_cleartext_and_has_no_trust_override(self):
        self.assertIn('cleartextTrafficPermitted="false"', self.nsc)
        self.assertNotIn('cleartextTrafficPermitted="true"', self.nsc)
        self.assertNotIn("<trust-anchors", self.nsc)
        self.assertNotIn("certprovider", self.nsc)

    def test_permission_surface_minimal(self):
        declared = re.findall(r'<uses-permission android:name="([^"]+)"', self.manifest)
        self.assertEqual(set(declared), {
            "android.permission.INTERNET",
            "android.permission.ACCESS_NETWORK_STATE",
        })

    def test_no_exported_components_beyond_launcher(self):
        exported = re.findall(r'android:name="([^"]+)"[^>]*android:exported="true"', self.manifest)
        self.assertEqual(exported, [".MainActivity"])
        self.assertNotIn("android.intent.action.SEND", self.manifest)
        self.assertNotIn("android:grantUriPermissions", self.manifest)


class NavigationAllowlistTest(unittest.TestCase):
    """MASVS-PLATFORM-1 / ADR-004 §3: exact-host allowlist, no confusion."""

    def setUp(self):
        self.src = read(POLICY_KT)

    def test_remote_host_is_exact_match_not_suffix(self):
        self.assertIn(
            "private fun isRemoteHost(host: String): Boolean = host == REMOTE_HOST", self.src
        )

    def test_home_url_is_https_canonical(self):
        self.assertIn('REMOTE_HOME_URL: String = "https://antigravity.google.com/remote"', self.src)

    def test_userinfo_authority_rejected(self):
        self.assertIn("userinfo_forbidden", self.src)

    def test_non_https_blocked_for_trusted_hosts(self):
        self.assertIn("cleartext_trusted_host", self.src)

    def test_non_standard_port_blocked_for_trusted_hosts(self):
        self.assertIn("non_standard_port_trusted_host", self.src)

    def test_scheme_allowlist_is_http_or_https_only(self):
        self.assertIn('if (scheme != "https" && scheme != "http")', self.src)

    def test_control_chars_and_backslash_rejected(self):
        self.assertIn("forbidden_characters", self.src)
        self.assertIn("ch == '\\\\'", self.src)

    def test_bookmark_canonicalizer_blocks_traversal_and_encoded_separators(self):
        for token in ('%2f', '%5c', '%00', '%2e', '".."'):
            self.assertIn(token, self.src)

    def test_url_length_bounded(self):
        self.assertIn("MAX_URL_LENGTH: Int = 2048", self.src)


class SslAndOAuthIntegrityTest(unittest.TestCase):
    """ADR-002 §6 / ADR-004 §2: no certificate bypass, no CAPTCHA bypass."""

    def setUp(self):
        self.client = read(CLIENT_KT)
        self.sources = all_kotlin_text()

    def test_ssl_errors_always_cancelled(self):
        self.assertIn("handler.cancel()", self.client)
        self.assertNotIn("handler.proceed()", self.client)

    def test_form_resubmission_never_replayed(self):
        self.assertIn("dontResend.sendToTarget()", self.client)
        self.assertNotIn("resend.sendToTarget()", self.client)

    def test_external_launch_requires_gesture_or_confirmation(self):
        self.assertIn("requireConfirmationForHttps = !request.hasGesture()", self.client)

    def test_subresource_cannot_launch_external_app(self):
        self.assertIn("if (!request.isForMainFrame)", self.client)

    def test_no_captcha_or_auth_bypass_tokens(self):
        for name, text in self.sources.items():
            lowered = text.lower()
            for token in FORBIDDEN_TOKENS:
                self.assertNotIn(token, lowered, msg=f"{name}::{token}")

    def test_auth_fallback_delegates_to_browser_not_inapp_autofill(self):
        self.assertIn("onAuthFallbackSuggested", self.client)
        activity = read(MAIN_ACTIVITY_KT)
        self.assertIn("CustomTabsIntent", activity)
        self.assertIn("openRemoteInBrowser", activity)

    def test_no_credentials_persisted_in_settings_keys(self):
        settings = read(APP_SETTINGS_KT)
        literals = re.findall(r'=\s*"([^"]+)"', settings)
        banned = ("cookie", "token", "password", "secret", "credential", "session_id")
        for literal in literals:
            lowered = literal.lower()
            for word in banned:
                self.assertNotIn(word, lowered, msg=f"AppSettings literal: {literal}")


class PrivacyShieldFlagSecureTest(unittest.TestCase):
    """MASVS-PLATFORM-4: screen capture protection wiring."""

    def setUp(self):
        self.policy = read(WINDOW_POLICY_KT)
        self.activity = read(MAIN_ACTIVITY_KT)
        self.download = read(DOWNLOAD_KT)

    def test_flag_secure_applied_and_cleared_explicitly(self):
        self.assertIn("WindowManager.LayoutParams.FLAG_SECURE", self.policy)
        self.assertIn("targetWindow.addFlags(WindowManager.LayoutParams.FLAG_SECURE)", self.policy)
        self.assertIn("targetWindow.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)", self.policy)

    def test_window_policy_applied_before_webview_attach(self):
        policy_idx = self.activity.index("applyInitialWindowPolicySync")
        attach_idx = self.activity.index("attachNewWebView()")
        self.assertLess(policy_idx, attach_idx)

    def test_dialogs_inherit_privacy_shield(self):
        self.assertIn("WindowPolicy.applyPrivacyShield(dialog.window", self.download)

    def test_no_wake_lock_permission_used(self):
        self.assertNotIn("WAKE_LOCK", read(MANIFEST_XML))
        self.assertIn("FLAG_KEEP_SCREEN_ON", self.policy)


class DownloadAndUploadBoundaryTest(unittest.TestCase):
    """ADR-004 §5-§6: no credential export, scoped SAF only."""

    def setUp(self):
        self.download = read(DOWNLOAD_KT)
        self.filechooser = read(FILECHOOSER_KT)

    def test_download_never_exports_auth_headers(self):
        self.assertNotIn("addRequestHeader", self.download)
        self.assertNotIn("CookieManager", self.download)

    def test_download_targets_app_specific_directory(self):
        self.assertIn("setDestinationInExternalFilesDir", self.download)

    def test_download_filename_sanitized_against_traversal(self):
        self.assertIn("substringAfterLast('/')", self.download)
        self.assertIn("substringAfterLast('\\\\')", self.download)
        self.assertIn("EXECUTABLE_EXTENSIONS", self.download)

    def test_picker_only_accepts_content_scheme(self):
        self.assertIn('== "content"', self.filechooser)

    def test_picker_excludes_private_app_authority(self):
        self.assertIn("isPrivateAppAuthority", self.filechooser)

    def test_picker_grants_read_only_permission(self):
        self.assertIn("FLAG_GRANT_READ_URI_PERMISSION", self.filechooser)
        self.assertNotIn("FLAG_GRANT_WRITE_URI_PERMISSION", self.filechooser)

    def test_no_storage_permission_requested(self):
        manifest = read(MANIFEST_XML)
        self.assertNotIn("READ_EXTERNAL_STORAGE", manifest)
        self.assertNotIn("MANAGE_EXTERNAL_STORAGE", manifest)


class SecretLeakageTest(unittest.TestCase):
    """MASVS-CODE-1 / MASVS-PLATFORM-3: no secrets, no sensitive logging."""

    SECRET_PATTERNS = (
        re.compile(r"AKIA[0-9A-Z]{16}"),
        re.compile(r"-----BEGIN [A-Z ]*PRIVATE KEY-----"),
        re.compile(r"ghp_[A-Za-z0-9]{20,}"),
        re.compile(r"(?i)(api[_-]?key|client[_-]?secret|passwd)\s*=\s*\"[^\"]{8,}\""),
    )

    def test_no_logging_of_sensitive_data(self):
        banned = ("Log.d(", "Log.e(", "Log.i(", "Log.w(", "Log.v(", "println(", "printStackTrace", "System.out")
        for name, text in all_kotlin_text().items():
            for token in banned:
                self.assertNotIn(token, text, msg=f"{name}::{token}")

    def test_no_secret_like_literals_in_source(self):
        for name, text in all_kotlin_text().items():
            for pattern in self.SECRET_PATTERNS:
                self.assertIsNone(pattern.search(text), msg=f"{name} matched {pattern.pattern}")

    def test_no_secret_files_committed(self):
        banned_names = (".env", "keystore.properties", "google-services.json", "credentials.json")
        for name in banned_names:
            self.assertFalse((ROOT / name).exists(), msg=name)

    def test_clipboard_is_copy_only_and_marked_sensitive(self):
        clipboard = read("app/src/main/java/com/agy/remote/ui/ClipboardHelper.kt")
        self.assertIn("ClipDescription.EXTRA_IS_SENSITIVE", clipboard)
        self.assertNotIn("primaryClip", clipboard)


if __name__ == "__main__":
    unittest.main(verbosity=2)
