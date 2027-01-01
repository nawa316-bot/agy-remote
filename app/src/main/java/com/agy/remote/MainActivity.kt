package com.agy.remote

import android.app.ActivityManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Parcel
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.webkit.WebBackForwardList
import android.webkit.WebChromeClient
import android.webkit.WebStorage
import android.webkit.WebView
import android.widget.FrameLayout
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.browser.customtabs.CustomTabsIntent
import androidx.core.content.ContextCompat
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import androidx.lifecycle.lifecycleScope
import com.agy.remote.connectivity.ConnectionWatchdog
import com.agy.remote.connectivity.ConnectivityBannerMode
import com.agy.remote.contract.ConnectionState
import com.agy.remote.contract.PageState
import com.agy.remote.contract.RemoteActions
import com.agy.remote.contract.RemoteUiState
import com.agy.remote.core.ActiveTopBanner
import com.agy.remote.core.BannerPriorityResolver
import com.agy.remote.core.CookieClearResult
import com.agy.remote.core.CookieCoordinator
import com.agy.remote.core.MainFrameErrorKind
import com.agy.remote.core.RemoteChromeCallbacks
import com.agy.remote.core.RemoteChromeClient
import com.agy.remote.core.RemoteWebView
import com.agy.remote.core.RemoteWebViewCallbacks
import com.agy.remote.core.RemoteWebViewClient
import com.agy.remote.core.ResetFinalOutcome
import com.agy.remote.core.SessionResetCoordinator
import com.agy.remote.core.StartupNavigationAction
import com.agy.remote.core.StartupNavigationCoordinator
import com.agy.remote.core.WebViewProviderInfo
import com.agy.remote.core.WebViewStateGuard
import com.agy.remote.core.WebViewVersionGuard
import com.agy.remote.data.DefaultLocalStateRepository
import com.agy.remote.data.SharedPreferencesStore
import com.agy.remote.databinding.ActivityMainBinding
import com.agy.remote.files.DownloadCoordinator
import com.agy.remote.files.FileChooserCoordinator
import com.agy.remote.model.AppSettings
import com.agy.remote.model.DiagnosticsInfo
import com.agy.remote.model.ThemeMode
import com.agy.remote.security.ExternalLinkKind
import com.agy.remote.security.NavigationPolicy
import com.agy.remote.ui.ProductivityController
import com.agy.remote.ui.WindowPolicy
import com.google.android.material.snackbar.Snackbar
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * Single-Activity host for AGY Remote (API 21-35).
 *
 * Lifecycle & integration invariants (ADR-002, ADR-005, CR-01..CR-07):
 * - Single live RemoteWebView instance retained across orientation/keyboard/resize configChanges.
 * - Single owner for window flags via ProductivityController -> WindowPolicy (applied sync BEFORE WebView).
 * - ConnectionWatchdog registered once per onStart and unregistered idempotently on onStop.
 * - Startup navigation dispatched once per live WebView instance; never relies on stale saved flags.
 * - Saved WebView history validated across EVERY history entry and bounded in serialized byte size.
 */
class MainActivity : AppCompatActivity(), RemoteActions {

    companion object {
        private const val DOUBLE_BACK_WINDOW_MS: Long = 2_000L
        private const val KEY_WEBVIEW_STATE = "agy_safe_webview_state"
        private const val KEY_HAS_SAFE_WEBVIEW_STATE = "agy_has_safe_webview_state"
        private const val PLAY_STORE_WEBVIEW_URI =
            "https://play.google.com/store/apps/details?id=${WebViewVersionGuard.PLAY_STORE_WEBVIEW_PACKAGE}"
    }

    lateinit var binding: ActivityMainBinding
        private set

    private var remoteWebView: RemoteWebView? = null
    private var remoteWebViewClient: RemoteWebViewClient? = null
    private var remoteChromeClient: RemoteChromeClient? = null

    private lateinit var localStateRepository: DefaultLocalStateRepository
    private lateinit var productivityController: ProductivityController
    private lateinit var connectionWatchdog: ConnectionWatchdog
    private lateinit var cookieCoordinator: CookieCoordinator
    private lateinit var fileChooserCoordinator: FileChooserCoordinator
    private lateinit var downloadCoordinator: DownloadCoordinator
    private lateinit var providerInfo: WebViewProviderInfo

    private val startupNavigationCoordinator = StartupNavigationCoordinator()
    private val sessionResetCoordinator = SessionResetCoordinator()

    private var uiState: RemoteUiState = RemoteUiState()
    private var currentTextZoom: Int = AppSettings.DEFAULT_TEXT_ZOOM
    private var currentPrivacyShieldEnabled: Boolean = false
    private var appliedStartupThemeMode: ThemeMode = ThemeMode.SYSTEM
    private var isActivityResumed: Boolean = false
    private var pullToRefreshUserEnabled: Boolean = false
    private var connectionBannerActive: Boolean = false
    private var providerWarningDismissed: Boolean = false
    private var authBannerVisible: Boolean = false
    private var lastBackPressElapsedMs: Long = 0L

    private var customFullscreenView: View? = null
    private var customFullscreenCallback: WebChromeClient.CustomViewCallback? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)

        WindowCompat.setDecorFitsSystemWindows(window, false)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        // Instantiate repository, core coordinators, productivity shell, and watchdog once per Activity.
        localStateRepository = DefaultLocalStateRepository(SharedPreferencesStore(this))
        cookieCoordinator = CookieCoordinator()
        fileChooserCoordinator = FileChooserCoordinator(activity = this) { message ->
            showTransientMessage(message)
        }
        downloadCoordinator = DownloadCoordinator(
            isPrivacyShieldEnabled = { currentPrivacyShieldEnabled },
            onUserMessage = { message -> showTransientMessage(message) }
        )

        providerInfo = WebViewVersionGuard.inspect(this)

        productivityController = ProductivityController(
            activity = this,
            remoteActions = this,
            repository = localStateRepository,
            quickControlHost = binding.quickControlHost,
            connectionBannerHost = binding.connectionBanner,
            diagnosticsProvider = { buildDiagnosticsInfo() },
            onSettingsApplied = { settings -> applySettingsToActivity(settings) }
        )

        // ADR-002 §2 & CR-01: Apply Privacy Shield (FLAG_SECURE) and Keep Screen On synchronously
        // BEFORE attaching or revealing any sensitive WebView content.
        val initialSettings = productivityController.applyInitialWindowPolicySync()
        appliedStartupThemeMode = initialSettings.themeMode
        applyStartupNightModeIfSafe(initialSettings.themeMode)
        currentTextZoom = initialSettings.textZoom
        currentPrivacyShieldEnabled = initialSettings.privacyShield

        setupWindowInsets()
        setupSwipeRefresh()
        setPullToRefreshEnabled(initialSettings.pullToRefresh)
        setupBannersAndOverlay()
        setupBackNavigation()

        productivityController.attach()

        connectionWatchdog = ConnectionWatchdog(this) { state ->
            updateConnectionState(state)
        }

        updateUiState { it.copy(providerWarning = providerInfo.shouldWarn) }

        val created = attachNewWebView()
        if (!created) {
            showWebViewUnavailableOverlay()
            return
        }

        val restoredSafely = tryRestoreSafeWebViewState(savedInstanceState)
        if (restoredSafely) {
            startupNavigationCoordinator.planAndMark(
                restoredSafely = true,
                startupBookmarkUrl = null
            )
            return
        }

        // CR-01 #6 & CR-02: Resolve validated startup bookmark when enabled before dispatching
        // initial navigation, avoiding race conditions against HOME.
        if (initialSettings.restoreLastBookmark && !initialSettings.lastBookmarkId.isNullOrBlank()) {
            lifecycleScope.launch {
                val bookmarkUrl = productivityController.resolveStartupBookmarkUrl()
                if (!isFinishing && !isDestroyed) {
                    dispatchStartupNavigation(restoredSafely = false, startupBookmarkUrl = bookmarkUrl)
                }
            }
        } else {
            dispatchStartupNavigation(restoredSafely = false, startupBookmarkUrl = null)
        }
    }

    private fun applyStartupNightModeIfSafe(themeMode: ThemeMode) {
        val currentMode = AppCompatDelegate.getDefaultNightMode()
        if (themeMode == ThemeMode.SYSTEM && currentMode == AppCompatDelegate.MODE_NIGHT_UNSPECIFIED) {
            return
        }
        val targetNightMode = when (themeMode) {
            ThemeMode.SYSTEM -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
            ThemeMode.LIGHT -> AppCompatDelegate.MODE_NIGHT_NO
            ThemeMode.DARK -> AppCompatDelegate.MODE_NIGHT_YES
        }
        if (currentMode != targetNightMode) {
            AppCompatDelegate.setDefaultNightMode(targetNightMode)
        }
    }

    private fun applySettingsToActivity(settings: AppSettings) {
        currentTextZoom = settings.textZoom
        currentPrivacyShieldEnabled = settings.privacyShield
        setPullToRefreshEnabled(settings.pullToRefresh)
        remoteWebView?.applyTextZoom(settings.textZoom)
        // ADR-002 §1: Never silently recreate an active WebView session on mid-session theme change;
        // persisted theme preference takes effect cleanly on next app launch without dropping session.
        if (settings.themeMode != appliedStartupThemeMode) {
            appliedStartupThemeMode = settings.themeMode
        }
    }

    private fun tryRestoreSafeWebViewState(savedInstanceState: Bundle?): Boolean {
        val webView = remoteWebView ?: return false
        val hasSafeState = savedInstanceState?.getBoolean(KEY_HAS_SAFE_WEBVIEW_STATE, false) ?: false
        val savedWebBundle = savedInstanceState?.getBundle(KEY_WEBVIEW_STATE)
        if (!hasSafeState || savedWebBundle == null) {
            return false
        }

        val restoredHistory = try {
            webView.restoreState(savedWebBundle)
        } catch (_: RuntimeException) {
            null
        } ?: return false
        val restoredUrls = try {
            extractHistoryUrls(restoredHistory)
        } catch (_: RuntimeException) {
            emptyList<String?>()
        }
        if (!WebViewStateGuard.isHistorySafeToPersist(restoredUrls)) {
            webView.clearHistory()
            return false
        }
        return true
    }

    private fun dispatchStartupNavigation(restoredSafely: Boolean, startupBookmarkUrl: String?) {
        val plan = startupNavigationCoordinator.planAndMark(
            restoredSafely = restoredSafely,
            startupBookmarkUrl = startupBookmarkUrl
        ) ?: return

        if (plan.action == StartupNavigationAction.LOAD_URL && plan.targetUrl != null) {
            loadValidatedInternalUrl(plan.targetUrl)
        }
    }

    private fun setupWindowInsets() {
        ViewCompat.setOnApplyWindowInsetsListener(binding.rootContainer) { view, windowInsets ->
            val insets = windowInsets.getInsets(
                WindowInsetsCompat.Type.systemBars() or
                    WindowInsetsCompat.Type.displayCutout() or
                    WindowInsetsCompat.Type.ime()
            )
            val imeVisible = windowInsets.isVisible(WindowInsetsCompat.Type.ime())
            view.updatePadding(
                left = insets.left,
                top = insets.top,
                right = insets.right,
                bottom = insets.bottom
            )
            productivityController.applySafeInsets(
                left = 0,
                top = 0,
                right = 0,
                bottom = 0,
                imeVisible = imeVisible
            )
            windowInsets
        }
        ViewCompat.requestApplyInsets(binding.rootContainer)
    }

    private fun setupSwipeRefresh() {
        // AC-04 & R-03: Pull-to-refresh MUST default OFF to preserve internal SPA scrolling.
        binding.swipeRefreshLayout.isEnabled = false
        binding.swipeRefreshLayout.setColorSchemeColors(
            ContextCompat.getColor(this, R.color.agy_primary)
        )
        binding.swipeRefreshLayout.setOnChildScrollUpCallback { _, _ ->
            val webView = remoteWebView
            val canPull = pullToRefreshUserEnabled &&
                webView != null &&
                webView.canPullToRefresh() &&
                binding.errorContainer.visibility != View.VISIBLE &&
                customFullscreenView == null &&
                uiState.pageState != PageState.LOADING
            !canPull
        }
        binding.swipeRefreshLayout.setOnRefreshListener {
            binding.swipeRefreshLayout.isRefreshing = false
            reloadByUser()
        }
    }

    private fun setupBannersAndOverlay() {
        binding.btnUpdateWebView.setOnClickListener {
            openWebViewUpdateInPlayStore()
        }
        binding.btnDismissWebViewBanner.setOnClickListener {
            providerWarningDismissed = true
            refreshBannerPriority()
        }
        binding.btnAuthOpenBrowser.setOnClickListener {
            openRemoteInBrowser()
        }
        binding.btnAuthBannerDismiss.setOnClickListener {
            authBannerVisible = false
            refreshBannerPriority()
        }
        binding.btnErrorRetry.setOnClickListener {
            retryMainFrame()
        }
        binding.btnErrorOpenBrowser.setOnClickListener {
            openRemoteInBrowser()
        }
        binding.btnErrorUpdateWebView.setOnClickListener {
            openWebViewUpdateInPlayStore()
        }
    }

    /**
     * Registers AndroidX OnBackPressedDispatcher callback (API 21-35, ADR-002 §5, EC-06)
     * so open bottom sheets and Quick Control Bar dismiss before WebView history or exit.
     */
    private fun setupBackNavigation() {
        onBackPressedDispatcher.addCallback(
            this,
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    // 1. Native bottom sheets and expanded Quick Control Bar consume Back first (EC-06).
                    if (productivityController.handleBackPress()) {
                        resetExitTimer()
                        return
                    }

                    // 2. Active HTML5 custom fullscreen view exits next (ADR-002 §5.3).
                    if (customFullscreenView != null) {
                        exitCustomFullscreenView()
                        resetExitTimer()
                        return
                    }

                    // 3. WebView history back if target passes NavigationPolicy.
                    if (goBack()) {
                        resetExitTimer()
                        return
                    }

                    // 4. Double-back to exit within 2,000 ms (ADR-002 §5.5).
                    val now = SystemClock.elapsedRealtime()
                    if (now - lastBackPressElapsedMs <= DOUBLE_BACK_WINDOW_MS) {
                        finish()
                    } else {
                        lastBackPressElapsedMs = now
                        Toast.makeText(
                            this@MainActivity,
                            R.string.press_back_again_to_exit,
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }
            }
        )
    }

    private fun attachNewWebView(): Boolean {
        detachAndDestroyWebView()
        startupNavigationCoordinator.resetForNewWebViewInstance()
        return try {
            val webView = RemoteWebView(this).apply {
                layoutParams = FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
                applyTextZoom(currentTextZoom)
            }
            cookieCoordinator.configureForWebView(webView)

            val client = RemoteWebViewClient(createWebViewCallbacks())
            val chrome = RemoteChromeClient(this, fileChooserCoordinator, createChromeCallbacks())

            webView.webViewClient = client
            webView.webChromeClient = chrome
            webView.setDownloadListener { url, _, contentDisposition, mimeType, _ ->
                downloadCoordinator.handleDownload(
                    activity = this,
                    pageUrl = webView.url,
                    url = url,
                    contentDisposition = contentDisposition,
                    mimeType = mimeType,
                    onOpenInBrowserFallback = { openRemoteInBrowser() }
                )
            }

            binding.remoteContainer.removeAllViews()
            binding.remoteContainer.addView(webView)

            remoteWebView = webView
            remoteWebViewClient = client
            remoteChromeClient = chrome
            true
        } catch (_: Throwable) {
            remoteWebView = null
            remoteWebViewClient = null
            remoteChromeClient = null
            false
        }
    }

    private fun createWebViewCallbacks(): RemoteWebViewCallbacks {
        return object : RemoteWebViewCallbacks {
            override fun onPageStateChanged(
                pageState: PageState,
                url: String?,
                canGoBack: Boolean,
                canGoForward: Boolean,
                bookmarkableUrl: String?
            ) {
                if (pageState == PageState.READY) {
                    hideErrorOverlay()
                    binding.topProgress.visibility = View.GONE
                    binding.swipeRefreshLayout.isRefreshing = false
                } else if (pageState == PageState.LOADING) {
                    hideErrorOverlay()
                    binding.topProgress.visibility = View.VISIBLE
                } else if (pageState == PageState.MAIN_FRAME_ERROR) {
                    binding.topProgress.visibility = View.GONE
                    binding.swipeRefreshLayout.isRefreshing = false
                }

                updateUiState { current ->
                    current.copy(
                        pageState = pageState,
                        canGoBack = canGoBack,
                        canGoForward = canGoForward,
                        bookmarkableUrl = bookmarkableUrl
                    )
                }
            }

            override fun onMainFrameError(
                kind: MainFrameErrorKind,
                isAuthContext: Boolean,
                httpStatusCode: Int?
            ) {
                when (kind) {
                    MainFrameErrorKind.SSL_ERROR -> showErrorOverlay(
                        title = getString(R.string.error_ssl_title),
                        message = getString(R.string.error_ssl_message),
                        showUpdateWebView = false
                    )
                    MainFrameErrorKind.UNTRUSTED_ORIGIN -> showErrorOverlay(
                        title = getString(R.string.error_untrusted_origin_title),
                        message = getString(R.string.error_untrusted_origin_message),
                        showUpdateWebView = false
                    )
                    MainFrameErrorKind.NETWORK_OR_LOAD,
                    MainFrameErrorKind.HTTP_SERVER_ERROR -> showErrorOverlay(
                        title = getString(R.string.error_main_frame_title),
                        message = getString(R.string.error_main_frame_message),
                        showUpdateWebView = providerInfo.shouldWarn
                    )
                }
                if (isAuthContext) {
                    authBannerVisible = true
                    refreshBannerPriority()
                }
            }

            override fun onSubresourceErrorIgnored() {
                val bannerState = productivityController.onSubresourceError()
                connectionBannerActive = bannerState.bannerMode != ConnectivityBannerMode.HIDDEN
                refreshBannerPriority()
            }

            override fun onAuthFallbackSuggested(reason: String) {
                authBannerVisible = true
                refreshBannerPriority()
            }

            override fun onExternalNavigationRequested(
                url: String,
                kind: ExternalLinkKind,
                requireConfirmation: Boolean
            ) {
                if (requireConfirmation) {
                    confirmAndOpenExternalUrl(url, kind)
                } else {
                    openExternalUrl(url)
                }
            }

            override fun onNavigationBlocked(reason: String) {
                showTransientMessage(getString(R.string.navigation_blocked_message))
            }

            override fun onTrustedDocumentFinished(url: String) {
                cookieCoordinator.requestFlush(force = false)
            }

            override fun onRenderProcessGone(didCrash: Boolean): Boolean {
                // ADR-002 §6: Detach & destroy dead WebView, show native recovery UI (no auto loop).
                fileChooserCoordinator.cancelPending()
                remoteChromeClient?.dismissActiveJsDialog()
                exitCustomFullscreenView()
                detachAndDestroyWebView()

                updateUiState { current ->
                    current.copy(
                        pageState = PageState.RENDERER_LOST,
                        progress = 0,
                        canGoBack = false,
                        canGoForward = false,
                        bookmarkableUrl = null
                    )
                }
                showErrorOverlay(
                    title = getString(R.string.error_renderer_lost_title),
                    message = getString(R.string.error_renderer_lost_message),
                    showUpdateWebView = providerInfo.shouldWarn
                )
                return true
            }
        }
    }

    private fun createChromeCallbacks(): RemoteChromeCallbacks {
        return object : RemoteChromeCallbacks {
            override fun onProgressChanged(progress: Int) {
                val clamped = progress.coerceIn(0, 100)
                binding.topProgress.progress = clamped
                binding.topProgress.visibility =
                    if (clamped in 1..99 && uiState.pageState == PageState.LOADING) {
                        View.VISIBLE
                    } else {
                        View.GONE
                    }
                updateUiState { it.copy(progress = clamped) }
            }

            override fun onShowCustomFullscreenView(
                view: View,
                callback: WebChromeClient.CustomViewCallback
            ) {
                if (customFullscreenView != null) {
                    callback.onCustomViewHidden()
                    return
                }
                customFullscreenView = view
                customFullscreenCallback = callback
                binding.fullscreenCustomViewContainer.removeAllViews()
                binding.fullscreenCustomViewContainer.addView(
                    view,
                    FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                )
                binding.fullscreenCustomViewContainer.visibility = View.VISIBLE
            }

            override fun onHideCustomFullscreenView() {
                exitCustomFullscreenView()
            }

            override fun isActivityForeground(): Boolean = isActivityResumed

            override fun isPrivacyShieldEnabled(): Boolean = currentPrivacyShieldEnabled
        }
    }

    private fun exitCustomFullscreenView() {
        val callback = customFullscreenCallback
        customFullscreenView = null
        customFullscreenCallback = null
        binding.fullscreenCustomViewContainer.removeAllViews()
        binding.fullscreenCustomViewContainer.visibility = View.GONE
        try {
            callback?.onCustomViewHidden()
        } catch (_: Throwable) {
            // Safe guard if WebView already detached.
        }
    }

    private fun loadValidatedInternalUrl(url: String): Boolean {
        if (!NavigationPolicy.isInternalAllowed(url)) {
            showTransientMessage(getString(R.string.navigation_blocked_message))
            return false
        }
        val webView = remoteWebView
        if (webView == null) {
            val recreated = attachNewWebView()
            if (!recreated) {
                showWebViewUnavailableOverlay()
                return false
            }
        }
        hideErrorOverlay()
        resetExitTimer()
        remoteWebView?.loadUrl(url)
        return true
    }

    // --- RemoteActions Implementation (ARCHITECTURE.md §6) ---

    override fun goBack(): Boolean {
        val webView = remoteWebView ?: return false
        if (!webView.canGoBack()) return false
        val history = try {
            webView.copyBackForwardList()
        } catch (_: RuntimeException) {
            return false
        }
        val targetIndex = history.currentIndex - 1
        if (targetIndex < 0) return false
        val targetUrl = history.getItemAtIndex(targetIndex)?.url
        if (!NavigationPolicy.isInternalAllowed(targetUrl)) {
            return false
        }
        webView.goBack()
        resetExitTimer()
        return true
    }

    override fun goForward(): Boolean {
        val webView = remoteWebView ?: return false
        if (!webView.canGoForward()) return false
        val history = try {
            webView.copyBackForwardList()
        } catch (_: RuntimeException) {
            return false
        }
        val targetIndex = history.currentIndex + 1
        if (targetIndex >= history.size) return false
        val targetUrl = history.getItemAtIndex(targetIndex)?.url
        if (!NavigationPolicy.isInternalAllowed(targetUrl)) {
            return false
        }
        webView.goForward()
        resetExitTimer()
        return true
    }

    override fun reloadByUser() {
        val webView = remoteWebView
        if (webView == null) {
            retryMainFrame()
            return
        }
        val currentUrl = webView.url
        if (NavigationPolicy.isInternalAllowed(currentUrl)) {
            hideErrorOverlay()
            webView.reload()
        } else {
            openHome()
        }
    }

    override fun openHome() {
        authBannerVisible = false
        refreshBannerPriority()
        loadValidatedInternalUrl(NavigationPolicy.REMOTE_HOME_URL)
    }

    override fun openBookmark(url: String): Boolean {
        val canonical = NavigationPolicy.canonicalizeBookmarkUrl(url) ?: return false
        return loadValidatedInternalUrl(canonical)
    }

    override fun setTextZoom(percent: Int) {
        currentTextZoom = RemoteWebView.normalizeTextZoom(percent)
        remoteWebView?.applyTextZoom(currentTextZoom)
    }

    override fun retryMainFrame() {
        val safeTarget = remoteWebViewClient?.stateMachine?.lastSafeRemoteUrl
            ?.takeIf { NavigationPolicy.isSafeRemoteRetryUrl(it) }
            ?: NavigationPolicy.REMOTE_HOME_URL
        loadValidatedInternalUrl(safeTarget)
    }

    override fun clearCache() {
        // ADR-005 §6: Clear Cache preserves WebView cookies, login session, snippets, and bookmarks.
        // UX feedback is owned by SettingsBottomSheet to avoid duplicate Snackbar messages.
        remoteWebView?.clearCache(true)
    }

    override fun resetSession() {
        // CR-04: Granular WebView/cookie reset only. This is NOT a full application data wipe.
        val generation = sessionResetCoordinator.beginReset() ?: return

        fileChooserCoordinator.cancelPending()
        remoteChromeClient?.dismissActiveJsDialog()
        exitCustomFullscreenView()
        cookieCoordinator.stopPeriodicFlush()

        // Granular async reset: wait for CookieManager callback + flush before reporting completion.
        remoteWebView?.apply {
            stopLoading()
            clearCache(true)
            clearHistory()
            clearFormData()
        }
        val webStorageCleared = try {
            WebStorage.getInstance().deleteAllData()
            true
        } catch (_: RuntimeException) {
            false
        }

        cookieCoordinator.clearAllCookies { cookieResult ->
            val alive = !isFinishing && !isDestroyed
            var recreated = false
            if (alive && webStorageCleared && cookieResult !is CookieClearResult.Failed) {
                detachAndDestroyWebView()
                authBannerVisible = false
                recreated = attachNewWebView()
            }

            val finalOutcome = sessionResetCoordinator.completeGranularReset(
                generation = generation,
                activityAlive = alive,
                cookieResult = cookieResult,
                webViewRecreated = recreated,
                webStorageCleared = webStorageCleared
            )

            when (finalOutcome) {
                ResetFinalOutcome.GRANULAR_COMPLETED -> {
                    if (isActivityResumed) {
                        cookieCoordinator.startPeriodicFlush()
                    }
                    refreshBannerPriority()
                    dispatchStartupNavigation(restoredSafely = false, startupBookmarkUrl = null)
                    showTransientMessage(getString(R.string.session_reset_complete_message))
                }
                ResetFinalOutcome.FAILED -> {
                    if (isActivityResumed) {
                        cookieCoordinator.startPeriodicFlush()
                    }
                    if (!recreated && remoteWebView == null) {
                        showWebViewUnavailableOverlay()
                    }
                    showTransientMessage(getString(R.string.session_reset_failed_message))
                }
                ResetFinalOutcome.SYSTEM_APP_DATA_CLEARED,
                ResetFinalOutcome.IGNORED_ALREADY_IN_PROGRESS,
                ResetFinalOutcome.IGNORED_ACTIVITY_GONE -> Unit
            }
        }
    }

    override fun openRemoteInBrowser(): Boolean {
        // ADR-003 Decision 3: Always open fixed public home URL, never reconstructed OAuth URLs.
        return openExternalUrl(NavigationPolicy.REMOTE_HOME_URL)
    }

    override fun resetAllApplicationData(): Boolean {
        // CR-04 & ADR-005 §6: Single-flight full reset via production coordinator.
        // Do NOT touch repository, settings, Privacy Shield, cookies, or WebView before OS accepts.
        // UX failure notification is owned by ProductivityController to prevent duplicate Snackbars.
        val outcome = sessionResetCoordinator.executeSystemReset {
            val activityManager = getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            activityManager?.clearApplicationUserData() ?: false
        }
        return outcome == ResetFinalOutcome.SYSTEM_APP_DATA_CLEARED
    }

    private fun buildDiagnosticsInfo(): DiagnosticsInfo {
        return DiagnosticsInfo(
            appVersionName = BuildConfig.VERSION_NAME,
            androidApiLevel = Build.VERSION.SDK_INT,
            webViewPackageName = providerInfo.packageName,
            webViewVersionName = providerInfo.versionName,
            isWebViewOutdated = providerInfo.shouldWarn
        )
    }

    private fun updateConnectionState(state: ConnectionState) {
        updateUiState { it.copy(connection = state) }
    }

    private fun setPullToRefreshEnabled(enabled: Boolean) {
        pullToRefreshUserEnabled = enabled
        binding.swipeRefreshLayout.isEnabled = enabled
    }

    // --- Activity Lifecycle (ADR-002 §1 & §4, CR-01, CR-02, CR-06) ---

    override fun onStart() {
        super.onStart()
        connectionWatchdog.start()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        // ADR-002 §1: Never call recreate(), reload(), loadUrl(), or replace WebView here.
        productivityController.onConfigurationChanged()
        ViewCompat.requestApplyInsets(binding.rootContainer)
    }

    override fun onResume() {
        super.onResume()
        isActivityResumed = true
        productivityController.onResume()
        remoteWebView?.onResume()
        cookieCoordinator.startPeriodicFlush()
    }

    override fun onPause() {
        isActivityResumed = false
        resetExitTimer()
        remoteWebView?.onPause()
        cookieCoordinator.flushNowAsync()
        super.onPause()
    }

    override fun onStop() {
        connectionWatchdog.stop()
        cookieCoordinator.stopPeriodicFlush()
        cookieCoordinator.flushNowAsync()
        super.onStop()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        // CR-02 & CR-06: Never persist initialNavigationDispatched across Activity recreation;
        // persist WebView state ONLY when EVERY history entry is safe and bundle size is bounded.
        val webView = remoteWebView
        if (webView != null) {
            val historyUrls = try {
                extractHistoryUrls(webView.copyBackForwardList())
            } catch (_: RuntimeException) {
                emptyList<String?>()
            }
            if (WebViewStateGuard.isHistorySafeToPersist(historyUrls)) {
                val webBundle = Bundle()
                val saved = try {
                    webView.saveState(webBundle)
                } catch (_: RuntimeException) {
                    null
                }
                if (saved != null) {
                    val bundleBytes = measureBundleBytes(webBundle)
                    if (WebViewStateGuard.isBundleSizeSafe(bundleBytes)) {
                        outState.putBundle(KEY_WEBVIEW_STATE, webBundle)
                        outState.putBoolean(KEY_HAS_SAFE_WEBVIEW_STATE, true)
                        return
                    }
                }
            }
        }
        outState.putBoolean(KEY_HAS_SAFE_WEBVIEW_STATE, false)
    }

    override fun onDestroy() {
        sessionResetCoordinator.cancelOnDestroy()
        connectionWatchdog.stop()
        productivityController.detach()
        fileChooserCoordinator.cancelPending()
        remoteChromeClient?.dismissActiveJsDialog()
        exitCustomFullscreenView()
        cookieCoordinator.shutdown()
        detachAndDestroyWebView()
        super.onDestroy()
    }

    // --- Internal Helpers ---

    private fun extractHistoryUrls(history: WebBackForwardList?): List<String?> {
        if (history == null || history.size <= 0) return emptyList()
        val urls = ArrayList<String?>(history.size)
        for (index in 0 until history.size) {
            urls.add(history.getItemAtIndex(index)?.url)
        }
        return urls
    }

    private fun measureBundleBytes(bundle: Bundle): Int {
        val parcel = Parcel.obtain()
        return try {
            parcel.writeBundle(bundle)
            parcel.dataSize()
        } catch (_: Throwable) {
            Int.MAX_VALUE
        } finally {
            parcel.recycle()
        }
    }

    private fun detachAndDestroyWebView() {
        val webView = remoteWebView ?: return
        remoteWebView = null
        remoteWebViewClient = null
        remoteChromeClient = null
        try {
            webView.stopLoading()
            webView.setDownloadListener(null)
            webView.webChromeClient = null
            webView.webViewClient = android.webkit.WebViewClient()
            (webView.parent as? ViewGroup)?.removeView(webView)
            webView.removeAllViews()
            webView.destroy()
        } catch (_: Throwable) {
            // Best-effort cleanup on older Lollipop WebView providers.
        }
    }

    private fun confirmAndOpenExternalUrl(url: String, kind: ExternalLinkKind) {
        if (isFinishing || isDestroyed) return
        val originLabel = NavigationPolicy.extractSafeOriginForDisplay(url)
        val messageRes = if (kind == ExternalLinkKind.HTTP_REQUIRES_CONFIRMATION) {
            R.string.external_http_confirm_message
        } else {
            R.string.external_link_confirm_message
        }
        val dialog = AlertDialog.Builder(this)
            .setTitle(R.string.external_link_confirm_title)
            .setMessage(getString(messageRes, originLabel))
            .setPositiveButton(R.string.action_open) { _, _ ->
                openExternalUrl(url)
            }
            .setNegativeButton(R.string.action_cancel, null)
            .create()
        WindowPolicy.applyPrivacyShield(dialog.window, currentPrivacyShieldEnabled)
        dialog.show()
    }

    private fun openExternalUrl(url: String): Boolean {
        val uri = try {
            Uri.parse(url)
        } catch (_: Throwable) {
            return false
        }
        val scheme = uri.scheme?.lowercase(Locale.ROOT)
        if (scheme != "https" && scheme != "http") {
            showTransientMessage(getString(R.string.navigation_blocked_message))
            return false
        }
        return try {
            val customTabsIntent = CustomTabsIntent.Builder()
                .setShowTitle(true)
                .build()
            customTabsIntent.launchUrl(this, uri)
            true
        } catch (_: Throwable) {
            try {
                val fallbackIntent = Intent(Intent.ACTION_VIEW, uri).apply {
                    addCategory(Intent.CATEGORY_BROWSABLE)
                }
                startActivity(fallbackIntent)
                true
            } catch (_: ActivityNotFoundException) {
                showTransientMessage(getString(R.string.external_browser_unavailable))
                false
            } catch (_: Throwable) {
                showTransientMessage(getString(R.string.external_browser_unavailable))
                false
            }
        }
    }

    private fun openWebViewUpdateInPlayStore() {
        val marketIntent = Intent(
            Intent.ACTION_VIEW,
            Uri.parse("market://details?id=${WebViewVersionGuard.PLAY_STORE_WEBVIEW_PACKAGE}")
        )
        try {
            startActivity(marketIntent)
        } catch (_: Throwable) {
            openExternalUrl(PLAY_STORE_WEBVIEW_URI)
        }
    }

    private fun showWebViewUnavailableOverlay() {
        updateUiState {
            it.copy(
                pageState = PageState.MAIN_FRAME_ERROR,
                progress = 0,
                canGoBack = false,
                canGoForward = false,
                bookmarkableUrl = null,
                providerWarning = true
            )
        }
        showErrorOverlay(
            title = getString(R.string.error_webview_unavailable_title),
            message = getString(R.string.error_webview_unavailable_message),
            showUpdateWebView = true
        )
    }

    private fun showErrorOverlay(
        title: String,
        message: String,
        showUpdateWebView: Boolean
    ) {
        binding.errorTitle.text = title
        binding.errorMessage.text = message
        binding.btnErrorUpdateWebView.visibility =
            if (showUpdateWebView) View.VISIBLE else View.GONE
        binding.errorContainer.visibility = View.VISIBLE
    }

    private fun hideErrorOverlay() {
        binding.errorContainer.visibility = View.GONE
    }

    private fun refreshBannerPriority() {
        val activeBanner = BannerPriorityResolver.resolve(
            connectionBannerActive = connectionBannerActive,
            authFallbackVisible = authBannerVisible,
            providerWarningEligible = providerInfo.shouldWarn,
            providerWarningDismissed = providerWarningDismissed
        )
        binding.authFallbackBanner.visibility =
            if (activeBanner == ActiveTopBanner.AUTH_FALLBACK) View.VISIBLE else View.GONE
        binding.providerWarningBanner.visibility =
            if (activeBanner == ActiveTopBanner.PROVIDER_WARNING) View.VISIBLE else View.GONE
    }

    private fun resetExitTimer() {
        lastBackPressElapsedMs = 0L
    }

    private fun showTransientMessage(message: String) {
        if (isFinishing || isDestroyed) return
        Snackbar.make(binding.rootContainer, message, Snackbar.LENGTH_SHORT).show()
    }

    private fun updateUiState(transform: (RemoteUiState) -> RemoteUiState) {
        val next = transform(uiState)
        if (next == uiState) return
        uiState = next
        val bannerState = productivityController.renderUiState(next)
        connectionBannerActive = bannerState.bannerMode != ConnectivityBannerMode.HIDDEN
        refreshBannerPriority()
    }
}
