package com.agy.remote.ui.sheets

import com.agy.remote.model.AppSettings
import com.agy.remote.model.Bookmark
import com.agy.remote.model.DiagnosticsInfo
import com.agy.remote.model.Snippet
import com.agy.remote.model.StorageHealth
import com.agy.remote.model.StoreResult

/**
 * Callback bridge between Productivity BottomSheets and [com.agy.remote.ui.ProductivityController].
 * Keeps BottomSheets completely decoupled from WebView, CookieManager, and MainActivity internals.
 */
interface SheetHostCallback {
    fun currentSettings(): AppSettings
    fun currentBookmarkableUrl(): String?
    fun currentDiagnostics(): DiagnosticsInfo
    fun currentStorageHealth(): StorageHealth

    // Snippets
    suspend fun loadCustomSnippets(): List<Snippet>
    suspend fun saveCustomSnippet(snippet: Snippet): StoreResult
    suspend fun deleteCustomSnippet(id: String): StoreResult
    fun onSnippetCopiedFeedback(message: String)

    // Bookmarks
    suspend fun loadBookmarks(): List<Bookmark>
    suspend fun saveBookmark(bookmark: Bookmark): StoreResult
    suspend fun deleteBookmark(id: String): StoreResult
    fun onOpenBookmarkRequested(bookmark: Bookmark): Boolean

    // Settings
    fun onUpdateSettings(transform: (AppSettings) -> AppSettings, feedbackMessage: String? = null)
    fun onOpenRemoteInBrowser(): Boolean
    fun onClearCacheRequested()
    fun onResetAllDataRequested()
}
