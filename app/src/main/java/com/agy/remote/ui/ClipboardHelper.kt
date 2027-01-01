package com.agy.remote.ui

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.PersistableBundle

/**
 * Explicit user-triggered copy-only clipboard helper per ADR-004 §4 and ADR-005 §4.
 *
 * - Never reads clipboard automatically or in the background.
 * - Never injects JavaScript into WebView.
 * - On API 33+, optionally marks content as sensitive and informs caller whether
 *   an in-app toast/snackbar is still needed to avoid duplicate system notifications.
 */
object ClipboardHelper {

    data class CopyOutcome(
        val copied: Boolean,
        val shouldShowFallbackConfirmation: Boolean
    )

    fun copyPlainText(
        context: Context,
        label: String,
        text: String,
        markSensitive: Boolean = false
    ): CopyOutcome {
        if (text.isEmpty()) {
            return CopyOutcome(copied = false, shouldShowFallbackConfirmation = false)
        }
        val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            ?: return CopyOutcome(copied = false, shouldShowFallbackConfirmation = false)

        return try {
            val clip = ClipData.newPlainText(label, text)
            if (markSensitive && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val extras = PersistableBundle().apply {
                    putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
                }
                clip.description.extras = extras
            }
            manager.setPrimaryClip(clip)
            CopyOutcome(
                copied = true,
                shouldShowFallbackConfirmation = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU
            )
        } catch (_: RuntimeException) {
            CopyOutcome(copied = false, shouldShowFallbackConfirmation = false)
        }
    }
}
