package com.agy.remote.ui

import com.agy.remote.contract.ConnectionState
import com.agy.remote.contract.PageState
import com.agy.remote.contract.RemoteUiState
import com.agy.remote.model.AppSettings

/**
 * Pure-Kotlin state and geometry controller for the Collapsible Quick Control Pill/Bar
 * (zero Android imports for direct JVM unit testing).
 *
 * Enforces ADR-005 §4 and UI_SPEC §3.2:
 * - Position stored as safe-area fractions (0..1), never raw pixels.
 * - Clamped inside visible safe insets after rotation, resize, or IME appearance.
 * - Snaps horizontally to left (0.0) or right (1.0) edge on drag release.
 */
data class SafeBoundsPx(
    val containerWidth: Int,
    val containerHeight: Int,
    val insetLeft: Int = 0,
    val insetTop: Int = 0,
    val insetRight: Int = 0,
    val insetBottom: Int = 0,
    val marginPx: Int = 0
)

data class PillPositionPx(
    val x: Float,
    val y: Float
)

data class QuickControlActionState(
    val collapsed: Boolean = true,
    val backEnabled: Boolean = false,
    val forwardEnabled: Boolean = false,
    val isLoading: Boolean = false,
    val showOfflineIndicator: Boolean = false,
    val showActiveToggleIndicator: Boolean = false,
    val keepScreenOn: Boolean = false,
    val immersiveMode: Boolean = false,
    val imeVisible: Boolean = false
) {
    val pillAlpha: Float
        get() = if (imeVisible && collapsed) 0.85f else 1.0f
}

class QuickControlPositionController(
    initialCollapsed: Boolean = true,
    initialXFraction: Float = AppSettings.DEFAULT_PILL_X_FRACTION,
    initialYFraction: Float = AppSettings.DEFAULT_PILL_Y_FRACTION
) {
    var xFraction: Float = AppSettings.clampFraction(initialXFraction, AppSettings.DEFAULT_PILL_X_FRACTION)
        private set

    var yFraction: Float = AppSettings.clampFraction(initialYFraction, AppSettings.DEFAULT_PILL_Y_FRACTION)
        private set

    var isCollapsed: Boolean = initialCollapsed
        private set

    fun syncFromSettings(settings: AppSettings) {
        isCollapsed = settings.quickPillCollapsed
        xFraction = AppSettings.clampFraction(
            settings.quickPillXFraction,
            AppSettings.DEFAULT_PILL_X_FRACTION
        )
        yFraction = AppSettings.clampFraction(
            settings.quickPillYFraction,
            AppSettings.DEFAULT_PILL_Y_FRACTION
        )
    }

    fun setCollapsed(collapsed: Boolean): Boolean {
        if (isCollapsed == collapsed) return false
        isCollapsed = collapsed
        return true
    }

    fun collapseIfExpanded(): Boolean {
        if (isCollapsed) return false
        isCollapsed = true
        return true
    }

    fun computeClampedPosition(
        bounds: SafeBoundsPx,
        viewWidth: Int,
        viewHeight: Int
    ): PillPositionPx {
        val minX = (bounds.insetLeft + bounds.marginPx).toFloat()
        val maxX = (bounds.containerWidth - bounds.insetRight - bounds.marginPx - viewWidth)
            .toFloat()
            .coerceAtLeast(minX)

        val minY = (bounds.insetTop + bounds.marginPx).toFloat()
        val maxY = (bounds.containerHeight - bounds.insetBottom - bounds.marginPx - viewHeight)
            .toFloat()
            .coerceAtLeast(minY)

        val targetX = minX + (maxX - minX) * xFraction
        val targetY = minY + (maxY - minY) * yFraction

        return PillPositionPx(
            x = targetX.coerceIn(minX, maxX),
            y = targetY.coerceIn(minY, maxY)
        )
    }

    fun clampDuringDrag(
        rawX: Float,
        rawY: Float,
        bounds: SafeBoundsPx,
        viewWidth: Int,
        viewHeight: Int
    ): PillPositionPx {
        val minX = (bounds.insetLeft + bounds.marginPx).toFloat()
        val maxX = (bounds.containerWidth - bounds.insetRight - bounds.marginPx - viewWidth)
            .toFloat()
            .coerceAtLeast(minX)

        val minY = (bounds.insetTop + bounds.marginPx).toFloat()
        val maxY = (bounds.containerHeight - bounds.insetBottom - bounds.marginPx - viewHeight)
            .toFloat()
            .coerceAtLeast(minY)

        return PillPositionPx(
            x = rawX.coerceIn(minX, maxX),
            y = rawY.coerceIn(minY, maxY)
        )
    }

    /**
     * Snaps the released pill to the nearest horizontal edge (left = 0.0f, right = 1.0f)
     * and stores normalized vertical fraction clamped to [0.0f, 1.0f].
     */
    fun snapToEdgeAndUpdateFractions(
        releasedX: Float,
        releasedY: Float,
        bounds: SafeBoundsPx,
        viewWidth: Int,
        viewHeight: Int
    ): PillPositionPx {
        val minX = (bounds.insetLeft + bounds.marginPx).toFloat()
        val maxX = (bounds.containerWidth - bounds.insetRight - bounds.marginPx - viewWidth)
            .toFloat()
            .coerceAtLeast(minX)
        val minY = (bounds.insetTop + bounds.marginPx).toFloat()
        val maxY = (bounds.containerHeight - bounds.insetBottom - bounds.marginPx - viewHeight)
            .toFloat()
            .coerceAtLeast(minY)

        val centerX = releasedX + viewWidth / 2f
        val safeMidX = (minX + maxX + viewWidth) / 2f
        xFraction = if (centerX < safeMidX) 0.0f else 1.0f

        val clampedY = releasedY.coerceIn(minY, maxY)
        val spanY = maxY - minY
        yFraction = if (spanY > 0f) {
            ((clampedY - minY) / spanY).coerceIn(0.0f, 1.0f)
        } else {
            AppSettings.DEFAULT_PILL_Y_FRACTION
        }

        return computeClampedPosition(bounds, viewWidth, viewHeight)
    }

    fun deriveActionState(
        uiState: RemoteUiState,
        settings: AppSettings,
        imeVisible: Boolean
    ): QuickControlActionState {
        return QuickControlActionState(
            collapsed = isCollapsed,
            backEnabled = uiState.canGoBack,
            forwardEnabled = uiState.canGoForward,
            isLoading = uiState.pageState == PageState.LOADING,
            showOfflineIndicator = uiState.connection == ConnectionState.OFFLINE,
            showActiveToggleIndicator = settings.keepScreenOn || settings.privacyShield,
            keepScreenOn = settings.keepScreenOn,
            immersiveMode = settings.immersiveMode,
            imeVisible = imeVisible
        )
    }
}
