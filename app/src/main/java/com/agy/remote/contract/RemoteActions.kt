package com.agy.remote.contract

interface RemoteActions {
    fun goBack(): Boolean
    fun goForward(): Boolean
    fun reloadByUser()
    fun openHome()
    fun openBookmark(url: String): Boolean
    fun setTextZoom(percent: Int)
    fun retryMainFrame()
    fun clearCache()

    /**
     * Granular session reset (separate operation from full application data wipe).
     * Must never be reported as equivalent to a full OS data reset.
     */
    fun resetSession()

    /**
     * Requests full application data reset (ADR-005 §6, CR-04).
     * Implementations MUST NOT have side effects before the OS accepts the wipe.
     * Returns true only when the OS accepted `clearApplicationUserData()`; otherwise
     * callers must show a failure and preserve local data and Privacy Shield.
     */
    fun resetAllApplicationData(): Boolean

    fun openRemoteInBrowser(): Boolean
}
