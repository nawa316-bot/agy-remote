package com.agy.remote.contract

enum class ConnectionState {
    UNKNOWN,
    ONLINE,
    OFFLINE
}

enum class PageState {
    INITIAL,
    LOADING,
    READY,
    MAIN_FRAME_ERROR,
    RENDERER_LOST
}

data class RemoteUiState(
    val pageState: PageState = PageState.INITIAL,
    val connection: ConnectionState = ConnectionState.UNKNOWN,
    val progress: Int = 0,
    val canGoBack: Boolean = false,
    val canGoForward: Boolean = false,
    val bookmarkableUrl: String? = null,
    val providerWarning: Boolean = false
)
