package com.agy.remote.connectivity

import com.agy.remote.contract.ConnectionState
import com.agy.remote.contract.PageState

/**
 * Pure-Kotlin connectivity state evaluator, debounce coordinator, and banner reducer
 * per ADR-005 §5 (zero Android/AndroidX imports for direct JVM unit testing).
 */
object NetworkSnapshotEvaluator {

    const val API_MARSHMALLOW = 23

    /**
     * Evaluates active network state across Android API 21-35:
     * - API 23-35: requires INTERNET + VALIDATED for ONLINE; INTERNET without VALIDATED -> UNKNOWN (limited).
     * - API 21-22: uses legacy active network connectivity as an estimate.
     */
    fun evaluate(
        sdkInt: Int,
        hasActiveNetwork: Boolean,
        hasInternetCapability: Boolean,
        isValidated: Boolean,
        legacyConnected: Boolean
    ): ConnectionState {
        return if (sdkInt >= API_MARSHMALLOW) {
            when {
                !hasActiveNetwork || !hasInternetCapability -> ConnectionState.OFFLINE
                isValidated -> ConnectionState.ONLINE
                else -> ConnectionState.UNKNOWN
            }
        } else {
            if (legacyConnected) ConnectionState.ONLINE else ConnectionState.OFFLINE
        }
    }
}

enum class ConnectivityBannerMode {
    HIDDEN,
    OFFLINE,
    RECONNECTED,
    LIMITED
}

/**
 * Immutable UI state emitted by [ConnectivityStateReducer].
 * Note: [autoReloadTriggered] is permanently false in v1 (1-tap reconnect policy per ADR-005 §5).
 */
data class ConnectivityBannerState(
    val bannerMode: ConnectivityBannerMode = ConnectivityBannerMode.HIDDEN,
    val showNativeErrorOverlay: Boolean = false,
    val preserveActiveDocument: Boolean = true,
    val allowManualReconnect: Boolean = false,
    val autoReloadTriggered: Boolean = false
)

/**
 * Pure-Kotlin reducer implementing the ADR-005 §5 page/network state matrix.
 */
class ConnectivityStateReducer {

    private var wasOffline: Boolean = false
    private var reconnectedDismissed: Boolean = false
    private var lastState: ConnectivityBannerState = ConnectivityBannerState()

    val currentState: ConnectivityBannerState
        get() = lastState

    fun reduce(
        pageState: PageState,
        connection: ConnectionState
    ): ConnectivityBannerState {
        when (connection) {
            ConnectionState.OFFLINE -> {
                wasOffline = true
                reconnectedDismissed = false
            }
            ConnectionState.ONLINE -> {
                // Keep wasOffline true until dismissed or explicitly acknowledged
            }
            ConnectionState.UNKNOWN -> {
                // Limited/unvalidated network; do not clear wasOffline prematurely
            }
        }

        val next = when (pageState) {
            PageState.MAIN_FRAME_ERROR,
            PageState.RENDERER_LOST -> ConnectivityBannerState(
                bannerMode = if (connection == ConnectionState.OFFLINE) {
                    ConnectivityBannerMode.OFFLINE
                } else {
                    ConnectivityBannerMode.HIDDEN
                },
                showNativeErrorOverlay = true,
                preserveActiveDocument = false,
                allowManualReconnect = true,
                autoReloadTriggered = false
            )

            PageState.READY -> when (connection) {
                ConnectionState.OFFLINE -> ConnectivityBannerState(
                    bannerMode = ConnectivityBannerMode.OFFLINE,
                    showNativeErrorOverlay = false,
                    preserveActiveDocument = true,
                    allowManualReconnect = true,
                    autoReloadTriggered = false
                )
                ConnectionState.ONLINE -> {
                    val showReconnect = wasOffline && !reconnectedDismissed
                    ConnectivityBannerState(
                        bannerMode = if (showReconnect) {
                            ConnectivityBannerMode.RECONNECTED
                        } else {
                            ConnectivityBannerMode.HIDDEN
                        },
                        showNativeErrorOverlay = false,
                        preserveActiveDocument = true,
                        allowManualReconnect = showReconnect,
                        autoReloadTriggered = false
                    )
                }
                ConnectionState.UNKNOWN -> ConnectivityBannerState(
                    bannerMode = ConnectivityBannerMode.LIMITED,
                    showNativeErrorOverlay = false,
                    preserveActiveDocument = true,
                    allowManualReconnect = true,
                    autoReloadTriggered = false
                )
            }

            PageState.LOADING,
            PageState.INITIAL -> when (connection) {
                ConnectionState.OFFLINE -> ConnectivityBannerState(
                    bannerMode = ConnectivityBannerMode.OFFLINE,
                    showNativeErrorOverlay = false,
                    preserveActiveDocument = true,
                    allowManualReconnect = true,
                    autoReloadTriggered = false
                )
                ConnectionState.UNKNOWN -> ConnectivityBannerState(
                    bannerMode = ConnectivityBannerMode.LIMITED,
                    showNativeErrorOverlay = false,
                    preserveActiveDocument = true,
                    allowManualReconnect = false,
                    autoReloadTriggered = false
                )
                ConnectionState.ONLINE -> ConnectivityBannerState(
                    bannerMode = ConnectivityBannerMode.HIDDEN,
                    showNativeErrorOverlay = false,
                    preserveActiveDocument = true,
                    allowManualReconnect = false,
                    autoReloadTriggered = false
                )
            }
        }

        lastState = next
        return next
    }

    /**
     * Subresource errors MUST NOT replace a READY document or trigger native error overlay (EC-02, ADR-005 §5).
     */
    fun onSubresourceError(currentPageState: PageState): ConnectivityBannerState {
        if (currentPageState == PageState.READY) {
            lastState = lastState.copy(
                showNativeErrorOverlay = false,
                preserveActiveDocument = true,
                autoReloadTriggered = false
            )
        }
        return lastState
    }

    fun dismissReconnectedBanner(): ConnectivityBannerState {
        reconnectedDismissed = true
        wasOffline = false
        if (lastState.bannerMode == ConnectivityBannerMode.RECONNECTED) {
            lastState = lastState.copy(
                bannerMode = ConnectivityBannerMode.HIDDEN,
                allowManualReconnect = false
            )
        }
        return lastState
    }

    fun onManualReconnectTriggered(): ConnectivityBannerState {
        wasOffline = false
        reconnectedDismissed = true
        if (lastState.bannerMode == ConnectivityBannerMode.RECONNECTED) {
            lastState = lastState.copy(
                bannerMode = ConnectivityBannerMode.HIDDEN,
                allowManualReconnect = false
            )
        }
        return lastState
    }
}

/**
 * Pure-Kotlin debouncer and registration-generation guard for [ConnectionWatchdog] (ADR-005 §5).
 */
class WatchdogDebounceController(
    private val debounceMs: Long = DEFAULT_DEBOUNCE_MS,
    private val scheduleDelayed: (delayMs: Long, action: () -> Unit) -> CancellableTask,
    private val onStateChanged: (ConnectionState) -> Unit
) {
    interface CancellableTask {
        fun cancel()
    }

    private var active: Boolean = false
    private var generation: Long = 0L
    private var pendingTask: CancellableTask? = null
    private var lastEmitted: ConnectionState? = null

    fun start(initialState: ConnectionState): Long {
        if (active) return generation
        active = true
        generation++
        val currentGen = generation
        cancelPending()
        emitIfChanged(initialState, currentGen)
        return currentGen
    }

    fun onNetworkCallback(callbackGeneration: Long, evaluateActiveSnapshot: () -> ConnectionState) {
        if (!active || callbackGeneration != generation) return
        cancelPending()
        pendingTask = scheduleDelayed(debounceMs) {
            if (!active || callbackGeneration != generation) return@scheduleDelayed
            val evaluated = evaluateActiveSnapshot()
            emitIfChanged(evaluated, callbackGeneration)
        }
    }

    fun stop() {
        if (!active) return
        active = false
        generation++
        cancelPending()
    }

    private fun cancelPending() {
        pendingTask?.cancel()
        pendingTask = null
    }

    private fun emitIfChanged(state: ConnectionState, expectedGeneration: Long) {
        if (!active || expectedGeneration != generation) return
        if (lastEmitted == state) return
        lastEmitted = state
        onStateChanged(state)
    }

    companion object {
        const val DEFAULT_DEBOUNCE_MS = 750L
    }
}
