package com.agy.remote.core

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.webkit.CookieManager
import android.webkit.WebView
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/**
 * Explicit outcome for asynchronous WebView cookie clearing (CR-04, ADR-005 §6).
 * Distinguishes successful removal, empty cookie jar (`removed=false`), and actual API failure.
 */
sealed class CookieClearResult {
    data object Cleared : CookieClearResult()
    data object NothingToClear : CookieClearResult()
    data class Failed(val reason: String) : CookieClearResult()
}

/**
 * Coordinates WebView cookie policy, coalesced background flushes, periodic foreground flushes,
 * and serialized cookie clearing (ADR-003 Decision 2 & ADR-005 §6).
 *
 * Cookies are never copied to SharedPreferences, logs, clipboard, download headers, or browsers.
 */
class CookieCoordinator(
    private val mainHandler: Handler = Handler(Looper.getMainLooper())
) {

    companion object {
        const val PERIODIC_FLUSH_INTERVAL_MS: Long = 60_000L
        const val COALESCE_WINDOW_MS: Long = 2_000L
    }

    private val serialExecutor: ExecutorService = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "agy-cookie-coordinator").apply { isDaemon = true }
    }

    private val isShutdown = AtomicBoolean(false)
    private val flushQueued = AtomicBoolean(false)
    private val lastFlushElapsedMs = AtomicLong(0L)
    private val generation = AtomicLong(0L)

    private val periodicFlushRunnable = object : Runnable {
        override fun run() {
            if (isShutdown.get()) return
            requestFlush(force = false)
            mainHandler.postDelayed(this, PERIODIC_FLUSH_INTERVAL_MS)
        }
    }

    fun configureForWebView(webView: WebView) {
        try {
            val cookieManager = CookieManager.getInstance()
            cookieManager.setAcceptCookie(true)
            cookieManager.setAcceptThirdPartyCookies(webView, true)
        } catch (_: Throwable) {
            // Gracefully handle devices where WebView CookieManager initialization fails.
        }
    }

    fun startPeriodicFlush() {
        if (isShutdown.get()) return
        mainHandler.removeCallbacks(periodicFlushRunnable)
        mainHandler.postDelayed(periodicFlushRunnable, PERIODIC_FLUSH_INTERVAL_MS)
    }

    fun stopPeriodicFlush() {
        mainHandler.removeCallbacks(periodicFlushRunnable)
    }

    fun requestFlush(force: Boolean = false) {
        if (isShutdown.get()) return
        val now = SystemClock.elapsedRealtime()
        if (!force && (now - lastFlushElapsedMs.get()) < COALESCE_WINDOW_MS) {
            return
        }
        if (!flushQueued.compareAndSet(false, true)) {
            return
        }
        val expectedGen = generation.get()
        try {
            serialExecutor.execute {
                try {
                    if (!isShutdown.get() && generation.get() == expectedGen) {
                        CookieManager.getInstance().flush()
                        lastFlushElapsedMs.set(SystemClock.elapsedRealtime())
                    }
                } catch (_: Throwable) {
                    // Do not crash rendering path if provider cookie flush fails.
                } finally {
                    flushQueued.set(false)
                }
            }
        } catch (_: Throwable) {
            flushQueued.set(false)
        }
    }

    fun flushNowAsync() {
        requestFlush(force = true)
    }

    /**
     * Cancels scheduled flushes, invalidates in-flight flush generation, clears all cookies
     * via CookieManager.removeAllCookies, flushes off-main-thread, and invokes [onComplete]
     * on the main thread with an explicit [CookieClearResult].
     */
    fun clearAllCookies(onComplete: (CookieClearResult) -> Unit) {
        stopPeriodicFlush()
        val clearGeneration = generation.incrementAndGet()
        if (isShutdown.get()) {
            mainHandler.post { onComplete(CookieClearResult.Failed("coordinator_shutdown")) }
            return
        }

        try {
            val cookieManager = CookieManager.getInstance()
            cookieManager.removeAllCookies { hadCookies ->
                if (isShutdown.get() || generation.get() != clearGeneration) {
                    mainHandler.post { onComplete(CookieClearResult.Failed("reset_interrupted")) }
                    return@removeAllCookies
                }
                try {
                    serialExecutor.execute {
                        val result = try {
                            cookieManager.flush()
                            lastFlushElapsedMs.set(SystemClock.elapsedRealtime())
                            if (hadCookies) CookieClearResult.Cleared else CookieClearResult.NothingToClear
                        } catch (_: Throwable) {
                            CookieClearResult.Failed("cookie_flush_failed")
                        }
                        mainHandler.post { onComplete(result) }
                    }
                } catch (_: Throwable) {
                    mainHandler.post { onComplete(CookieClearResult.Failed("executor_rejected")) }
                }
            }
        } catch (_: Throwable) {
            mainHandler.post { onComplete(CookieClearResult.Failed("cookie_api_unavailable")) }
        }
    }

    fun shutdown() {
        if (isShutdown.compareAndSet(false, true)) {
            stopPeriodicFlush()
            generation.incrementAndGet()
            serialExecutor.shutdownNow()
        }
    }
}
