package com.agy.remote.core

import android.annotation.SuppressLint
import android.content.Context
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.webkit.WebSettings
import android.webkit.WebView
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewFeature
import com.agy.remote.BuildConfig
import kotlin.math.abs

/**
 * Hardened WebView for AGY Remote (API 21-35).
 *
 * - Keeps honest device System WebView User-Agent (ADR-003 Decision 1)
 * - Applies strict WebSettings baseline (ADR-004 §2)
 * - Never exposes a native-to-JS bridge or injects DOM scripts (ADR-004 §4)
 * - Isolates horizontal swipes & multi-touch from parent SwipeRefreshLayout (ADR-002 §7)
 */
class RemoteWebView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = android.R.attr.webViewStyle
) : WebView(context, attrs, defStyleAttr) {

    companion object {
        const val DEFAULT_TEXT_ZOOM: Int = 100
        val ALLOWED_TEXT_ZOOM_PRESETS: Set<Int> = setOf(85, 100, 115, 130)

        fun normalizeTextZoom(percent: Int): Int {
            return if (percent in ALLOWED_TEXT_ZOOM_PRESETS) percent else DEFAULT_TEXT_ZOOM
        }
    }

    private val touchSlop: Int = ViewConfiguration.get(context).scaledTouchSlop
    private var downX: Float = 0f
    private var downY: Float = 0f
    private var horizontalLock: Boolean = false

    init {
        configureSecurityBaseline()
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun configureSecurityBaseline() {
        WebView.setWebContentsDebuggingEnabled(BuildConfig.DEBUG)

        isFocusable = true
        isFocusableInTouchMode = true
        overScrollMode = OVER_SCROLL_IF_CONTENT_SCROLLS

        settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true

            allowFileAccess = false
            allowContentAccess = true
            @Suppress("DEPRECATION")
            allowFileAccessFromFileURLs = false
            @Suppress("DEPRECATION")
            allowUniversalAccessFromFileURLs = false

            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW

            @Suppress("DEPRECATION")
            savePassword = false
            javaScriptCanOpenWindowsAutomatically = false
            setSupportMultipleWindows(false)

            cacheMode = WebSettings.LOAD_DEFAULT
            mediaPlaybackRequiresUserGesture = true

            // Keep accessibility pinch-zoom enabled without legacy on-screen zoom buttons.
            setSupportZoom(true)
            builtInZoomControls = true
            displayZoomControls = false
            textZoom = DEFAULT_TEXT_ZOOM

            // ADR-003 Decision 1: Do NOT override or spoof userAgentString.
            if (WebViewFeature.isFeatureSupported(WebViewFeature.SAFE_BROWSING_ENABLE)) {
                try {
                    WebSettingsCompat.setSafeBrowsingEnabled(this, true)
                } catch (_: Throwable) {
                    // Fallback gracefully on providers with partial WebKit feature support.
                }
            }
        }
    }

    fun applyTextZoom(percent: Int) {
        val safeZoom = normalizeTextZoom(percent)
        if (settings.textZoom != safeZoom) {
            settings.textZoom = safeZoom
        }
    }

    fun canPullToRefresh(): Boolean {
        return !horizontalLock && scrollY == 0 && !canScrollVertically(-1)
    }

    override fun onTouchEvent(event: MotionEvent?): Boolean {
        if (event != null) {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.x
                    downY = event.y
                    horizontalLock = false
                }
                MotionEvent.ACTION_POINTER_DOWN -> {
                    // Multi-touch (pinch-zoom) must not be intercepted by SwipeRefreshLayout.
                    horizontalLock = true
                    parent?.requestDisallowInterceptTouchEvent(true)
                }
                MotionEvent.ACTION_MOVE -> {
                    if (event.pointerCount > 1) {
                        horizontalLock = true
                        parent?.requestDisallowInterceptTouchEvent(true)
                    } else if (!horizontalLock) {
                        val dx = abs(event.x - downX)
                        val dy = abs(event.y - downY)
                        if (dx > touchSlop && dx > dy) {
                            horizontalLock = true
                            parent?.requestDisallowInterceptTouchEvent(true)
                        }
                    }
                }
                MotionEvent.ACTION_UP,
                MotionEvent.ACTION_CANCEL -> {
                    horizontalLock = false
                    parent?.requestDisallowInterceptTouchEvent(false)
                }
            }
        }
        return super.onTouchEvent(event)
    }
}
