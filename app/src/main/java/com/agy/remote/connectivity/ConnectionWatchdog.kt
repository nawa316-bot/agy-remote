package com.agy.remote.connectivity

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Build
import android.os.Handler
import android.os.Looper
import com.agy.remote.contract.ConnectionState

/**
 * Cross-API (21-35) real-time network connectivity watchdog per ADR-005 §5.
 *
 * - API 24-35: `registerDefaultNetworkCallback` + `activeNetwork` / `NetworkCapabilities`
 * - API 23: `registerNetworkCallback(INTERNET)` + `activeNetwork` / `NetworkCapabilities` (with VALIDATED)
 * - API 21-22: `registerNetworkCallback(INTERNET)` + legacy `activeNetworkInfo` estimate
 * - Registers at most once on `start()` (from Activity `onStart`) and unregisters idempotently on `stop()` (`onStop`).
 * - Re-evaluates the active network on every callback (never assumes OFFLINE from a single secondary network loss).
 * - Debounces transitions by 750ms and dispatches deduplicated updates on the main thread.
 * - Never performs periodic HTTP/ping probes against Google servers or custom endpoints.
 */
class ConnectionWatchdog(
    context: Context,
    private val onConnectionChanged: (ConnectionState) -> Unit
) {
    private val appContext = context.applicationContext
    private val connectivityManager: ConnectivityManager? =
        appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
    private val mainHandler = Handler(Looper.getMainLooper())

    private var registeredCallback: ConnectivityManager.NetworkCallback? = null
    private var isStarted: Boolean = false

    private val debouncer = WatchdogDebounceController(
        debounceMs = WatchdogDebounceController.DEFAULT_DEBOUNCE_MS,
        scheduleDelayed = { delayMs, action ->
            val runnable = Runnable { action() }
            mainHandler.postDelayed(runnable, delayMs)
            object : WatchdogDebounceController.CancellableTask {
                override fun cancel() {
                    mainHandler.removeCallbacks(runnable)
                }
            }
        },
        onStateChanged = { state ->
            if (Looper.myLooper() == Looper.getMainLooper()) {
                onConnectionChanged(state)
            } else {
                mainHandler.post { onConnectionChanged(state) }
            }
        }
    )

    fun start() {
        if (isStarted) return
        isStarted = true

        val initial = evaluateCurrentSnapshot()
        val generation = debouncer.start(initial)

        val cm = connectivityManager ?: return
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                triggerReevaluation(generation)
            }

            override fun onLost(network: Network) {
                triggerReevaluation(generation)
            }

            override fun onCapabilitiesChanged(
                network: Network,
                networkCapabilities: NetworkCapabilities
            ) {
                triggerReevaluation(generation)
            }
        }

        val registered = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                cm.registerDefaultNetworkCallback(callback)
            } else {
                val request = NetworkRequest.Builder()
                    .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                    .build()
                cm.registerNetworkCallback(request, callback)
            }
            true
        } catch (_: SecurityException) {
            false
        } catch (_: RuntimeException) {
            false
        }

        if (registered) {
            registeredCallback = callback
        }
    }

    fun stop() {
        if (!isStarted) return
        isStarted = false
        debouncer.stop()

        val cm = connectivityManager
        val callback = registeredCallback
        registeredCallback = null
        if (cm != null && callback != null) {
            try {
                cm.unregisterNetworkCallback(callback)
            } catch (_: IllegalArgumentException) {
                // Already unregistered by system
            } catch (_: RuntimeException) {
                // Defensive cleanup on older OEM implementations
            }
        }
    }

    fun evaluateCurrentSnapshot(): ConnectionState {
        val cm = connectivityManager ?: return ConnectionState.UNKNOWN
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                val activeNetwork = cm.activeNetwork
                val caps = if (activeNetwork != null) cm.getNetworkCapabilities(activeNetwork) else null
                val hasInternet = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
                val isValidated = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true
                NetworkSnapshotEvaluator.evaluate(
                    sdkInt = Build.VERSION.SDK_INT,
                    hasActiveNetwork = activeNetwork != null,
                    hasInternetCapability = hasInternet,
                    isValidated = isValidated,
                    legacyConnected = false
                )
            } else {
                @Suppress("DEPRECATION")
                val info = cm.activeNetworkInfo
                @Suppress("DEPRECATION")
                val connected = info != null && info.isConnected
                NetworkSnapshotEvaluator.evaluate(
                    sdkInt = Build.VERSION.SDK_INT,
                    hasActiveNetwork = connected,
                    hasInternetCapability = connected,
                    isValidated = false,
                    legacyConnected = connected
                )
            }
        } catch (_: SecurityException) {
            ConnectionState.UNKNOWN
        } catch (_: RuntimeException) {
            ConnectionState.UNKNOWN
        }
    }

    private fun triggerReevaluation(generation: Long) {
        mainHandler.post {
            debouncer.onNetworkCallback(generation) { evaluateCurrentSnapshot() }
        }
    }
}
