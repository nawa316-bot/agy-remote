package com.agy.remote.core

import com.agy.remote.security.NavigationPolicy

/**
 * Pure-Kotlin guards and planners for Activity startup recovery (CR-02),
 * safe WebView saved state validation (CR-06), banner priority (CR-01),
 * and coordinated session reset decisions (CR-04).
 *
 * Zero Android/AndroidX imports for deterministic JVM regression testing.
 */
object WebViewStateGuard {

    const val MAX_SAVED_HISTORY_ITEMS: Int = 25
    const val MAX_SAVED_BUNDLE_BYTES: Int = 128 * 1024 // 128 KiB to avoid TransactionTooLargeException

    /**
     * Validates that EVERY entry in WebView back/forward history is a safe bookmarkable
     * remote URL (no OAuth/accounts, no query/fragment tokens, no external origins).
     */
    fun isHistorySafeToPersist(historyUrls: List<String?>): Boolean {
        if (historyUrls.isEmpty() || historyUrls.size > MAX_SAVED_HISTORY_ITEMS) {
            return false
        }
        return historyUrls.all { url -> NavigationPolicy.isBookmarkableRemoteUrl(url) }
    }

    fun isBundleSizeSafe(byteCount: Int): Boolean {
        return byteCount in 1..MAX_SAVED_BUNDLE_BYTES
    }
}

enum class StartupNavigationAction {
    KEEP_RESTORED_STATE,
    LOAD_URL
}

data class StartupNavigationPlan(
    val action: StartupNavigationAction,
    val targetUrl: String? = null
)

/**
 * Ensures each live WebView instance dispatches initial navigation at most once,
 * without reusing stale flags across Activity recreation (CR-02, ADR-002 §2).
 */
class StartupNavigationCoordinator {

    var dispatchedForLiveInstance: Boolean = false
        private set

    fun planAndMark(
        restoredSafely: Boolean,
        startupBookmarkUrl: String?
    ): StartupNavigationPlan? {
        if (dispatchedForLiveInstance) {
            return null
        }
        dispatchedForLiveInstance = true
        if (restoredSafely) {
            return StartupNavigationPlan(StartupNavigationAction.KEEP_RESTORED_STATE, null)
        }
        val safeTarget = NavigationPolicy.canonicalizeBookmarkUrl(startupBookmarkUrl)
            ?: NavigationPolicy.REMOTE_HOME_URL
        return StartupNavigationPlan(StartupNavigationAction.LOAD_URL, safeTarget)
    }

    fun resetForNewWebViewInstance() {
        dispatchedForLiveInstance = false
    }
}

enum class ActiveTopBanner {
    NONE,
    CONNECTION,
    AUTH_FALLBACK,
    PROVIDER_WARNING
}

object BannerPriorityResolver {
    /**
     * UI_SPEC §2: Max 1 banner active at a time with priority:
     * Connection Watchdog Banner > OAuth Fallback Banner > Outdated WebView Banner.
     */
    fun resolve(
        connectionBannerActive: Boolean,
        authFallbackVisible: Boolean,
        providerWarningEligible: Boolean,
        providerWarningDismissed: Boolean
    ): ActiveTopBanner {
        return when {
            connectionBannerActive -> ActiveTopBanner.CONNECTION
            authFallbackVisible -> ActiveTopBanner.AUTH_FALLBACK
            providerWarningEligible && !providerWarningDismissed -> ActiveTopBanner.PROVIDER_WARNING
            else -> ActiveTopBanner.NONE
        }
    }
}

enum class ResetFinalOutcome {
    IGNORED_ALREADY_IN_PROGRESS,
    IGNORED_ACTIVITY_GONE,
    SYSTEM_APP_DATA_CLEARED,
    GRANULAR_COMPLETED,
    FAILED
}

/**
 * Pure-Kotlin state machine governing single-flight coordinated reset (CR-04, ADR-005 §6).
 */
class SessionResetCoordinator {

    private var inProgress: Boolean = false
    private var resetGeneration: Long = 0L
    private var completedGeneration: Long = 0L

    val isResetInProgress: Boolean
        get() = inProgress

    fun beginReset(): Long? {
        if (inProgress) return null
        inProgress = true
        resetGeneration++
        return resetGeneration
    }

    /**
     * Production orchestration entry point for full OS data wipe (`clearApplicationUserData()`).
     * Catches operational ActivityManager exceptions (`SecurityException`, `IllegalStateException`,
     * `RuntimeException`), unlocks retry on denial/failure, and holds the lock until
     * `cancelOnDestroy()` once the OS accepts the wipe.
     */
    fun executeSystemReset(requestSystemClear: () -> Boolean): ResetFinalOutcome {
        val generation = beginReset() ?: return ResetFinalOutcome.IGNORED_ALREADY_IN_PROGRESS
        val accepted = try {
            requestSystemClear()
        } catch (_: SecurityException) {
            false
        } catch (_: IllegalStateException) {
            false
        } catch (_: RuntimeException) {
            false
        }
        return completeSystemReset(generation = generation, clearedBySystem = accepted)
    }

    /**
     * CR-04: Strict full-system reset outcome.
     * - OS acceptance keeps reset locked (`inProgress = true`) until `cancelOnDestroy()`,
     *   and marks `completedGeneration` so duplicate calls with the same generation return
     *   `IGNORED_ALREADY_IN_PROGRESS`.
     * - OS denial resets the lock and returns FAILED so retry is never stuck permanently.
     */
    fun completeSystemReset(generation: Long, clearedBySystem: Boolean): ResetFinalOutcome {
        if (!inProgress || generation != resetGeneration || generation == completedGeneration) {
            return ResetFinalOutcome.IGNORED_ALREADY_IN_PROGRESS
        }
        completedGeneration = generation
        return if (clearedBySystem) {
            ResetFinalOutcome.SYSTEM_APP_DATA_CLEARED
        } else {
            inProgress = false
            ResetFinalOutcome.FAILED
        }
    }

    fun onSystemClearResult(generation: Long, clearedBySystem: Boolean): ResetFinalOutcome? {
        if (!inProgress || generation != resetGeneration || generation == completedGeneration) {
            return ResetFinalOutcome.IGNORED_ALREADY_IN_PROGRESS
        }
        return if (clearedBySystem) {
            completedGeneration = generation
            inProgress = false
            ResetFinalOutcome.SYSTEM_APP_DATA_CLEARED
        } else {
            null
        }
    }

    fun completeGranularReset(
        generation: Long,
        activityAlive: Boolean,
        cookieResult: CookieClearResult,
        webViewRecreated: Boolean,
        webStorageCleared: Boolean = true
    ): ResetFinalOutcome {
        if (!inProgress || generation != resetGeneration || generation == completedGeneration) {
            return ResetFinalOutcome.IGNORED_ALREADY_IN_PROGRESS
        }
        completedGeneration = generation
        inProgress = false
        if (!activityAlive) {
            return ResetFinalOutcome.IGNORED_ACTIVITY_GONE
        }
        return when {
            !webStorageCleared -> ResetFinalOutcome.FAILED
            cookieResult is CookieClearResult.Failed -> ResetFinalOutcome.FAILED
            !webViewRecreated -> ResetFinalOutcome.FAILED
            else -> ResetFinalOutcome.GRANULAR_COMPLETED
        }
    }

    fun cancelOnDestroy() {
        resetGeneration++
        inProgress = false
    }
}
