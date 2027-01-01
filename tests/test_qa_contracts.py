import re
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent


def read(rel: str) -> str:
    return (ROOT / rel).read_text(encoding="utf-8")


def exists(rel: str) -> bool:
    return (ROOT / rel).exists()


def all_kt_text() -> str:
    parts = []
    for p in (ROOT / "app/src/main/java").rglob("*.kt"):
        parts.append(p.read_text(encoding="utf-8"))
    return "\n".join(parts)


def all_xml_text() -> str:
    parts = []
    for p in (ROOT / "app/src/main/res").rglob("*.xml"):
        parts.append(p.read_text(encoding="utf-8"))
    return "\n".join(parts)


def parse_colors(rel: str) -> dict:
    text = read(rel)
    colors = {}
    for m in re.finditer(r'<color\s+name="([^"]+)">#([0-9A-Fa-f]{6,8})</color>', text):
        name, hexv = m.group(1), m.group(2)
        if len(hexv) == 8:
            hexv = hexv[2:]
        colors[name] = hexv
    return colors


def _srgb_to_linear(c: float) -> float:
    c = c / 255.0
    return c / 12.92 if c <= 0.03928 else ((c + 0.055) / 1.055) ** 2.4


def luminance(hexv: str) -> float:
    r = int(hexv[0:2], 16)
    g = int(hexv[2:4], 16)
    b = int(hexv[4:6], 16)
    return 0.2126 * _srgb_to_linear(r) + 0.7152 * _srgb_to_linear(g) + 0.0722 * _srgb_to_linear(b)


def contrast(fg: str, bg: str) -> float:
    l1, l2 = luminance(fg), luminance(bg)
    if l1 < l2:
        l1, l2 = l2, l1
    return (l1 + 0.05) / (l2 + 0.05)


class StaticContractTests(unittest.TestCase):
    def test_ac01_gradle_sdk_versions(self):
        text = read("app/build.gradle.kts")
        self.assertRegex(text, r'minSdk\s*=\s*21')
        self.assertRegex(text, r'compileSdk\s*=\s*35')
        self.assertRegex(text, r'targetSdk\s*=\s*35')

    def test_ac01_api21_runtime_guards_present(self):
        kt = all_kt_text()
        self.assertGreaterEqual(kt.count("Build.VERSION.SDK_INT"), 3)

    def test_ac02_remote_url_and_webview_settings(self):
        kt = all_kt_text()
        self.assertIn("https://antigravity.google.com/remote", kt)
        self.assertRegex(kt, r'javaScriptEnabled\s*=\s*true')
        self.assertRegex(kt, r'domStorageEnabled\s*=\s*true')
        self.assertIn("CookieManager", kt)

    def test_ac02_domain_allowlist(self):
        nav = read("app/src/main/java/com/agy/remote/security/NavigationPolicy.kt")
        for domain in ["antigravity.google.com", "accounts.google.com", "google.com", "googleapis.com", "gstatic.com"]:
            self.assertIn(domain, nav)

    def test_ac03_config_changes(self):
        manifest = read("app/src/main/AndroidManifest.xml")
        m = re.search(r'android:configChanges="([^"]+)"', manifest)
        self.assertIsNotNone(m)
        tokens = set(m.group(1).split("|"))
        for req in ["orientation", "screenSize", "screenLayout", "keyboardHidden", "smallestScreenSize"]:
            self.assertIn(req, tokens)

    def test_ac04_pull_to_refresh_default_off(self):
        layout = read("app/src/main/res/layout/activity_main.xml")
        self.assertIn("SwipeRefreshLayout", layout)
        kt = all_kt_text()
        self.assertRegex(kt, r'pullToRefresh[^\n]{0,120}false|false[^\n]{0,120}pullToRefresh')

    def test_ac05_productivity_files_and_persistence(self):
        for rel in [
            "app/src/main/java/com/agy/remote/ui/QuickControlController.kt",
            "app/src/main/java/com/agy/remote/ui/sheets/PromptSnippetsBottomSheet.kt",
            "app/src/main/java/com/agy/remote/ui/sheets/SessionBookmarksBottomSheet.kt",
            "app/src/main/java/com/agy/remote/data/LocalStateRepository.kt",
            "app/src/main/java/com/agy/remote/data/LocalJsonCodec.kt",
            "app/src/main/java/com/agy/remote/ui/PresetSnippetsProvider.kt",
            "app/src/main/java/com/agy/remote/ui/ClipboardHelper.kt",
        ]:
            self.assertTrue(exists(rel), rel)
        repo = read("app/src/main/java/com/agy/remote/data/LocalStateRepository.kt").lower()
        self.assertIn("snippet", repo)
        self.assertIn("bookmark", repo)
        clip = read("app/src/main/java/com/agy/remote/ui/ClipboardHelper.kt")
        self.assertIn("ClipboardManager", clip)
        for rel in [
            "app/src/test/java/com/agy/remote/data/LocalStateRepositoryTest.kt",
            "app/src/test/java/com/agy/remote/data/BookmarkUrlValidatorTest.kt",
            "app/src/test/java/com/agy/remote/ui/WindowPolicyAndQuickControlTest.kt",
        ]:
            self.assertTrue(exists(rel), rel)

    def test_ac06_connection_watchdog_and_error_state(self):
        watchdog = read("app/src/main/java/com/agy/remote/connectivity/ConnectionWatchdog.kt")
        self.assertTrue("registerDefaultNetworkCallback" in watchdog or "registerNetworkCallback" in watchdog)
        reducer = read("app/src/main/java/com/agy/remote/connectivity/ConnectivityStateReducer.kt")
        self.assertIn("ConnectionState.OFFLINE", reducer)
        client = read("app/src/main/java/com/agy/remote/core/RemoteWebViewClient.kt")
        self.assertIn("isForMainFrame", client)
        self.assertIn("onReceivedError", client)
        layout = read("app/src/main/res/layout/activity_main.xml")
        self.assertIn("errorContainer", layout)
        self.assertIn("connectionBanner", layout)
        strings = read("app/src/main/res/values/productivity_strings.xml")
        self.assertIn("productivity_banner_offline_text", strings)

    def test_ac07_keep_screen_on_and_privacy_shield(self):
        wp = read("app/src/main/java/com/agy/remote/ui/WindowPolicy.kt")
        self.assertIn("FLAG_KEEP_SCREEN_ON", wp)
        self.assertIn("FLAG_SECURE", wp)
        settings = read("app/src/main/java/com/agy/remote/model/AppSettings.kt")
        self.assertIn("keepScreenOn", settings)
        self.assertIn("privacyShield", settings)
        self.assertTrue(exists("app/src/test/java/com/agy/remote/ui/WindowPolicyAndQuickControlTest.kt"))

    def test_ac08_webview_security_hardening(self):
        kt = all_kt_text()
        patterns = [
            r'allowFileAccess\s*=\s*false',
            r'allowContentAccess\s*=\s*true',
            r'allowFileAccessFromFileURLs\s*=\s*false',
            r'allowUniversalAccessFromFileURLs\s*=\s*false',
            r'mixedContentMode\s*=\s*(?:android\.webkit\.)?WebSettings\.MIXED_CONTENT_NEVER_ALLOW',
            r'savePassword\s*=\s*false',
        ]
        for pattern in patterns:
            self.assertRegex(kt, pattern)

    def test_ac08_navigation_policy_blocks_dangerous_schemes(self):
        nav = read("app/src/main/java/com/agy/remote/security/NavigationPolicy.kt").lower()
        for token in ["javascript", "file", "intent", "https"]:
            self.assertIn(token, nav)

    def test_ac08_no_hardcoded_secrets_and_cleartext_disabled(self):
        manifest = read("app/src/main/AndroidManifest.xml")
        self.assertIn('android:usesCleartextTraffic="false"', manifest)
        nsc = read("app/src/main/res/xml/network_security_config.xml")
        self.assertIn('cleartextTrafficPermitted="false"', nsc)
        all_text = all_kt_text() + all_xml_text()
        self.assertNotRegex(all_text, r'AIza[0-9A-Za-z_-]{35}')
        self.assertNotRegex(all_text, r'api[_-]?key\s*=\s*[\"\'][A-Za-z0-9]{16,}[\"\']')

    def test_ac09_wcag_aa_light_theme(self):
        colors = parse_colors("app/src/main/res/values/colors.xml")
        pairs = [
            ("agy_text_primary", "agy_bg_primary", 4.5),
            ("agy_text_secondary", "agy_bg_primary", 4.5),
            ("agy_text_primary", "agy_surface_elevated", 4.5),
            ("agy_text_secondary", "agy_surface_elevated", 4.5),
            ("agy_on_primary", "agy_primary", 4.5),
            ("agy_on_primary_container", "agy_primary_container", 4.5),
            ("agy_on_success", "agy_success", 4.5),
            ("agy_on_success_container", "agy_success_container", 4.5),
            ("agy_on_warning_container", "agy_warning_container", 4.5),
            ("agy_on_error", "agy_error", 4.5),
            ("agy_on_error_container", "agy_error_container", 4.5),
            ("agy_primary", "agy_bg_primary", 3.0),
            ("agy_error", "agy_bg_primary", 3.0),
            ("agy_warning", "agy_bg_primary", 3.0),
            ("agy_outline_interactive", "agy_bg_primary", 3.0),
        ]
        for fg, bg, minr in pairs:
            self.assertIn(fg, colors)
            self.assertIn(bg, colors)
            ratio = contrast(colors[fg], colors[bg])
            self.assertGreaterEqual(ratio, minr, f"{fg} on {bg} = {ratio:.2f} < {minr}")

    def test_ac09_wcag_aa_dark_theme(self):
        colors = parse_colors("app/src/main/res/values-night/colors.xml")
        pairs = [
            ("agy_text_primary", "agy_bg_primary", 4.5),
            ("agy_text_secondary", "agy_bg_primary", 4.5),
            ("agy_text_primary", "agy_surface_elevated", 4.5),
            ("agy_text_secondary", "agy_surface_elevated", 4.5),
            ("agy_on_primary", "agy_primary", 4.5),
            ("agy_on_primary_container", "agy_primary_container", 4.5),
            ("agy_on_success", "agy_success", 4.5),
            ("agy_on_success_container", "agy_success_container", 4.5),
            ("agy_on_warning_container", "agy_warning_container", 4.5),
            ("agy_on_error", "agy_error", 4.5),
            ("agy_on_error_container", "agy_error_container", 4.5),
            ("agy_primary", "agy_bg_primary", 3.0),
            ("agy_error", "agy_bg_primary", 3.0),
            ("agy_warning", "agy_bg_primary", 3.0),
            ("agy_outline_interactive", "agy_bg_primary", 3.0),
        ]
        for fg, bg, minr in pairs:
            self.assertIn(fg, colors)
            self.assertIn(bg, colors)
            ratio = contrast(colors[fg], colors[bg])
            self.assertGreaterEqual(ratio, minr, f"{fg} on {bg} = {ratio:.2f} < {minr}")

    def test_ac10_version_parity_and_ci_contract(self):
        gradle = read("app/build.gradle.kts")
        self.assertIn("resolveVersionCode", gradle)
        self.assertIn("resolveVersionName", gradle)
        self.assertIn("semVerPattern", gradle)
        self.assertRegex(gradle, r'return\s+"1\.0\.0"')
        self.assertRegex(gradle, r'return\s+1\b')
        self.assertEqual(len(re.findall(r'fun\s+resolveVersionCode\s*\(', gradle)), 1)
        self.assertEqual(len(re.findall(r'fun\s+resolveVersionName\s*\(', gradle)), 1)
        rel = ROOT / ".github/workflows/release.yml"
        if rel.exists():
            text = rel.read_text(encoding="utf-8")
            self.assertIn("agy.versionCode", text)
            self.assertIn("agy.versionName", text)

    def test_ec01_outdated_webview_guard(self):
        guard = read("app/src/main/java/com/agy/remote/core/WebViewVersionGuard.kt")
        self.assertTrue("getCurrentWebViewPackage" in guard or "WebViewCompat" in guard)
        self.assertIn("null", guard)
        self.assertRegex(guard, r'90|MIN_')
        layout = read("app/src/main/res/layout/activity_main.xml")
        self.assertIn("providerWarningBanner", layout)
        strings = read("app/src/main/res/values/strings.xml")
        self.assertIn("webview_outdated_message", strings)

    def test_ec02_subresource_error_does_not_replace_main_frame(self):
        client = read("app/src/main/java/com/agy/remote/core/RemoteWebViewClient.kt")
        self.assertIn("isForMainFrame", client)
        self.assertRegex(client, r'onReceivedError[\s\S]{0,800}isForMainFrame')

    def test_ec03_external_untrusted_url_and_scheme_injection(self):
        nav = read("app/src/main/java/com/agy/remote/security/NavigationPolicy.kt").lower()
        for token in ["javascript", "file", "intent"]:
            self.assertIn(token, nav)
        client = read("app/src/main/java/com/agy/remote/core/RemoteWebViewClient.kt")
        self.assertIn("shouldOverrideUrlLoading", client)
        self.assertIn("NavigationPolicy", client)
        strings = read("app/src/main/res/values/strings.xml")
        self.assertIn("navigation_blocked_message", strings)

    def test_ec04_oauth_fallback_custom_tabs_no_bypass(self):
        kt = all_kt_text()
        self.assertIn("accounts.google.com", kt)
        self.assertTrue("CustomTabs" in kt or "ACTION_VIEW" in kt)
        strings = read("app/src/main/res/values/strings.xml")
        self.assertIn("auth_fallback_message", strings)
        self.assertIn("action_open_login_browser", strings)
        layout = read("app/src/main/res/layout/activity_main.xml")
        self.assertIn("authFallbackBanner", layout)
        self.assertNotRegex(kt.lower(), r'bypass\s*captcha|captcha\s*bypass')

    def test_ec05_file_chooser_cancel_callback(self):
        fc = read("app/src/main/java/com/agy/remote/files/FileChooserCoordinator.kt")
        self.assertIn("ValueCallback", fc)
        self.assertRegex(fc, r'onReceiveValue\s*\(\s*null\s*\)')
        self.assertTrue(exists("app/src/test/java/com/agy/remote/files/FileChooserLaunchGateAndCorrelationTest.kt"))

    def test_ec06_sheet_back_and_rotation(self):
        main = read("app/src/main/java/com/agy/remote/MainActivity.kt")
        self.assertIn("OnBackPressedDispatcher", main)
        self.assertRegex(main.lower(), r'sheet')
        strings = read("app/src/main/res/values/strings.xml")
        self.assertIn("press_back_again_to_exit", strings)
        self.assertTrue(exists("app/src/main/java/com/agy/remote/ui/sheets/SettingsBottomSheet.kt"))
        self.assertTrue(exists("app/src/main/java/com/agy/remote/ui/sheets/SessionBookmarksBottomSheet.kt"))

    def test_api21_no_blur_or_heavy_drawables(self):
        kt = all_kt_text()
        xml = all_xml_text()
        for bad in ["RenderEffect", "FLAG_BLUR_BEHIND", "LayerDrawable", "backdrop-filter"]:
            self.assertNotIn(bad, kt)
            self.assertNotIn(bad, xml)

    def test_manifest_hardening(self):
        manifest = read("app/src/main/AndroidManifest.xml")
        self.assertIn('android:allowBackup="false"', manifest)
        self.assertIn('android:hardwareAccelerated="true"', manifest)
        self.assertIn('android:usesCleartextTraffic="false"', manifest)
        self.assertIn("android.permission.INTERNET", manifest)
        self.assertIn("android.permission.ACCESS_NETWORK_STATE", manifest)

    def test_quick_control_and_sheets_strings(self):
        s = read("app/src/main/res/values/productivity_strings.xml")
        for key in [
            "productivity_cd_open_quick_bar",
            "productivity_snippets_title",
            "productivity_bookmarks_title",
            "productivity_settings_title",
        ]:
            self.assertIn(key, s)

    def test_unit_test_suite_presence(self):
        for rel in [
            "app/src/test/java/com/agy/remote/connectivity/ConnectivityStateReducerAndWatchdogTest.kt",
            "app/src/test/java/com/agy/remote/core/ActivityIntegrationAndRecoveryTest.kt",
            "app/src/test/java/com/agy/remote/core/CoreEngineTest.kt",
            "app/src/test/java/com/agy/remote/core/SessionResetCoordinatorTest.kt",
            "app/src/test/java/com/agy/remote/data/BookmarkUrlValidatorTest.kt",
            "app/src/test/java/com/agy/remote/data/LocalJsonCodecTest.kt",
            "app/src/test/java/com/agy/remote/data/LocalStateRepositoryTest.kt",
            "app/src/test/java/com/agy/remote/files/DownloadCoordinatorFilenameTest.kt",
            "app/src/test/java/com/agy/remote/files/FileChooserLaunchGateAndCorrelationTest.kt",
            "app/src/test/java/com/agy/remote/security/NavigationPolicyTest.kt",
            "app/src/test/java/com/agy/remote/ui/WindowPolicyAndQuickControlTest.kt",
        ]:
            self.assertTrue(exists(rel), rel)


if __name__ == "__main__":
    unittest.main()
