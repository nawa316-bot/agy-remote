package com.agy.remote.ui

import com.agy.remote.model.AppSettings

/**
 * Pure-Kotlin immutable window flag state controller (zero Android/AndroidX imports).
 * Deduplicates emissions before invoking Android Window flag mutations (ADR-005 §4).
 */
data class WindowFlagsState(
    val keepScreenOn: Boolean = false,
    val privacyShield: Boolean = false,
    val immersiveMode: Boolean = false
)

class WindowPolicyStateController(
    private val onFlagsChanged: (WindowFlagsState) -> Unit
) {
    private var current: WindowFlagsState? = null

    val state: WindowFlagsState
        get() = current ?: WindowFlagsState()

    fun updateFromSettings(settings: AppSettings): Boolean {
        return apply(
            WindowFlagsState(
                keepScreenOn = settings.keepScreenOn,
                privacyShield = settings.privacyShield,
                immersiveMode = settings.immersiveMode
            )
        )
    }

    fun apply(next: WindowFlagsState): Boolean {
        if (current == next) return false
        current = next
        onFlagsChanged(next)
        return true
    }

    fun reset() {
        current = null
    }
}
