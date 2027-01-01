package com.agy.remote.connectivity

import com.agy.remote.contract.ConnectionState
import com.agy.remote.contract.PageState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ConnectivityStateReducerAndWatchdogTest {

    @Test
    fun evaluatesNetworkSnapshotsAcrossApi21To35() {
        // API 21-22 legacy estimate
        assertEquals(
            ConnectionState.ONLINE,
            NetworkSnapshotEvaluator.evaluate(21, false, false, false, legacyConnected = true)
        )
        assertEquals(
            ConnectionState.OFFLINE,
            NetworkSnapshotEvaluator.evaluate(22, true, true, true, legacyConnected = false)
        )

        // API 23-35: requires INTERNET + VALIDATED for ONLINE; unvalidated INTERNET -> UNKNOWN
        assertEquals(
            ConnectionState.ONLINE,
            NetworkSnapshotEvaluator.evaluate(23, true, true, true, legacyConnected = false)
        )
        assertEquals(
            ConnectionState.UNKNOWN,
            NetworkSnapshotEvaluator.evaluate(35, true, true, isValidated = false, legacyConnected = true)
        )
        assertEquals(
            ConnectionState.OFFLINE,
            NetworkSnapshotEvaluator.evaluate(24, hasActiveNetwork = false, true, true, legacyConnected = true)
        )
        assertEquals(
            ConnectionState.OFFLINE,
            NetworkSnapshotEvaluator.evaluate(35, true, hasInternetCapability = false, true, legacyConnected = true)
        )
    }

    @Test
    fun enforcesAdr005OfflineReconnectAndSubresourceErrorMatrixWithoutAutoReload() {
        val reducer = ConnectivityStateReducer()

        // READY + ONLINE -> hidden
        val initial = reducer.reduce(PageState.READY, ConnectionState.ONLINE)
        assertEquals(ConnectivityBannerMode.HIDDEN, initial.bannerMode)
        assertFalse(initial.showNativeErrorOverlay)
        assertFalse(initial.autoReloadTriggered)

        // READY + OFFLINE -> offline banner, document preserved, no overlay, no auto reload
        val offline = reducer.reduce(PageState.READY, ConnectionState.OFFLINE)
        assertEquals(ConnectivityBannerMode.OFFLINE, offline.bannerMode)
        assertTrue(offline.preserveActiveDocument)
        assertFalse(offline.showNativeErrorOverlay)
        assertFalse(offline.autoReloadTriggered)

        // READY + ONLINE after offline -> Reconnected banner with manual 1-tap reconnect, NO auto reload
        val reconnected = reducer.reduce(PageState.READY, ConnectionState.ONLINE)
        assertEquals(ConnectivityBannerMode.RECONNECTED, reconnected.bannerMode)
        assertTrue(reconnected.allowManualReconnect)
        assertTrue(reconnected.preserveActiveDocument)
        assertFalse(reconnected.autoReloadTriggered)

        // Subresource error on READY must NEVER replace document or show error overlay (EC-02)
        val afterSubresource = reducer.onSubresourceError(PageState.READY)
        assertFalse(afterSubresource.showNativeErrorOverlay)
        assertTrue(afterSubresource.preserveActiveDocument)
        assertFalse(afterSubresource.autoReloadTriggered)

        // Dismiss reconnected banner returns to HIDDEN
        val dismissed = reducer.dismissReconnectedBanner()
        assertEquals(ConnectivityBannerMode.HIDDEN, dismissed.bannerMode)

        // MAIN_FRAME_ERROR -> native error overlay
        val mainFrameErr = reducer.reduce(PageState.MAIN_FRAME_ERROR, ConnectionState.ONLINE)
        assertTrue(mainFrameErr.showNativeErrorOverlay)
        assertTrue(mainFrameErr.allowManualReconnect)
        assertFalse(mainFrameErr.autoReloadTriggered)

        // RENDERER_LOST -> native recovery overlay
        val rendererLost = reducer.reduce(PageState.RENDERER_LOST, ConnectionState.ONLINE)
        assertTrue(rendererLost.showNativeErrorOverlay)
        assertFalse(rendererLost.autoReloadTriggered)

        // LOADING + OFFLINE -> offline banner without overlay or reload loop
        val loadingOffline = reducer.reduce(PageState.LOADING, ConnectionState.OFFLINE)
        assertEquals(ConnectivityBannerMode.OFFLINE, loadingOffline.bannerMode)
        assertFalse(loadingOffline.showNativeErrorOverlay)
        assertFalse(loadingOffline.autoReloadTriggered)

        // READY + UNKNOWN -> limited status banner
        val limited = reducer.reduce(PageState.READY, ConnectionState.UNKNOWN)
        assertEquals(ConnectivityBannerMode.LIMITED, limited.bannerMode)
        assertFalse(limited.showNativeErrorOverlay)
    }

    @Test
    fun debouncesSequentialNetworkCallbacksAndIgnoresStaleGenerationAfterStop() {
        val scheduled = mutableListOf<Pair<Long, () -> Unit>>()
        val emitted = mutableListOf<ConnectionState>()

        val controller = WatchdogDebounceController(
            debounceMs = 750L,
            scheduleDelayed = { delayMs, action ->
                var cancelled = false
                val wrapped = { if (!cancelled) action() }
                scheduled.add(delayMs to wrapped)
                object : WatchdogDebounceController.CancellableTask {
                    override fun cancel() {
                        cancelled = true
                    }
                }
            },
            onStateChanged = { emitted.add(it) }
        )

        val gen1 = controller.start(ConnectionState.ONLINE)
        assertEquals(listOf(ConnectionState.ONLINE), emitted)

        // Rapid Wi-Fi -> Cellular handoff: 1st callback sees OFFLINE, 2nd callback settles ONLINE
        controller.onNetworkCallback(gen1) { ConnectionState.OFFLINE }
        controller.onNetworkCallback(gen1) { ConnectionState.ONLINE }

        // Only last scheduled runnable should execute; first was cancelled; deduplicated ONLINE does not re-emit
        assertEquals(2, scheduled.size)
        assertEquals(750L, scheduled[0].first)
        scheduled.forEach { it.second.invoke() }
        assertEquals(listOf(ConnectionState.ONLINE), emitted)

        // Actual transition to OFFLINE emits once after debounce
        controller.onNetworkCallback(gen1) { ConnectionState.OFFLINE }
        scheduled.last().second.invoke()
        assertEquals(listOf(ConnectionState.ONLINE, ConnectionState.OFFLINE), emitted)

        // Stop invalidates gen1 so stale callback cannot emit
        controller.stop()
        controller.onNetworkCallback(gen1) { ConnectionState.ONLINE }
        scheduled.last().second.invoke()
        assertEquals(listOf(ConnectionState.ONLINE, ConnectionState.OFFLINE), emitted)
    }
}
