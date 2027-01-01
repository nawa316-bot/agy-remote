package com.agy.remote.core

import android.graphics.Bitmap
import android.net.http.SslError
import android.os.Build
import android.os.Message
import android.webkit.RenderProcessGoneDetail
import android.webkit.SslErrorHandler
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.annotation.RequiresApi
import com.agy.remote.contract.PageState
import com.agy.remote.security.ExternalLinkKind
import com.agy.remote.security.NavigationDecision
import com.agy.remote.security.NavigationPolicy
import java.net.URI
import java.util.Locale

enum class MainFrameErrorKind {
    NETWORK_OR_LOAD,
    SSL_ERROR,
    UNTRUSTED_ORIGIN,
    HTTP_SERVER_ERROR
}

enum class SslErrorScope {
    MAIN_FRAME,
    SUBRESOURCE_OR_STALE
}

/**
 * Pure-Kotlin navigation state machine for main-frame vs sub-resource isolation (ADR-002 §6, CR-05).
 * Tested directly on JVM without Android runtime.
 */
class PageNavigationStateMachine {

    var pageState: PageState = PageState.INITIAL
        private set

    var currentNavigationId: Long = 0L
        private set

    var activeUrl: String? = null
        private set

    var lastSafeRemoteUrl: String = NavigationPolicy.REMOTE_HOME_URL
        private set

    private var failedNavigationId: Long = -1L

    fun onMainFrameStarted(url: String?): PageState {
        currentNavigationId++
        activeUrl = url
        if (NavigationPolicy.isSafeRemoteRetryUrl(url)) {
            lastSafeRemoteUrl = url ?: NavigationPolicy.REMOTE_HOME_URL
        }
        pageState = PageState.LOADING
        return pageState
    }

    fun onMainFrameError(navigationId: Long = currentNavigationId): PageState {
        if (navigationId != currentNavigationId) {
            return pageState
        }
        failedNavigationId = navigationId
        pageState = PageState.MAIN_FRAME_ERROR
        return pageState
    }

    fun onSubresourceError(): PageState {
        // EC-02 & ADR-002 §6: Subresource errors NEVER overwrite active page state.
        return pageState
    }

    /**
     * Classifies an SSL error before deciding whether to transition the main document state (CR-05).
     * Note: SSL errors are ALWAYS cancelled via `handler.cancel()` regardless of scope; this
     * classification prevents subresource or stale SSL failures from wiping a healthy READY document.
     */
    fun classifySslError(failingUrl: String?, currentWebViewUrl: String?): SslErrorScope {
        if (pageState == PageState.RENDERER_LOST) {
            return SslErrorScope.SUBRESOURCE_OR_STALE
        }
        val cleanFailing = failingUrl?.trim()?.takeIf { it.isNotEmpty() }
        if (cleanFailing == null) {
            return if (pageState == PageState.INITIAL || pageState == PageState.LOADING) {
                SslErrorScope.MAIN_FRAME
            } else {
                SslErrorScope.SUBRESOURCE_OR_STALE
            }
        }

        val matchesActive = activeUrl != null && urlsMatchDocumentTarget(cleanFailing, activeUrl!!)
        val matchesWebView =
            currentWebViewUrl != null && urlsMatchDocumentTarget(cleanFailing, currentWebViewUrl)

        return when (pageState) {
            PageState.INITIAL,
            PageState.LOADING -> {
                if (matchesActive || matchesWebView) {
                    SslErrorScope.MAIN_FRAME
                } else {
                    SslErrorScope.SUBRESOURCE_OR_STALE
                }
            }
            PageState.READY -> {
                // On a healthy READY document, subresource SSL errors (other URLs/assets)
                // must NOT replace the active remote session.
                SslErrorScope.SUBRESOURCE_OR_STALE
            }
            PageState.MAIN_FRAME_ERROR,
            PageState.RENDERER_LOST -> SslErrorScope.SUBRESOURCE_OR_STALE
        }
    }

    fun onMainFrameFinished(url: String?): PageState {
        activeUrl = url
        if (NavigationPolicy.isSafeRemoteRetryUrl(url)) {
            lastSafeRemoteUrl = url ?: NavigationPolicy.REMOTE_HOME_URL
        }
        if (failedNavigationId == currentNavigationId) {
            // Do NOT overwrite MAIN_FRAME_ERROR when onPageFinished fires after an error.
            return pageState
        }
        if (pageState == PageState.RENDERER_LOST) {
            return pageState
        }
        pageState = PageState.READY
        return pageState
    }

    fun onRenderProcessGone(): PageState {
        pageState = PageState.RENDERER_LOST
        return pageState
    }

    fun matchesActiveNavigationUrl(failingUrl: String?): Boolean {
        if (failingUrl.isNullOrBlank()) return false
        val current = activeUrl ?: return true
        return urlsMatchDocumentTarget(failingUrl, current)
    }

    private fun urlsMatchDocumentTarget(first: String, second: String): Boolean {
        if (first == second) return true
        return try {
            val u1 = URI(first)
            val u2 = URI(second)
            val s1 = u1.scheme?.lowercase(Locale.ROOT)
            val s2 = u2.scheme?.lowercase(Locale.ROOT)
            val h1 = u1.host?.lowercase(Locale.ROOT)
            val h2 = u2.host?.lowercase(Locale.ROOT)
            val p1 = (u1.rawPath ?: "").trimEnd('/')
            val p2 = (u2.rawPath ?: "").trimEnd('/')
            s1 != null && s1 == s2 && h1 != null && h1 == h2 && p1 == p2
        } catch (_: Throwable) {
            false
        }
    }
}

interface RemoteWebViewCallbacks {
    fun onPageStateChanged(
        pageState: PageState,
        url: String?,
        canGoBack: Boolean,
        canGoForward: Boolean,
        bookmarkableUrl: String?
    )

    fun onMainFrameError(kind: MainFrameErrorKind, isAuthContext: Boolean, httpStatusCode: Int? = null)
    fun onSubresourceErrorIgnored()
    fun onAuthFallbackSuggested(reason: String)
    fun onExternalNavigationRequested(url: String, kind: ExternalLinkKind, requireConfirmation: Boolean)
    fun onNavigationBlocked(reason: String)
    fun onTrustedDocumentFinished(url: String)
    fun onRenderProcessGone(didCrash: Boolean): Boolean
}

/**
 * WebViewClient supporting API 21-35 with strict NavigationPolicy enforcement,
 * main-frame error isolation, unconditional SSL cancel, and renderer crash recovery.
 */
class RemoteWebViewClient(
    private val callbacks: RemoteWebViewCallbacks,
    val stateMachine: PageNavigationStateMachine = PageNavigationStateMachine()
) : WebViewClient() {

    @RequiresApi(Build.VERSION_CODES.N)
    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
        val url = request.url?.toString()
        val assessment = NavigationPolicy.evaluate(url)

        if (!request.isForMainFrame) {
            // ADR-004 §3.9: Never launch external apps/browser from iframe or subresource.
            return when (assessment.decision) {
                NavigationDecision.ALLOW_REMOTE,
                NavigationDecision.ALLOW_GOOGLE_WEB -> false
                NavigationDecision.OPEN_EXTERNAL,
                NavigationDecision.BLOCK -> true
            }
        }

        return handleMainFrameDecision(
            url = url,
            decision = assessment.decision,
            externalKind = assessment.externalLinkKind,
            reason = assessment.reason,
            requireConfirmationForHttps = !request.hasGesture()
        )
    }

    @Suppress("DEPRECATION")
    override fun shouldOverrideUrlLoading(view: WebView, url: String?): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            return false
        }
        val assessment = NavigationPolicy.evaluate(url)
        // ADR-004 §3.9: On API 21-23 legacy overload without main-frame/gesture flags,
        // apply conservative confirmation policy for external links.
        return handleMainFrameDecision(
            url = url,
            decision = assessment.decision,
            externalKind = assessment.externalLinkKind,
            reason = assessment.reason,
            requireConfirmationForHttps = true
        )
    }

    private fun handleMainFrameDecision(
        url: String?,
        decision: NavigationDecision,
        externalKind: ExternalLinkKind,
        reason: String,
        requireConfirmationForHttps: Boolean
    ): Boolean {
        return when (decision) {
            NavigationDecision.ALLOW_REMOTE,
            NavigationDecision.ALLOW_GOOGLE_WEB -> false
            NavigationDecision.OPEN_EXTERNAL -> {
                if (url != null) {
                    val needsConfirm = externalKind == ExternalLinkKind.HTTP_REQUIRES_CONFIRMATION ||
                        requireConfirmationForHttps
                    callbacks.onExternalNavigationRequested(url, externalKind, needsConfirm)
                }
                true
            }
            NavigationDecision.BLOCK -> {
                callbacks.onNavigationBlocked(reason)
                true
            }
        }
    }

    override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
        super.onPageStarted(view, url, favicon)
        if (!NavigationPolicy.isInternalAllowed(url)) {
            // ADR-004 §3: Re-verify top-level document origin on lifecycle callbacks.
            view?.stopLoading()
            val state = stateMachine.onMainFrameError()
            callbacks.onPageStateChanged(
                pageState = state,
                url = null,
                canGoBack = view?.canGoBack() ?: false,
                canGoForward = view?.canGoForward() ?: false,
                bookmarkableUrl = null
            )
            callbacks.onMainFrameError(MainFrameErrorKind.UNTRUSTED_ORIGIN, isAuthContext = false)
            return
        }

        val state = stateMachine.onMainFrameStarted(url)
        callbacks.onPageStateChanged(
            pageState = state,
            url = url,
            canGoBack = view?.canGoBack() ?: false,
            canGoForward = view?.canGoForward() ?: false,
            bookmarkableUrl = NavigationPolicy.canonicalizeBookmarkUrl(url)
        )
    }

    override fun onPageFinished(view: WebView?, url: String?) {
        super.onPageFinished(view, url)
        val state = stateMachine.onMainFrameFinished(url)
        val bookmarkable = if (state == PageState.READY) {
            NavigationPolicy.canonicalizeBookmarkUrl(url)
        } else {
            null
        }
        callbacks.onPageStateChanged(
            pageState = state,
            url = url,
            canGoBack = view?.canGoBack() ?: false,
            canGoForward = view?.canGoForward() ?: false,
            bookmarkableUrl = bookmarkable
        )
        if (state == PageState.READY && url != null && NavigationPolicy.isInternalAllowed(url)) {
            callbacks.onTrustedDocumentFinished(url)
            if (NavigationPolicy.isAuthOrigin(url)) {
                callbacks.onAuthFallbackSuggested("google_auth_surface")
            }
        }
    }

    @RequiresApi(Build.VERSION_CODES.M)
    override fun onReceivedError(
        view: WebView,
        request: WebResourceRequest,
        error: WebResourceError
    ) {
        if (!request.isForMainFrame) {
            stateMachine.onSubresourceError()
            callbacks.onSubresourceErrorIgnored()
            return
        }
        val failingUrl = request.url?.toString()
        val state = stateMachine.onMainFrameError()
        callbacks.onPageStateChanged(
            pageState = state,
            url = failingUrl,
            canGoBack = view.canGoBack(),
            canGoForward = view.canGoForward(),
            bookmarkableUrl = null
        )
        callbacks.onMainFrameError(
            kind = MainFrameErrorKind.NETWORK_OR_LOAD,
            isAuthContext = NavigationPolicy.isAuthOrigin(failingUrl)
        )
    }

    @Suppress("DEPRECATION")
    override fun onReceivedError(
        view: WebView,
        errorCode: Int,
        description: String?,
        failingUrl: String?
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            return
        }
        // API 21-22 legacy path: ignore stale callbacks not matching active navigation.
        if (!stateMachine.matchesActiveNavigationUrl(failingUrl)) {
            stateMachine.onSubresourceError()
            callbacks.onSubresourceErrorIgnored()
            return
        }
        val state = stateMachine.onMainFrameError()
        callbacks.onPageStateChanged(
            pageState = state,
            url = failingUrl,
            canGoBack = view.canGoBack(),
            canGoForward = view.canGoForward(),
            bookmarkableUrl = null
        )
        callbacks.onMainFrameError(
            kind = MainFrameErrorKind.NETWORK_OR_LOAD,
            isAuthContext = NavigationPolicy.isAuthOrigin(failingUrl)
        )
    }

    @RequiresApi(Build.VERSION_CODES.M)
    override fun onReceivedHttpError(
        view: WebView,
        request: WebResourceRequest,
        errorResponse: WebResourceResponse
    ) {
        if (!request.isForMainFrame) {
            stateMachine.onSubresourceError()
            callbacks.onSubresourceErrorIgnored()
            return
        }
        val statusCode = errorResponse.statusCode
        val failingUrl = request.url?.toString()
        when {
            statusCode == 401 || statusCode == 403 -> {
                // ADR-002 §6: Never conflate 401/403 with offline; suggest browser login fallback.
                callbacks.onAuthFallbackSuggested("http_$statusCode")
            }
            statusCode == 429 || statusCode >= 500 -> {
                val state = stateMachine.onMainFrameError()
                callbacks.onPageStateChanged(
                    pageState = state,
                    url = failingUrl,
                    canGoBack = view.canGoBack(),
                    canGoForward = view.canGoForward(),
                    bookmarkableUrl = null
                )
                callbacks.onMainFrameError(
                    kind = MainFrameErrorKind.HTTP_SERVER_ERROR,
                    isAuthContext = NavigationPolicy.isAuthOrigin(failingUrl),
                    httpStatusCode = statusCode
                )
            }
        }
    }

    override fun onReceivedSslError(view: WebView, handler: SslErrorHandler, error: SslError) {
        // ADR-004 §2 & ADR-002 §6: Always cancel SSL errors; never allow certificate bypass.
        handler.cancel()

        // CR-05: Classify SSL error context so subresource/stale SSL failures never wipe
        // a healthy READY document while still blocking the insecure subresource.
        val scope = stateMachine.classifySslError(
            failingUrl = error.url,
            currentWebViewUrl = view.url
        )
        if (scope != SslErrorScope.MAIN_FRAME) {
            stateMachine.onSubresourceError()
            callbacks.onSubresourceErrorIgnored()
            return
        }

        val state = stateMachine.onMainFrameError()
        callbacks.onPageStateChanged(
            pageState = state,
            url = error.url,
            canGoBack = view.canGoBack(),
            canGoForward = view.canGoForward(),
            bookmarkableUrl = null
        )
        callbacks.onMainFrameError(
            kind = MainFrameErrorKind.SSL_ERROR,
            isAuthContext = NavigationPolicy.isAuthOrigin(error.url)
        )
    }

    override fun onFormResubmission(view: WebView, dontResend: Message, resend: Message) {
        // ADR-002 §6: Never automatically replay POST form submissions.
        dontResend.sendToTarget()
    }

    @RequiresApi(Build.VERSION_CODES.O)
    override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
        stateMachine.onRenderProcessGone()
        return callbacks.onRenderProcessGone(didCrash = detail.didCrash())
    }
}
