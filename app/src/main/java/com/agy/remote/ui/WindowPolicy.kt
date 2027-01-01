package com.agy.remote.ui

import android.view.Window
import android.view.WindowManager
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.agy.remote.model.AppSettings

/**
 * Applies Activity and Dialog window flags safely across Android API 21-35 (ADR-005 §4):
 * - Keep Screen On: standard `FLAG_KEEP_SCREEN_ON` (never WakeLock or WAKE_LOCK permission).
 * - Privacy Shield: `FLAG_SECURE` on main Activity window and modal dialogs/sheets.
 * - Immersive Mode: `WindowInsetsControllerCompat` with transient swipe reveal.
 */
class WindowPolicy(private val window: Window) {

    private val stateController = WindowPolicyStateController { flags ->
        applyKeepScreenOn(flags.keepScreenOn)
        applyPrivacyShield(window, flags.privacyShield)
        applyImmersiveMode(flags.immersiveMode)
    }

    val currentFlags: WindowFlagsState
        get() = stateController.state

    fun applyFromSettings(settings: AppSettings) {
        stateController.updateFromSettings(settings)
    }

    fun applyFlags(flags: WindowFlagsState) {
        stateController.apply(flags)
    }

    /**
     * Re-applies current window flags (for example after configuration change or resume)
     * without recreating the Activity or reloading WebView.
     */
    fun reapplyCurrent() {
        val flags = stateController.state
        applyKeepScreenOn(flags.keepScreenOn)
        applyPrivacyShield(window, flags.privacyShield)
        applyImmersiveMode(flags.immersiveMode)
    }

    private fun applyKeepScreenOn(enabled: Boolean) {
        if (enabled) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    private fun applyImmersiveMode(enabled: Boolean) {
        val decorView = window.decorView
        val controller = WindowInsetsControllerCompat(window, decorView)
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        if (enabled) {
            controller.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            controller.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    companion object {
        fun applyPrivacyShield(targetWindow: Window?, enabled: Boolean) {
            if (targetWindow == null) return
            if (enabled) {
                targetWindow.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
            } else {
                targetWindow.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
            }
        }
    }
}
