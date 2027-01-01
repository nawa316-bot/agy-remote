package com.agy.remote.core

import com.agy.remote.contract.PageState
import com.agy.remote.files.DownloadCoordinator
import com.agy.remote.files.DownloadRoute
import com.agy.remote.files.FileChooserCoordinator
import com.agy.remote.files.FileChooserRequestTracker
import com.agy.remote.security.NavigationPolicy
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CoreEngineTest {

    @Test
    fun webViewVersionGuardDetectsOutdatedMissingAndSupportedProviders() {
        val missing = WebViewVersionGuard.evaluateProvider(null, null)
        assertEquals(ProviderStatus.MISSING_PROVIDER, missing.status)
        assertTrue(missing.shouldWarn)
        assertNull(missing.majorVersion)

        val outdated = WebViewVersionGuard.evaluateProvider(
            "com.google.android.webview",
            "89.0.4389.105"
        )
        assertEquals(ProviderStatus.OUTDATED, outdated.status)
        assertEquals(89, outdated.majorVersion)
        assertTrue(outdated.shouldWarn)

        val boundaryOk = WebViewVersionGuard.evaluateProvider(
            "com.google.android.webview",
            "90.0.4430.210"
        )
        assertEquals(ProviderStatus.OK, boundaryOk.status)
        assertEquals(90, boundaryOk.majorVersion)
        assertFalse(boundaryOk.shouldWarn)

        val unknownVer = WebViewVersionGuard.evaluateProvider(
            "com.android.webview",
            "invalid-version"
        )
        assertEquals(ProviderStatus.UNKNOWN_VERSION, unknownVer.status)
        assertTrue(unknownVer.shouldWarn)
    }

    @Test
    fun pageNavigationStateMachineIsolatesSubresourceSslAndPreservesMainFrameError() {
        val sm = PageNavigationStateMachine()
        assertEquals(PageState.INITIAL, sm.pageState)

        // Main-frame SSL error during LOADING is classified as MAIN_FRAME (CR-05).
        assertEquals(PageState.LOADING, sm.onMainFrameStarted(NavigationPolicy.REMOTE_HOME_URL))
        assertEquals(
            SslErrorScope.MAIN_FRAME,
            sm.classifySslError(
                failingUrl = NavigationPolicy.REMOTE_HOME_URL,
                currentWebViewUrl = NavigationPolicy.REMOTE_HOME_URL
            )
        )

        // Stale SSL error from an unrelated URL during LOADING does not classify as MAIN_FRAME.
        assertEquals(
            SslErrorScope.SUBRESOURCE_OR_STALE,
            sm.classifySslError(
                failingUrl = "https://cdn.example.org/broken.png",
                currentWebViewUrl = NavigationPolicy.REMOTE_HOME_URL
            )
        )

        assertEquals(PageState.READY, sm.onMainFrameFinished(NavigationPolicy.REMOTE_HOME_URL))

        // Subresource SSL error on READY document must NOT overwrite READY state (CR-05 & EC-02).
        assertEquals(
            SslErrorScope.SUBRESOURCE_OR_STALE,
            sm.classifySslError(
                failingUrl = "https://cdn.example.org/pixel.png",
                currentWebViewUrl = NavigationPolicy.REMOTE_HOME_URL
            )
        )
        assertEquals(PageState.READY, sm.onSubresourceError())

        // Main-frame failure followed by onPageFinished for the SAME navigation stays MAIN_FRAME_ERROR.
        sm.onMainFrameStarted("https://antigravity.google.com/remote/session-2")
        assertEquals(PageState.MAIN_FRAME_ERROR, sm.onMainFrameError())
        assertEquals(
            PageState.MAIN_FRAME_ERROR,
            sm.onMainFrameFinished("https://antigravity.google.com/remote/session-2")
        )

        // Renderer termination transitions to RENDERER_LOST and is not overwritten by finish.
        assertEquals(PageState.RENDERER_LOST, sm.onRenderProcessGone())
        assertEquals(PageState.RENDERER_LOST, sm.onMainFrameFinished(NavigationPolicy.REMOTE_HOME_URL))
    }

    @Test
    fun remoteWebViewTextZoomNormalizesAllowedPresetsOnly() {
        assertEquals(85, RemoteWebView.normalizeTextZoom(85))
        assertEquals(100, RemoteWebView.normalizeTextZoom(100))
        assertEquals(115, RemoteWebView.normalizeTextZoom(115))
        assertEquals(130, RemoteWebView.normalizeTextZoom(130))
        assertEquals(100, RemoteWebView.normalizeTextZoom(50))
        assertEquals(100, RemoteWebView.normalizeTextZoom(250))
    }

    @Test
    fun fileChooserSanitizesAcceptTypesRejectsPrivateAuthoritiesAndIsolatesGenerations() {
        val sanitized = FileChooserCoordinator.sanitizeAcceptTypes(
            arrayOf(" image/png ", "*/*", "application/pdf", "bad type", "", "IMAGE/PNG")
        )
        assertArrayEquals(arrayOf("image/png", "application/pdf"), sanitized)

        assertTrue(FileChooserCoordinator.isAllowedPickerUriScheme("content"))
        assertFalse(FileChooserCoordinator.isAllowedPickerUriScheme("file"))
        assertFalse(FileChooserCoordinator.isAllowedPickerUriScheme(null))

        assertTrue(FileChooserCoordinator.isPrivateAppAuthority("com.agy.remote.fileprovider", "com.agy.remote"))
        assertTrue(FileChooserCoordinator.isPrivateAppAuthority("com.agy.remote", "com.agy.remote"))
        assertFalse(FileChooserCoordinator.isPrivateAppAuthority("com.android.externalstorage.documents", "com.agy.remote"))

        // CR-07: Generation isolation & single-callback resolution tests.
        val tracker = FileChooserRequestTracker<String>()
        val firstResults = mutableListOf<String?>()
        val secondResults = mutableListOf<String?>()

        val gen1 = tracker.beginRequest { firstResults.add(it) }
        // Overlapping second request must immediately resolve first with null.
        val gen2 = tracker.beginRequest { secondResults.add(it) }
        assertEquals(listOf<String?>(null), firstResults)
        assertTrue(secondResults.isEmpty())

        // Stale slow I/O result from gen1 MUST NOT resolve gen2.
        assertFalse(tracker.resolve(gen1, "stale-uri"))
        assertTrue(secondResults.isEmpty())

        // Valid gen2 resolves exactly once; duplicate resolve is ignored.
        assertTrue(tracker.resolve(gen2, "valid-uri"))
        assertFalse(tracker.resolve(gen2, "duplicate-uri"))
        assertEquals(listOf<String?>("valid-uri"), secondResults)

        // CR-07 regression: late provider result A after Activity cancellation and request B.
        val lateResults = mutableListOf<String?>()
        val cancelledResults = mutableListOf<String?>()
        val slowRequestResults = mutableListOf<String?>()

        val cancelledGen = tracker.beginRequest { cancelledResults.add(it) }
        assertTrue(tracker.cancelActive())
        assertEquals(listOf<String?>(null), cancelledResults)

        val requestBGen = tracker.beginRequest { slowRequestResults.add(it) }
        // Late result from cancelled A MUST NOT resolve B.
        assertFalse(tracker.resolve(cancelledGen, "late-a-after-cancel"))
        assertTrue(slowRequestResults.isEmpty())

        // Slow provider for B resolves exactly once.
        assertTrue(tracker.resolve(requestBGen, "slow-b-uri"))
        assertFalse(tracker.resolve(requestBGen, "duplicate-slow-b"))
        assertEquals(listOf<String?>("slow-b-uri"), slowRequestResults)
        assertTrue(lateResults.isEmpty())

        // Activity destroy / cancel resolves pending request with null once.
        val thirdResults = mutableListOf<String?>()
        val gen3 = tracker.beginRequest { thirdResults.add(it) }
        assertTrue(tracker.cancelActive())
        assertFalse(tracker.resolve(gen3, "late-after-destroy"))
        assertEquals(listOf<String?>(null), thirdResults)
    }

    @Test
    fun downloadCoordinatorClassifiesRoutesAndSanitizesFilenameEdgeCases() {
        assertEquals(
            DownloadRoute.DIRECT_DOWNLOAD_MANAGER,
            DownloadCoordinator.classifyDownload(
                pageUrl = NavigationPolicy.REMOTE_HOME_URL,
                downloadUrl = "https://antigravity.google.com/export/log.txt"
            )
        )
        assertEquals(
            DownloadRoute.OPEN_IN_BROWSER_FALLBACK,
            DownloadCoordinator.classifyDownload(
                pageUrl = NavigationPolicy.REMOTE_HOME_URL,
                downloadUrl = "blob:https://antigravity.google.com/550e8400"
            )
        )
        assertEquals(
            DownloadRoute.REJECT,
            DownloadCoordinator.classifyDownload(
                pageUrl = "https://example.org/",
                downloadUrl = "https://example.org/file.zip"
            )
        )
        assertEquals(
            DownloadRoute.REJECT,
            DownloadCoordinator.classifyDownload(
                pageUrl = NavigationPolicy.REMOTE_HOME_URL,
                downloadUrl = "http://example.org/insecure.zip"
            )
        )

        // CR-03 regression matrix: empty, '.', '..', '...', traversal, special chars, length cap.
        assertEquals("download", DownloadCoordinator.sanitizeFilename(null, null))
        assertEquals("download", DownloadCoordinator.sanitizeFilename("attachment; filename=\"\"", null))
        assertEquals("download", DownloadCoordinator.sanitizeFilename("attachment; filename=\".\"", null))
        assertEquals("download", DownloadCoordinator.sanitizeFilename("attachment; filename=\"..\"", null))
        assertEquals("download", DownloadCoordinator.sanitizeFilename("attachment; filename=\"...\"", null))
        assertEquals("download", DownloadCoordinator.sanitizeFilename("attachment; filename=\"....\"", null))
        assertEquals("download", DownloadCoordinator.sanitizeFilename("attachment; filename=\"___\"", null))
        assertEquals("download.json", DownloadCoordinator.sanitizeFilename("attachment; filename=\"...\"", null, "application/json"))
        assertEquals(
            "report.txt",
            DownloadCoordinator.sanitizeFilename(
                contentDisposition = "attachment; filename=\"../../etc/report.txt\"",
                url = "https://antigravity.google.com/download"
            )
        )
        assertEquals(
            "my_file.txt",
            DownloadCoordinator.sanitizeFilename(
                contentDisposition = "attachment; filename=\"my..file.txt\"",
                url = null
            )
        )
        assertEquals(
            "file_name__1.txt",
            DownloadCoordinator.sanitizeFilename(
                contentDisposition = "attachment; filename=\"file<name>:1.txt\"",
                url = null
            )
        )

        val longName = "a".repeat(150) + ".pdf"
        val truncated = DownloadCoordinator.sanitizeFilename(
            contentDisposition = "attachment; filename=\"$longName\"",
            url = null
        )
        assertEquals(DownloadCoordinator.MAX_FILENAME_LENGTH, truncated.length)
        assertTrue(truncated.endsWith(".pdf"))

        assertTrue(DownloadCoordinator.isExecutableOrApkFilename("update.APK"))
        assertFalse(DownloadCoordinator.isExecutableOrApkFilename("notes.txt"))
    }
}
