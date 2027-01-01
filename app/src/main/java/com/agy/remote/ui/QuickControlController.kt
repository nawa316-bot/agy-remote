package com.agy.remote.ui

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.ColorStateList
import android.provider.Settings
import android.view.HapticFeedbackConstants
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.core.widget.ImageViewCompat
import com.agy.remote.R
import com.agy.remote.contract.RemoteUiState
import com.agy.remote.databinding.ViewQuickControlBinding
import com.agy.remote.model.AppSettings
import kotlin.math.abs

/**
 * Native Collapsible Quick Control Pill & Expanded Bar controller (UI_SPEC §3.2, ADR-005 §4).
 *
 * - Drag listener is attached ONLY to the floating pill itself (never globally on WebView).
 * - Stores normalized safe-area fractions via [QuickControlPositionController].
 * - Respects Reduce Motion (`ANIMATOR_DURATION_SCALE == 0f`) and only animates GPU-friendly
 *   properties (`translationX`, `translationY`, `alpha`, `scaleX`, `scaleY`).
 */
class QuickControlController(
    private val host: ViewGroup,
    private val listener: Listener
) {
    interface Listener {
        fun onNavigateBack()
        fun onNavigateForward()
        fun onReload()
        fun onOpenHome()
        fun onOpenSnippets()
        fun onOpenBookmarks()
        fun onToggleKeepScreenOn()
        fun onToggleFullscreen()
        fun onOpenSettings()
        fun onPillStatePersisted(collapsed: Boolean, xFraction: Float, yFraction: Float)
    }

    private val context: Context = host.context
    private val binding: ViewQuickControlBinding = ViewQuickControlBinding.inflate(
        LayoutInflater.from(context),
        host,
        true
    )

    private val positionController = QuickControlPositionController()
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private val safeMarginPx = context.resources.getDimensionPixelSize(R.dimen.productivity_space_md)

    private var insetLeft = 0
    private var insetTop = 0
    private var insetRight = 0
    private var insetBottom = 0
    private var imeVisible = false

    private var lastUiState: RemoteUiState? = null
    private var lastSettings: AppSettings = AppSettings()

    private val layoutListener = View.OnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
        repositionViews(animate = false)
    }

    init {
        host.addOnLayoutChangeListener(layoutListener)
        setupPillTouch()
        setupBarActions()
        applyCollapsedVisibility(animate = false)
    }

    fun applySettings(settings: AppSettings) {
        lastSettings = settings
        positionController.syncFromSettings(settings)
        applyCollapsedVisibility(animate = false)
        renderCurrentState()
        repositionViews(animate = false)
    }

    fun render(uiState: RemoteUiState, settings: AppSettings) {
        lastUiState = uiState
        lastSettings = settings
        renderCurrentState()
    }

    fun applySafeInsets(
        left: Int,
        top: Int,
        right: Int,
        bottom: Int,
        isImeVisible: Boolean
    ) {
        insetLeft = left
        insetTop = top
        insetRight = right
        insetBottom = bottom
        imeVisible = isImeVisible
        renderCurrentState()
        repositionViews(animate = false)
    }

    fun onConfigurationChanged() {
        host.post { repositionViews(animate = false) }
    }

    fun collapseIfExpanded(): Boolean {
        if (!positionController.collapseIfExpanded()) return false
        applyCollapsedVisibility(animate = true)
        persistCurrentPillState()
        return true
    }

    fun detach() {
        host.removeOnLayoutChangeListener(layoutListener)
        binding.quickControlPill.animate().cancel()
        binding.quickControlBar.animate().cancel()
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun setupPillTouch() {
        var downRawX = 0f
        var downRawY = 0f
        var startViewX = 0f
        var startViewY = 0f
        var dragging = false

        binding.quickControlPill.setOnTouchListener { view, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downRawX = event.rawX
                    downRawY = event.rawY
                    startViewX = view.x
                    startViewY = view.y
                    dragging = false
                    true
                }

                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - downRawX
                    val dy = event.rawY - downRawY
                    if (!dragging && (abs(dx) > touchSlop || abs(dy) > touchSlop)) {
                        dragging = true
                    }
                    if (dragging) {
                        val clamped = positionController.clampDuringDrag(
                            rawX = startViewX + dx,
                            rawY = startViewY + dy,
                            bounds = currentBounds(),
                            viewWidth = view.width,
                            viewHeight = view.height
                        )
                        view.x = clamped.x
                        view.y = clamped.y
                    }
                    true
                }

                MotionEvent.ACTION_UP -> {
                    if (dragging) {
                        val snapped = positionController.snapToEdgeAndUpdateFractions(
                            releasedX = view.x,
                            releasedY = view.y,
                            bounds = currentBounds(),
                            viewWidth = view.width,
                            viewHeight = view.height
                        )
                        val duration = motionDuration(DURATION_STANDARD_MS)
                        if (duration > 0L) {
                            view.animate()
                                .x(snapped.x)
                                .y(snapped.y)
                                .setDuration(duration)
                                .start()
                        } else {
                            view.x = snapped.x
                            view.y = snapped.y
                        }
                        persistCurrentPillState()
                    } else {
                        view.performClick()
                        expandBar()
                    }
                    true
                }

                MotionEvent.ACTION_CANCEL -> {
                    if (dragging) {
                        repositionViews(animate = true)
                    }
                    true
                }

                else -> false
            }
        }
    }

    private fun setupBarActions() {
        binding.btnQuickCollapse.setOnClickListener {
            it.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
            collapseIfExpanded()
        }
        binding.btnQuickBack.setOnClickListener {
            it.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
            listener.onNavigateBack()
        }
        binding.btnQuickForward.setOnClickListener {
            it.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
            listener.onNavigateForward()
        }
        binding.btnQuickReload.setOnClickListener {
            it.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
            listener.onReload()
        }
        binding.btnQuickHome.setOnClickListener {
            it.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
            listener.onOpenHome()
        }
        binding.btnQuickSnippets.setOnClickListener {
            it.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
            collapseIfExpanded()
            listener.onOpenSnippets()
        }
        binding.btnQuickBookmarks.setOnClickListener {
            it.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
            collapseIfExpanded()
            listener.onOpenBookmarks()
        }
        binding.btnQuickKeepScreen.setOnClickListener {
            it.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
            listener.onToggleKeepScreenOn()
        }
        binding.btnQuickFullscreen.setOnClickListener {
            it.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
            listener.onToggleFullscreen()
        }
        binding.btnQuickSettings.setOnClickListener {
            it.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
            collapseIfExpanded()
            listener.onOpenSettings()
        }
    }

    private fun expandBar() {
        if (!positionController.setCollapsed(false)) return
        binding.quickControlPill.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
        applyCollapsedVisibility(animate = true)
        persistCurrentPillState()
    }

    private fun applyCollapsedVisibility(animate: Boolean) {
        val collapsed = positionController.isCollapsed
        val duration = if (animate) motionDuration(DURATION_STANDARD_MS) else 0L

        if (collapsed) {
            binding.quickControlBar.animate().cancel()
            binding.quickControlBar.visibility = View.GONE
            binding.quickControlPill.visibility = View.VISIBLE
            if (duration > 0L) {
                binding.quickControlPill.alpha = 0f
                binding.quickControlPill.scaleX = 0.9f
                binding.quickControlPill.scaleY = 0.9f
                binding.quickControlPill.animate()
                    .alpha(if (imeVisible) 0.85f else 1.0f)
                    .scaleX(1f)
                    .scaleY(1f)
                    .setDuration(duration)
                    .start()
            } else {
                binding.quickControlPill.alpha = if (imeVisible) 0.85f else 1.0f
                binding.quickControlPill.scaleX = 1f
                binding.quickControlPill.scaleY = 1f
            }
        } else {
            binding.quickControlPill.animate().cancel()
            binding.quickControlPill.visibility = View.GONE
            binding.quickControlBar.visibility = View.VISIBLE
            if (duration > 0L) {
                binding.quickControlBar.alpha = 0f
                binding.quickControlBar.scaleX = 0.95f
                binding.quickControlBar.scaleY = 0.95f
                binding.quickControlBar.animate()
                    .alpha(1f)
                    .scaleX(1f)
                    .scaleY(1f)
                    .setDuration(duration)
                    .start()
            } else {
                binding.quickControlBar.alpha = 1f
                binding.quickControlBar.scaleX = 1f
                binding.quickControlBar.scaleY = 1f
            }
        }
        host.post { repositionViews(animate = false) }
    }

    private fun renderCurrentState() {
        val uiState = lastUiState
        val actionState = if (uiState != null) {
            positionController.deriveActionState(uiState, lastSettings, imeVisible)
        } else {
            QuickControlActionState(
                collapsed = positionController.isCollapsed,
                keepScreenOn = lastSettings.keepScreenOn,
                immersiveMode = lastSettings.immersiveMode,
                showActiveToggleIndicator = lastSettings.keepScreenOn || lastSettings.privacyShield,
                imeVisible = imeVisible
            )
        }

        binding.quickControlPill.alpha = actionState.pillAlpha

        // Status indicator dot on collapsed pill: Offline (error) > Loading (primary) > Active toggle (primary)
        when {
            actionState.showOfflineIndicator -> {
                binding.quickPillStatusDot.setBackgroundResource(R.drawable.bg_productivity_dot_error)
                binding.quickPillStatusDot.visibility = View.VISIBLE
            }
            actionState.isLoading || actionState.showActiveToggleIndicator -> {
                binding.quickPillStatusDot.setBackgroundResource(R.drawable.bg_productivity_dot_primary)
                binding.quickPillStatusDot.visibility = View.VISIBLE
            }
            else -> {
                binding.quickPillStatusDot.visibility = View.GONE
            }
        }

        // Back & Forward button states
        binding.btnQuickBack.isEnabled = actionState.backEnabled
        binding.btnQuickBack.alpha = if (actionState.backEnabled) 1.0f else DISABLED_ALPHA

        binding.btnQuickForward.isEnabled = actionState.forwardEnabled
        binding.btnQuickForward.alpha = if (actionState.forwardEnabled) 1.0f else DISABLED_ALPHA

        // Keep Screen On highlight
        applyToggleStyle(
            view = binding.btnQuickKeepScreen,
            active = actionState.keepScreenOn
        )

        // Fullscreen icon & highlight
        binding.btnQuickFullscreen.setImageResource(
            if (actionState.immersiveMode) {
                R.drawable.ic_productivity_fullscreen_exit
            } else {
                R.drawable.ic_productivity_fullscreen
            }
        )
        applyToggleStyle(
            view = binding.btnQuickFullscreen,
            active = actionState.immersiveMode
        )
    }

    private fun applyToggleStyle(view: android.widget.ImageButton, active: Boolean) {
        if (active) {
            view.setBackgroundResource(R.drawable.bg_productivity_pill_active)
            ImageViewCompat.setImageTintList(
                view,
                ColorStateList.valueOf(ContextCompat.getColor(context, R.color.agy_on_primary_container))
            )
        } else {
            val typedValue = android.util.TypedValue()
            if (context.theme.resolveAttribute(
                    androidx.appcompat.R.attr.selectableItemBackgroundBorderless,
                    typedValue,
                    true
                )
            ) {
                view.setBackgroundResource(typedValue.resourceId)
            } else {
                view.setBackgroundResource(0)
            }
            ImageViewCompat.setImageTintList(
                view,
                ColorStateList.valueOf(ContextCompat.getColor(context, R.color.agy_text_primary))
            )
        }
    }

    private fun repositionViews(animate: Boolean) {
        val bounds = currentBounds()
        if (bounds.containerWidth <= 0 || bounds.containerHeight <= 0) return

        val pill = binding.quickControlPill
        if (pill.width > 0 && pill.height > 0) {
            val pos = positionController.computeClampedPosition(bounds, pill.width, pill.height)
            val duration = if (animate) motionDuration(DURATION_FAST_MS) else 0L
            if (duration > 0L) {
                pill.animate().x(pos.x).y(pos.y).setDuration(duration).start()
            } else {
                pill.x = pos.x
                pill.y = pos.y
            }
        }

        val bar = binding.quickControlBar
        if (bar.visibility == View.VISIBLE && bar.width > 0 && bar.height > 0) {
            val availableWidth = (bounds.containerWidth - bounds.insetLeft - bounds.insetRight - 2 * safeMarginPx)
                .coerceAtLeast(bar.minimumWidth)
            val barWidth = bar.width.coerceAtMost(availableWidth)
            val pos = positionController.computeClampedPosition(bounds, barWidth, bar.height)
            bar.x = pos.x
            bar.y = pos.y
        }
    }

    private fun currentBounds(): SafeBoundsPx {
        return SafeBoundsPx(
            containerWidth = host.width,
            containerHeight = host.height,
            insetLeft = insetLeft,
            insetTop = insetTop,
            insetRight = insetRight,
            insetBottom = insetBottom,
            marginPx = safeMarginPx
        )
    }

    private fun persistCurrentPillState() {
        listener.onPillStatePersisted(
            collapsed = positionController.isCollapsed,
            xFraction = positionController.xFraction,
            yFraction = positionController.yFraction
        )
    }

    private fun motionDuration(defaultMs: Long): Long {
        val scale = try {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1.0f
            )
        } catch (_: RuntimeException) {
            1.0f
        }
        return if (scale <= 0f) 0L else defaultMs
    }

    companion object {
        private const val DISABLED_ALPHA = 0.38f
        private const val DURATION_FAST_MS = 150L
        private const val DURATION_STANDARD_MS = 220L
    }
}
