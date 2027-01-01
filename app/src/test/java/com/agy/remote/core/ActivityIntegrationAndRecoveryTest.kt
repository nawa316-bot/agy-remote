package com.agy.remote.core

import com.agy.remote.data.DefaultLocalStateRepository
import com.agy.remote.data.FakePreferenceStore
import com.agy.remote.model.AppSettings
import com.agy.remote.model.Bookmark
import com.agy.remote.model.Snippet
import com.agy.remote.model.StoreResult
import com.agy.remote.security.NavigationPolicy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * JVM regression suite covering CR-01, CR-02, CR-04, CR-06 from ARCHITECT_REVIEW_T03_T04.md
 * and production-path system reset failure verification (R3 / Priority 3).
 */
class ActivityIntegrationAndRecoveryTest {

    @Test
    fun startupNavigationCoordinatorCoversAllCr02RecoveryScenarios() {
        val coldStart = StartupNavigationCoordinator()
        val coldPlan = coldStart.planAndMark(restoredSafely = false, startupBookmarkUrl = null)
        assertEquals(StartupNavigationAction.LOAD_URL, coldPlan?.action)
        assertEquals(NavigationPolicy.REMOTE_HOME_URL, coldPlan?.targetUrl)
        assertNull(coldStart.planAndMark(restoredSafely = false, startupBookmarkUrl = null))

        val restored = StartupNavigationCoordinator()
        val restorePlan = restored.planAndMark(
            restoredSafely = true,
            startupBookmarkUrl = "https://antigravity.google.com/remote/session-1"
        )
        assertEquals(StartupNavigationAction.KEEP_RESTORED_STATE, restorePlan?.action)
        assertNull(restorePlan?.targetUrl)
        assertNull(restored.planAndMark(restoredSafely = false, startupBookmarkUrl = null))

        val recreatedWithValidBookmark = StartupNavigationCoordinator()
        val bookmarkPlan = recreatedWithValidBookmark.planAndMark(
            restoredSafely = false,
            startupBookmarkUrl = "https://antigravity.google.com/remote/session-42/"
        )
        assertEquals(StartupNavigationAction.LOAD_URL, bookmarkPlan?.action)
        assertEquals("https://antigravity.google.com/remote/session-42", bookmarkPlan?.targetUrl)

        val recreatedWithInvalidBookmark = StartupNavigationCoordinator()
        val fallbackHomePlan = recreatedWithInvalidBookmark.planAndMark(
            restoredSafely = false,
            startupBookmarkUrl = "https://accounts.google.com/signin?token=abc"
        )
        assertEquals(StartupNavigationAction.LOAD_URL, fallbackHomePlan?.action)
        assertEquals(NavigationPolicy.REMOTE_HOME_URL, fallbackHomePlan?.targetUrl)
    }

    @Test
    fun webViewStateGuardRejectsMixedOAuthSensitiveQueryAndOversizedHistory() {
        assertTrue(
            WebViewStateGuard.isHistorySafeToPersist(
                listOf(
                    "https://antigravity.google.com/remote",
                    "https://antigravity.google.com/remote/session-1"
                )
            )
        )
        assertFalse(
            WebViewStateGuard.isHistorySafeToPersist(
                listOf(
                    "https://accounts.google.com/v3/signin",
                    "https://antigravity.google.com/remote"
                )
            )
        )
        assertFalse(
            WebViewStateGuard.isHistorySafeToPersist(
                listOf(
                    "https://antigravity.google.com/remote?code=secret",
                    "https://antigravity.google.com/remote"
                )
            )
        )
        assertFalse(WebViewStateGuard.isHistorySafeToPersist(emptyList()))
        val tooMany = List(WebViewStateGuard.MAX_SAVED_HISTORY_ITEMS + 1) {
            "https://antigravity.google.com/remote"
        }
        assertFalse(WebViewStateGuard.isHistorySafeToPersist(tooMany))

        assertFalse(WebViewStateGuard.isBundleSizeSafe(0))
        assertTrue(WebViewStateGuard.isBundleSizeSafe(4096))
        assertTrue(WebViewStateGuard.isBundleSizeSafe(WebViewStateGuard.MAX_SAVED_BUNDLE_BYTES))
        assertFalse(WebViewStateGuard.isBundleSizeSafe(WebViewStateGuard.MAX_SAVED_BUNDLE_BYTES + 1))
    }

    @Test
    fun bannerPriorityResolverRespectsConnectionOverAuthOverProviderWarning() {
        assertEquals(
            ActiveTopBanner.CONNECTION,
            BannerPriorityResolver.resolve(true, true, true, false)
        )
        assertEquals(
            ActiveTopBanner.AUTH_FALLBACK,
            BannerPriorityResolver.resolve(false, true, true, false)
        )
        assertEquals(
            ActiveTopBanner.PROVIDER_WARNING,
            BannerPriorityResolver.resolve(false, false, true, false)
        )
        assertEquals(
            ActiveTopBanner.NONE,
            BannerPriorityResolver.resolve(false, false, true, true)
        )
    }

    @Test
    fun completeSystemResetDeniedUnlocksRetryAndReturnsFailed() {
        val coordinator = SessionResetCoordinator()
        val gen = coordinator.beginReset()!!

        assertNull(coordinator.beginReset())
        assertEquals(
            ResetFinalOutcome.FAILED,
            coordinator.completeSystemReset(gen, clearedBySystem = false)
        )
        assertFalse(coordinator.isResetInProgress)

        // Retry must be possible after OS denial.
        val retryGen = coordinator.beginReset()
        assertTrue(retryGen != null)
        assertEquals(
            ResetFinalOutcome.SYSTEM_APP_DATA_CLEARED,
            coordinator.completeSystemReset(retryGen!!, clearedBySystem = true)
        )
    }

    @Test
    fun completeSystemResetAcceptedKeepsLockUntilDestroy() {
        val coordinator = SessionResetCoordinator()
        val gen = coordinator.beginReset()!!

        assertEquals(
            ResetFinalOutcome.SYSTEM_APP_DATA_CLEARED,
            coordinator.completeSystemReset(gen, clearedBySystem = true)
        )
        // Double-click protection: still locked while OS stops process, and same generation
        // cannot be completed a second time.
        assertTrue(coordinator.isResetInProgress)
        assertNull(coordinator.beginReset())
        assertEquals(
            ResetFinalOutcome.IGNORED_ALREADY_IN_PROGRESS,
            coordinator.completeSystemReset(gen, clearedBySystem = true)
        )

        coordinator.cancelOnDestroy()
        assertFalse(coordinator.isResetInProgress)
    }

    /**
     * Production-path regression test (R3 §3.2 / Priority 3): exercises
     * `SessionResetCoordinator.executeSystemReset` directly with ActivityManager exceptions,
     * OS denial, retry, acceptance, and verifies local data + Privacy Shield remain intact on denial.
     */
    @Test
    fun executeSystemResetHandlesExceptionsDenialAndPreservesLocalData() = runBlocking {
        val store = FakePreferenceStore()
        val repository = DefaultLocalStateRepository(store = store, ioDispatcher = Dispatchers.Unconfined)
        assertEquals(
            StoreResult.Success,
            repository.saveSettings(AppSettings(privacyShield = true, keepScreenOn = true, textZoom = 115))
        )
        assertEquals(
            StoreResult.Success,
            repository.saveSnippet(Snippet(id = "s-1", title = "Check", text = "Run checks", updatedAtEpochMs = 1L))
        )
        assertEquals(
            StoreResult.Success,
            repository.saveBookmark(
                Bookmark(
                    id = "b-1",
                    title = "Main",
                    url = "https://antigravity.google.com/remote/session-1",
                    createdAtEpochMs = 1L
                )
            )
        )

        val coordinator = SessionResetCoordinator()

        // 1. SecurityException from ActivityManager -> FAILED, lock released, local data preserved.
        assertEquals(
            ResetFinalOutcome.FAILED,
            coordinator.executeSystemReset { throw SecurityException("clear denied by device policy") }
        )
        assertFalse(coordinator.isResetInProgress)

        // 2. RuntimeException from ActivityManager -> FAILED, lock released.
        assertEquals(
            ResetFinalOutcome.FAILED,
            coordinator.executeSystemReset { throw IllegalStateException("activity manager unavailable") }
        )
        assertFalse(coordinator.isResetInProgress)

        // 3. Explicit OS denial (false) -> FAILED, lock released, all local data & Privacy Shield intact.
        assertEquals(
            ResetFinalOutcome.FAILED,
            coordinator.executeSystemReset { false }
        )
        assertFalse(coordinator.isResetInProgress)
        val preservedSettings = repository.loadSettings()
        assertTrue(preservedSettings.privacyShield)
        assertTrue(preservedSettings.keepScreenOn)
        assertEquals(115, preservedSettings.textZoom)
        assertEquals(1, repository.listSnippets().size)
        assertEquals(1, repository.listBookmarks().size)

        // 4. OS accepts -> SYSTEM_APP_DATA_CLEARED, double-click blocked until destroy.
        var systemCalls = 0
        assertEquals(
            ResetFinalOutcome.SYSTEM_APP_DATA_CLEARED,
            coordinator.executeSystemReset {
                systemCalls++
                true
            }
        )
        assertTrue(coordinator.isResetInProgress)
        assertEquals(
            ResetFinalOutcome.IGNORED_ALREADY_IN_PROGRESS,
            coordinator.executeSystemReset {
                systemCalls++
                true
            }
        )
        assertEquals(1, systemCalls)
    }

    @Test
    fun granularResetSeparatesFailureWebStorageFailureAndActivityGoneFromFullWipe() {
        val coordinator = SessionResetCoordinator()
        val gen = coordinator.beginReset()!!
        assertEquals(
            ResetFinalOutcome.GRANULAR_COMPLETED,
            coordinator.completeGranularReset(
                generation = gen,
                activityAlive = true,
                cookieResult = CookieClearResult.NothingToClear,
                webViewRecreated = true,
                webStorageCleared = true
            )
        )
        assertNotEquals(
            ResetFinalOutcome.SYSTEM_APP_DATA_CLEARED,
            ResetFinalOutcome.GRANULAR_COMPLETED
        )

        // OBS-03: WebStorage deletion failure must surface as FAILED rather than silent success.
        val genStorageFail = coordinator.beginReset()!!
        assertEquals(
            ResetFinalOutcome.FAILED,
            coordinator.completeGranularReset(
                generation = genStorageFail,
                activityAlive = true,
                cookieResult = CookieClearResult.Cleared,
                webViewRecreated = true,
                webStorageCleared = false
            )
        )

        val genFail = coordinator.beginReset()!!
        assertEquals(
            ResetFinalOutcome.FAILED,
            coordinator.completeGranularReset(
                generation = genFail,
                activityAlive = true,
                cookieResult = CookieClearResult.Failed("cookie_flush_failed"),
                webViewRecreated = true
            )
        )

        val genGone = coordinator.beginReset()!!
        assertEquals(
            ResetFinalOutcome.IGNORED_ACTIVITY_GONE,
            coordinator.completeGranularReset(
                generation = genGone,
                activityAlive = false,
                cookieResult = CookieClearResult.Cleared,
                webViewRecreated = false
            )
        )
    }
}
