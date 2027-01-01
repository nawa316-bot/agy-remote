package com.agy.remote.ui

import com.agy.remote.contract.ConnectionState
import com.agy.remote.contract.PageState
import com.agy.remote.contract.RemoteUiState
import com.agy.remote.model.AppSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WindowPolicyAndQuickControlTest {

    @Test
    fun windowPolicyStateControllerDeduplicatesAndTracksFlags() {
        val emissions = mutableListOf<WindowFlagsState>()
        val controller = WindowPolicyStateController { emissions.add(it) }

        assertTrue(controller.updateFromSettings(AppSettings()))
        assertFalse(controller.updateFromSettings(AppSettings()))
        assertEquals(1, emissions.size)
        assertEquals(WindowFlagsState(false, false, false), emissions.last())

        assertTrue(
            controller.updateFromSettings(
                AppSettings(keepScreenOn = true, privacyShield = true, immersiveMode = false)
            )
        )
        assertEquals(2, emissions.size)
        assertTrue(emissions.last().keepScreenOn)
        assertTrue(emissions.last().privacyShield)
        assertFalse(emissions.last().immersiveMode)

        assertTrue(
            controller.updateFromSettings(
                AppSettings(keepScreenOn = false, privacyShield = false, immersiveMode = true)
            )
        )
        assertEquals(3, emissions.size)
        assertFalse(emissions.last().keepScreenOn)
        assertFalse(emissions.last().privacyShield)
        assertTrue(emissions.last().immersiveMode)
    }

    @Test
    fun quickControlClampsPositionAcrossRotationAndImeAndSnapsToNearestEdge() {
        val controller = QuickControlPositionController(
            initialCollapsed = true,
            initialXFraction = 1.0f,
            initialYFraction = 0.65f
        )

        val portraitBounds = SafeBoundsPx(
            containerWidth = 1080,
            containerHeight = 2400,
            insetLeft = 0,
            insetTop = 96,
            insetRight = 0,
            insetBottom = 120,
            marginPx = 48
        )
        val portraitPos = controller.computeClampedPosition(portraitBounds, viewWidth = 144, viewHeight = 144)
        assertEquals(1080f - 48f - 144f, portraitPos.x, 0.01f)
        assertTrue(portraitPos.y in 144f..(2400f - 120f - 48f - 144f))

        // Drag to left side -> snaps to left edge (xFraction = 0.0f)
        val snappedLeft = controller.snapToEdgeAndUpdateFractions(
            releasedX = 120f,
            releasedY = 400f,
            bounds = portraitBounds,
            viewWidth = 144,
            viewHeight = 144
        )
        assertEquals(0.0f, controller.xFraction, 0.0001f)
        assertEquals(48f, snappedLeft.x, 0.01f)

        // Simulate landscape rotation + IME visible: position stays strictly within safe bounds
        val landscapeImeBounds = SafeBoundsPx(
            containerWidth = 2400,
            containerHeight = 1080,
            insetLeft = 80,
            insetTop = 48,
            insetRight = 80,
            insetBottom = 600,
            marginPx = 48
        )
        val rotatedPos = controller.computeClampedPosition(landscapeImeBounds, viewWidth = 144, viewHeight = 144)
        assertEquals(80f + 48f, rotatedPos.x, 0.01f)
        val maxSafeY = 1080f - 600f - 48f - 144f
        assertTrue(rotatedPos.y in (48f + 48f)..maxSafeY)
    }

    @Test
    fun quickControlDerivesActionStatesAndCollapsesCleanly() {
        val controller = QuickControlPositionController(initialCollapsed = true)
        assertFalse(controller.collapseIfExpanded())

        assertTrue(controller.setCollapsed(false))
        assertFalse(controller.isCollapsed)

        val state = controller.deriveActionState(
            uiState = RemoteUiState(
                pageState = PageState.LOADING,
                connection = ConnectionState.OFFLINE,
                progress = 40,
                canGoBack = true,
                canGoForward = false,
                bookmarkableUrl = "https://antigravity.google.com/remote",
                providerWarning = false
            ),
            settings = AppSettings(keepScreenOn = true, immersiveMode = false, privacyShield = true),
            imeVisible = true
        )

        assertFalse(state.collapsed)
        assertTrue(state.backEnabled)
        assertFalse(state.forwardEnabled)
        assertTrue(state.isLoading)
        assertTrue(state.showOfflineIndicator)
        assertTrue(state.showActiveToggleIndicator)
        assertEquals(1.0f, state.pillAlpha, 0.001f)

        assertTrue(controller.collapseIfExpanded())
        assertTrue(controller.isCollapsed)

        val collapsedImeState = controller.deriveActionState(
            uiState = RemoteUiState(
                pageState = PageState.READY,
                connection = ConnectionState.ONLINE,
                progress = 100,
                canGoBack = false,
                canGoForward = false,
                bookmarkableUrl = null,
                providerWarning = false
            ),
            settings = AppSettings(),
            imeVisible = true
        )
        assertEquals(0.85f, collapsedImeState.pillAlpha, 0.001f)
    }
}
