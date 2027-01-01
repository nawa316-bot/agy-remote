package com.agy.remote.ui

import android.view.ViewGroup
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.agy.remote.R
import com.agy.remote.connectivity.ConnectivityBannerState
import com.agy.remote.connectivity.ConnectivityStateReducer
import com.agy.remote.contract.ConnectionState
import com.agy.remote.contract.PageState
import com.agy.remote.contract.RemoteActions
import com.agy.remote.contract.RemoteUiState
import com.agy.remote.data.BookmarkUrlValidator
import com.agy.remote.data.DefaultLocalStateRepository
import com.agy.remote.data.LocalStateRepository
import com.agy.remote.model.AppSettings
import com.agy.remote.model.Bookmark
import com.agy.remote.model.DiagnosticsInfo
import com.agy.remote.model.Snippet
import com.agy.remote.model.StorageHealth
import com.agy.remote.model.StoreResult
import com.agy.remote.ui.sheets.PromptSnippetsBottomSheet
import com.agy.remote.ui.sheets.SessionBookmarksBottomSheet
import com.agy.remote.ui.sheets.SettingsBottomSheet
import com.agy.remote.ui.sheets.SheetHostCallback
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.google.android.material.snackbar.Snackbar
import kotlinx.coroutines.launch

/**
 * Top-level native productivity coordinator owned by Mobile-2 for integration into MainActivity.
 *
 * Boundary guarantees (ARCHITECTURE.md §6, ADR-005):
 * - Receives [RemoteActions] and immutable [RemoteUiState] only.
 * - Never accesses WebView, WebViewClient, CookieManager, or page DOM directly.
 * - Manages Quick Control Pill/Bar, Connection Banner reducer, WindowPolicy, and Modal BottomSheets.
 */
class ProductivityController(
    private val activity: AppCompatActivity,
    private val remoteActions: RemoteActions,
    private val repository: LocalStateRepository,
    private val quickControlHost: ViewGroup,
    private val connectionBannerHost: ViewGroup,
    private val diagnosticsProvider: () -> DiagnosticsInfo,
    private val onSettingsApplied: (AppSettings) -> Unit = {}
) : SheetHostCallback {

    private val windowPolicy = WindowPolicy(activity.window)
    private val connectivityReducer = ConnectivityStateReducer()

    private var quickControlController: QuickControlController? = null
    private var connectionBannerController: ConnectionBannerController? = null

    private var currentSettingsState: AppSettings = AppSettings()
    private var currentUiState: RemoteUiState = RemoteUiState(
        pageState = PageState.INITIAL,
        connection = ConnectionState.UNKNOWN,
        progress = 0,
        canGoBack = false,
        canGoForward = false,
        bookmarkableUrl = null,
        providerWarning = false
    )

    /**
     * Synchronously reads lightweight startup flags and applies Privacy Shield (FLAG_SECURE)
     * and Keep Screen On (FLAG_KEEP_SCREEN_ON) BEFORE sensitive WebView content becomes visible
     * (ADR-002 §2, ADR-005 §2 & §4).
     */
    fun applyInitialWindowPolicySync(): AppSettings {
        val snapshot = if (repository is DefaultLocalStateRepository) {
            repository.loadStartupWindowSnapshotSync()
        } else {
            AppSettings()
        }
        currentSettingsState = snapshot
        windowPolicy.applyFromSettings(snapshot)
        return snapshot
    }

    /**
     * Inflates native productivity views into host containers and loads full settings asynchronously.
     */
    fun attach() {
        quickControlController = QuickControlController(
            host = quickControlHost,
            listener = object : QuickControlController.Listener {
                override fun onNavigateBack() {
                    remoteActions.goBack()
                }

                override fun onNavigateForward() {
                    remoteActions.goForward()
                }

                override fun onReload() {
                    remoteActions.reloadByUser()
                }

                override fun onOpenHome() {
                    remoteActions.openHome()
                }

                override fun onOpenSnippets() {
                    openSnippetsSheet()
                }

                override fun onOpenBookmarks() {
                    openBookmarksSheet()
                }

                override fun onToggleKeepScreenOn() {
                    val nextValue = !currentSettingsState.keepScreenOn
                    onUpdateSettings(
                        transform = { it.copy(keepScreenOn = nextValue) },
                        feedbackMessage = activity.getString(
                            if (nextValue) {
                                R.string.productivity_keep_screen_on_enabled
                            } else {
                                R.string.productivity_keep_screen_on_disabled
                            }
                        )
                    )
                }

                override fun onToggleFullscreen() {
                    val nextValue = !currentSettingsState.immersiveMode
                    onUpdateSettings(
                        transform = { it.copy(immersiveMode = nextValue) },
                        feedbackMessage = activity.getString(
                            if (nextValue) {
                                R.string.productivity_fullscreen_enabled
                            } else {
                                R.string.productivity_fullscreen_disabled
                            }
                        )
                    )
                }

                override fun onOpenSettings() {
                    openSettingsSheet()
                }

                override fun onPillStatePersisted(
                    collapsed: Boolean,
                    xFraction: Float,
                    yFraction: Float
                ) {
                    val updated = currentSettingsState.copy(
                        quickPillCollapsed = collapsed,
                        quickPillXFraction = xFraction,
                        quickPillYFraction = yFraction
                    )
                    currentSettingsState = updated
                    activity.lifecycleScope.launch {
                        repository.saveSettings(updated)
                    }
                }
            }
        )

        connectionBannerController = ConnectionBannerController(
            host = connectionBannerHost,
            onActionClicked = {
                connectivityReducer.onManualReconnectTriggered()
                connectionBannerController?.render(connectivityReducer.currentState)
                when (currentUiState.pageState) {
                    PageState.MAIN_FRAME_ERROR,
                    PageState.RENDERER_LOST -> remoteActions.retryMainFrame()
                    else -> remoteActions.reloadByUser()
                }
            },
            onDismissClicked = {
                connectivityReducer.dismissReconnectedBanner()
            }
        )

        activity.lifecycleScope.launch {
            val loaded = repository.loadSettings()
            currentSettingsState = loaded
            windowPolicy.applyFromSettings(loaded)
            remoteActions.setTextZoom(loaded.textZoom)
            quickControlController?.applySettings(loaded)
            onSettingsApplied(loaded)
        }
    }

    /**
     * Resolves optional startup bookmark URL if `restoreLastBookmark` is enabled and valid.
     */
    suspend fun resolveStartupBookmarkUrl(): String? {
        return if (repository is DefaultLocalStateRepository) {
            repository.resolveStartupBookmarkUrl()
        } else {
            null
        }
    }

    fun renderUiState(state: RemoteUiState): ConnectivityBannerState {
        currentUiState = state
        val bannerState = connectivityReducer.reduce(
            pageState = state.pageState,
            connection = state.connection
        )
        connectionBannerController?.render(bannerState)
        quickControlController?.render(state, currentSettingsState)

        val bookmarksSheet = activity.supportFragmentManager
            .findFragmentByTag(SessionBookmarksBottomSheet.TAG) as? SessionBookmarksBottomSheet
        bookmarksSheet?.refreshCurrentUrlState()

        return bannerState
    }

    fun onSubresourceError(): ConnectivityBannerState {
        val state = connectivityReducer.onSubresourceError(currentUiState.pageState)
        connectionBannerController?.render(state)
        return state
    }

    fun applySafeInsets(
        left: Int,
        top: Int,
        right: Int,
        bottom: Int,
        imeVisible: Boolean
    ) {
        quickControlController?.applySafeInsets(left, top, right, bottom, imeVisible)
    }

    /**
     * Safely dismisses active modal bottom sheets, reapplies window policy, and recalculates
     * clamped Quick Pill position without reloading WebView (ADR-002 §1, EC-06).
     */
    fun onConfigurationChanged() {
        dismissActiveSheetIfAny()
        windowPolicy.reapplyCurrent()
        quickControlController?.onConfigurationChanged()
    }

    fun onResume() {
        windowPolicy.reapplyCurrent()
    }

    /**
     * Back press consumption priority (ADR-002 §5, EC-06):
     * 1. Dismiss open BottomSheet if any.
     * 2. Collapse expanded Quick Control Bar to Pill if open.
     * 3. Return false so MainActivity continues with fullscreen / WebView history / double-back exit.
     */
    fun handleBackPress(): Boolean {
        if (dismissActiveSheetIfAny()) return true
        if (quickControlController?.collapseIfExpanded() == true) return true
        return false
    }

    fun detach() {
        quickControlController?.detach()
        quickControlController = null
        connectionBannerController?.detach()
        connectionBannerController = null
    }

    // --- SheetHostCallback ---

    override fun currentSettings(): AppSettings = currentSettingsState

    override fun currentBookmarkableUrl(): String? = currentUiState.bookmarkableUrl

    override fun currentDiagnostics(): DiagnosticsInfo = diagnosticsProvider()

    override fun currentStorageHealth(): StorageHealth {
        return if (repository is DefaultLocalStateRepository) {
            repository.storageHealth()
        } else {
            StorageHealth()
        }
    }

    override suspend fun loadCustomSnippets(): List<Snippet> = repository.listSnippets()

    override suspend fun saveCustomSnippet(snippet: Snippet): StoreResult =
        repository.saveSnippet(snippet)

    override suspend fun deleteCustomSnippet(id: String): StoreResult =
        repository.deleteSnippet(id)

    override fun onSnippetCopiedFeedback(message: String) {
        showFeedback(message)
    }

    override suspend fun loadBookmarks(): List<Bookmark> = repository.listBookmarks()

    override suspend fun saveBookmark(bookmark: Bookmark): StoreResult =
        repository.saveBookmark(bookmark)

    override suspend fun deleteBookmark(id: String): StoreResult =
        repository.deleteBookmark(id)

    override fun onOpenBookmarkRequested(bookmark: Bookmark): Boolean {
        val validated = BookmarkUrlValidator.validate(bookmark.url)
        if (validated !is BookmarkUrlValidator.Result.Valid) return false

        val opened = remoteActions.openBookmark(validated.canonicalUrl)
        if (opened) {
            onUpdateSettings(transform = { it.copy(lastBookmarkId = bookmark.id) })
        }
        return opened
    }

    override fun onUpdateSettings(
        transform: (AppSettings) -> AppSettings,
        feedbackMessage: String?
    ) {
        val previous = currentSettingsState
        val updated = transform(previous)
        currentSettingsState = updated

        windowPolicy.applyFromSettings(updated)
        if (updated.textZoom != previous.textZoom) {
            remoteActions.setTextZoom(updated.textZoom)
        }
        quickControlController?.render(currentUiState, updated)
        onSettingsApplied(updated)

        activity.lifecycleScope.launch {
            val result = repository.saveSettings(updated)
            if (result is StoreResult.PersistenceFailure) {
                showFeedback(result.reason)
            } else if (!feedbackMessage.isNullOrBlank()) {
                showFeedback(feedbackMessage)
            }
        }
    }

    override fun onOpenRemoteInBrowser(): Boolean = remoteActions.openRemoteInBrowser()

    override fun onClearCacheRequested() {
        remoteActions.clearCache()
    }

    override fun onResetAllDataRequested() {
        // CR-04 & ADR-005 §6: Full reset is delegated exclusively to the explicit Activity
        // implementation and returns the real OS outcome. When the OS accepts the wipe, the
        // system clears app data and stops the process: we must NOT clear the repository,
        // disable Privacy Shield, recreate WebView, or claim completion here (cookie success is
        // not proof that the Chromium profile was wiped). When denied, preserve all local data.
        val accepted = remoteActions.resetAllApplicationData()
        if (!accepted) {
            showFeedback(activity.getString(R.string.productivity_settings_reset_failed))
        }
    }

    private fun openSnippetsSheet() {
        if (activity.supportFragmentManager.isStateSaved) return
        dismissActiveSheetIfAny()
        val sheet = PromptSnippetsBottomSheet().apply { bindHost(this@ProductivityController) }
        sheet.show(activity.supportFragmentManager, PromptSnippetsBottomSheet.TAG)
    }

    private fun openBookmarksSheet() {
        if (activity.supportFragmentManager.isStateSaved) return
        dismissActiveSheetIfAny()
        val sheet = SessionBookmarksBottomSheet().apply { bindHost(this@ProductivityController) }
        sheet.show(activity.supportFragmentManager, SessionBookmarksBottomSheet.TAG)
    }

    private fun openSettingsSheet() {
        if (activity.supportFragmentManager.isStateSaved) return
        dismissActiveSheetIfAny()
        val sheet = SettingsBottomSheet().apply { bindHost(this@ProductivityController) }
        sheet.show(activity.supportFragmentManager, SettingsBottomSheet.TAG)
    }

    private fun dismissActiveSheetIfAny(): Boolean {
        val fm = activity.supportFragmentManager
        val tags = listOf(
            PromptSnippetsBottomSheet.TAG,
            SessionBookmarksBottomSheet.TAG,
            SettingsBottomSheet.TAG
        )
        var dismissed = false
        for (tag in tags) {
            val fragment = fm.findFragmentByTag(tag) as? BottomSheetDialogFragment
            if (fragment != null && fragment.isAdded) {
                fragment.dismissAllowingStateLoss()
                dismissed = true
            }
        }
        return dismissed
    }

    private fun showFeedback(message: String) {
        try {
            Snackbar.make(quickControlHost, message, Snackbar.LENGTH_SHORT).show()
        } catch (_: RuntimeException) {
            Toast.makeText(activity, message, Toast.LENGTH_SHORT).show()
        }
    }
}
