package com.agy.remote.ui

import android.content.Context
import android.content.res.ColorStateList
import android.os.Handler
import android.os.Looper
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.core.widget.ImageViewCompat
import com.agy.remote.R
import com.agy.remote.connectivity.ConnectivityBannerMode
import com.agy.remote.connectivity.ConnectivityBannerState
import com.agy.remote.databinding.ViewQuickConnectionBannerBinding

/**
 * Renders the top-docked non-blocking Connection Watchdog banner (UI_SPEC §3.5, ADR-005 §5).
 *
 * - Never destroys or replaces the active WebView document.
 * - Supports 1-tap manual Reconnect / Retry without auto-reload.
 * - Auto-dismisses the Reconnected banner after 4000ms (with clean timer cancellation on detach).
 */
class ConnectionBannerController(
    host: ViewGroup,
    private val onActionClicked: () -> Unit,
    private val onDismissClicked: () -> Unit
) {
    private val context: Context = host.context
    private val binding: ViewQuickConnectionBannerBinding =
        ViewQuickConnectionBannerBinding.inflate(LayoutInflater.from(context), host, true)

    private val mainHandler = Handler(Looper.getMainLooper())
    private var autoDismissRunnable: Runnable? = null
    private var userDismissedOffline: Boolean = false
    private var currentMode: ConnectivityBannerMode = ConnectivityBannerMode.HIDDEN

    init {
        binding.btnConnectionBannerAction.setOnClickListener {
            cancelAutoDismiss()
            onActionClicked()
        }
        binding.btnConnectionBannerDismiss.setOnClickListener {
            cancelAutoDismiss()
            if (currentMode == ConnectivityBannerMode.OFFLINE) {
                userDismissedOffline = true
            }
            binding.connectionBannerRoot.visibility = View.GONE
            onDismissClicked()
        }
    }

    fun render(state: ConnectivityBannerState) {
        if (state.bannerMode != ConnectivityBannerMode.OFFLINE) {
            userDismissedOffline = false
        }

        val effectiveMode = if (state.bannerMode == ConnectivityBannerMode.OFFLINE && userDismissedOffline) {
            ConnectivityBannerMode.HIDDEN
        } else {
            state.bannerMode
        }

        if (effectiveMode == currentMode && binding.connectionBannerRoot.visibility != View.GONE) {
            return
        }
        currentMode = effectiveMode
        cancelAutoDismiss()

        when (effectiveMode) {
            ConnectivityBannerMode.HIDDEN -> {
                binding.connectionBannerRoot.visibility = View.GONE
            }

            ConnectivityBannerMode.OFFLINE -> {
                applyBannerStyle(
                    bgRes = R.drawable.bg_productivity_banner_error,
                    iconRes = R.drawable.ic_productivity_offline,
                    contentColorRes = R.color.agy_on_error_container,
                    messageRes = R.string.productivity_banner_offline_text,
                    actionRes = if (state.allowManualReconnect) R.string.productivity_banner_offline_action else null
                )
                binding.connectionBannerRoot.visibility = View.VISIBLE
            }

            ConnectivityBannerMode.RECONNECTED -> {
                applyBannerStyle(
                    bgRes = R.drawable.bg_productivity_banner_success,
                    iconRes = R.drawable.ic_productivity_online,
                    contentColorRes = R.color.agy_on_success_container,
                    messageRes = R.string.productivity_banner_reconnected_text,
                    actionRes = R.string.productivity_banner_reconnected_action
                )
                binding.connectionBannerRoot.visibility = View.VISIBLE
                scheduleAutoDismiss()
            }

            ConnectivityBannerMode.LIMITED -> {
                applyBannerStyle(
                    bgRes = R.drawable.bg_productivity_banner_warning,
                    iconRes = R.drawable.ic_productivity_warning,
                    contentColorRes = R.color.agy_on_warning_container,
                    messageRes = R.string.productivity_banner_limited_text,
                    actionRes = if (state.allowManualReconnect) R.string.productivity_banner_offline_action else null
                )
                binding.connectionBannerRoot.visibility = View.VISIBLE
            }
        }
    }

    fun detach() {
        cancelAutoDismiss()
    }

    private fun applyBannerStyle(
        bgRes: Int,
        iconRes: Int,
        contentColorRes: Int,
        messageRes: Int,
        actionRes: Int?
    ) {
        val contentColor = ContextCompat.getColor(context, contentColorRes)
        val tint = ColorStateList.valueOf(contentColor)

        binding.connectionBannerRoot.setBackgroundResource(bgRes)
        binding.connectionBannerIcon.setImageResource(iconRes)
        ImageViewCompat.setImageTintList(binding.connectionBannerIcon, tint)

        binding.connectionBannerMessage.setText(messageRes)
        binding.connectionBannerMessage.setTextColor(contentColor)

        if (actionRes != null) {
            binding.btnConnectionBannerAction.visibility = View.VISIBLE
            binding.btnConnectionBannerAction.setText(actionRes)
            binding.btnConnectionBannerAction.setTextColor(contentColor)
        } else {
            binding.btnConnectionBannerAction.visibility = View.GONE
        }

        ImageViewCompat.setImageTintList(binding.btnConnectionBannerDismiss, tint)
    }

    private fun scheduleAutoDismiss() {
        cancelAutoDismiss()
        val runnable = Runnable {
            if (currentMode == ConnectivityBannerMode.RECONNECTED) {
                currentMode = ConnectivityBannerMode.HIDDEN
                binding.connectionBannerRoot.visibility = View.GONE
                onDismissClicked()
            }
        }
        autoDismissRunnable = runnable
        mainHandler.postDelayed(runnable, RECONNECTED_AUTO_DISMISS_MS)
    }

    private fun cancelAutoDismiss() {
        autoDismissRunnable?.let { mainHandler.removeCallbacks(it) }
        autoDismissRunnable = null
    }

    companion object {
        private const val RECONNECTED_AUTO_DISMISS_MS = 4_000L
    }
}
