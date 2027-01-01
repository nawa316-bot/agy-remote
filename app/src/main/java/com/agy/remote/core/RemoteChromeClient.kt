package com.agy.remote.core

import android.app.Activity
import android.net.Uri
import android.os.Message
import android.view.View
import android.webkit.GeolocationPermissions
import android.webkit.JsPromptResult
import android.webkit.JsResult
import android.webkit.PermissionRequest
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.widget.EditText
import androidx.appcompat.app.AlertDialog
import com.agy.remote.R
import com.agy.remote.files.FileChooserCoordinator
import com.agy.remote.security.NavigationPolicy
import com.agy.remote.ui.WindowPolicy
import java.util.concurrent.atomic.AtomicBoolean

interface RemoteChromeCallbacks {
    fun onProgressChanged(progress: Int)
    fun onShowCustomFullscreenView(view: View, callback: WebChromeClient.CustomViewCallback)
    fun onHideCustomFullscreenView()
    fun isActivityForeground(): Boolean
    fun isPrivacyShieldEnabled(): Boolean
}

/**
 * WebChromeClient for AGY Remote (API 21-35):
 * - Clamped progress updates (0..100)
 * - Scoped SAF file chooser delegation with guaranteed callback resolution (EC-05)
 * - Safe native JS dialogs (alert/confirm/prompt) showing sanitized origin & single JsResult resolution
 * - Default-deny for camera/mic/geolocation/MIDI permission requests (ADR-004 §4)
 * - No arbitrary popup window creation
 */
class RemoteChromeClient(
    private val activity: Activity,
    private val fileChooserCoordinator: FileChooserCoordinator,
    private val callbacks: RemoteChromeCallbacks
) : WebChromeClient() {

    private var activeDialog: AlertDialog? = null
    private var activeJsCancelAction: (() -> Unit)? = null

    override fun onProgressChanged(view: WebView?, newProgress: Int) {
        super.onProgressChanged(view, newProgress)
        callbacks.onProgressChanged(newProgress.coerceIn(0, 100))
    }

    override fun onShowFileChooser(
        webView: WebView?,
        filePathCallback: ValueCallback<Array<Uri>>?,
        fileChooserParams: FileChooserParams?
    ): Boolean {
        if (filePathCallback == null) {
            return false
        }
        val currentUrl = webView?.url
        if (!callbacks.isActivityForeground() || !NavigationPolicy.isInternalAllowed(currentUrl)) {
            filePathCallback.onReceiveValue(null)
            return true
        }
        return fileChooserCoordinator.onShowFileChooser(filePathCallback, fileChooserParams)
    }

    override fun onJsAlert(
        view: WebView?,
        url: String?,
        message: String?,
        result: JsResult?
    ): Boolean {
        if (result == null) return true
        if (activity.isFinishing || activity.isDestroyed) {
            result.cancel()
            return true
        }
        dismissActiveJsDialog()

        val resolved = AtomicBoolean(false)
        val resolveOnce: (Boolean) -> Unit = { confirmed ->
            if (resolved.compareAndSet(false, true)) {
                activeJsCancelAction = null
                if (confirmed) result.confirm() else result.cancel()
            }
        }
        activeJsCancelAction = { resolveOnce(false) }

        val originTitle = activity.getString(
            R.string.js_dialog_title_format,
            NavigationPolicy.extractSafeOriginForDisplay(url)
        )
        activeDialog = AlertDialog.Builder(activity)
            .setTitle(originTitle)
            .setMessage(message.orEmpty())
            .setPositiveButton(R.string.action_ok) { _, _ -> resolveOnce(true) }
            .setOnCancelListener { resolveOnce(false) }
            .setOnDismissListener { resolveOnce(false) }
            .create()
        WindowPolicy.applyPrivacyShield(activeDialog?.window, callbacks.isPrivacyShieldEnabled())
        activeDialog?.show()
        return true
    }

    override fun onJsConfirm(
        view: WebView?,
        url: String?,
        message: String?,
        result: JsResult?
    ): Boolean {
        if (result == null) return true
        if (activity.isFinishing || activity.isDestroyed) {
            result.cancel()
            return true
        }
        dismissActiveJsDialog()

        val resolved = AtomicBoolean(false)
        val resolveOnce: (Boolean) -> Unit = { confirmed ->
            if (resolved.compareAndSet(false, true)) {
                activeJsCancelAction = null
                if (confirmed) result.confirm() else result.cancel()
            }
        }
        activeJsCancelAction = { resolveOnce(false) }

        val originTitle = activity.getString(
            R.string.js_dialog_title_format,
            NavigationPolicy.extractSafeOriginForDisplay(url)
        )
        activeDialog = AlertDialog.Builder(activity)
            .setTitle(originTitle)
            .setMessage(message.orEmpty())
            .setPositiveButton(R.string.action_ok) { _, _ -> resolveOnce(true) }
            .setNegativeButton(R.string.action_cancel) { _, _ -> resolveOnce(false) }
            .setOnCancelListener { resolveOnce(false) }
            .setOnDismissListener { resolveOnce(false) }
            .create()
        WindowPolicy.applyPrivacyShield(activeDialog?.window, callbacks.isPrivacyShieldEnabled())
        activeDialog?.show()
        return true
    }

    override fun onJsPrompt(
        view: WebView?,
        url: String?,
        message: String?,
        defaultValue: String?,
        result: JsPromptResult?
    ): Boolean {
        if (result == null) return true
        if (activity.isFinishing || activity.isDestroyed) {
            result.cancel()
            return true
        }
        dismissActiveJsDialog()

        val resolved = AtomicBoolean(false)
        val resolveOnce: (String?) -> Unit = { value ->
            if (resolved.compareAndSet(false, true)) {
                activeJsCancelAction = null
                if (value != null) result.confirm(value) else result.cancel()
            }
        }
        activeJsCancelAction = { resolveOnce(null) }

        val input = EditText(activity).apply {
            setText(defaultValue.orEmpty())
        }
        val originTitle = activity.getString(
            R.string.js_dialog_title_format,
            NavigationPolicy.extractSafeOriginForDisplay(url)
        )
        activeDialog = AlertDialog.Builder(activity)
            .setTitle(originTitle)
            .setMessage(message.orEmpty())
            .setView(input)
            .setPositiveButton(R.string.action_ok) { _, _ ->
                resolveOnce(input.text?.toString().orEmpty())
            }
            .setNegativeButton(R.string.action_cancel) { _, _ -> resolveOnce(null) }
            .setOnCancelListener { resolveOnce(null) }
            .setOnDismissListener { resolveOnce(null) }
            .create()
        WindowPolicy.applyPrivacyShield(activeDialog?.window, callbacks.isPrivacyShieldEnabled())
        activeDialog?.show()
        return true
    }

    override fun onPermissionRequest(request: PermissionRequest?) {
        // ADR-004 §4: Default deny camera/mic/MIDI/protected media requests.
        request?.deny()
    }

    override fun onGeolocationPermissionsShowPrompt(
        origin: String?,
        callback: GeolocationPermissions.Callback?
    ) {
        // ADR-004 §4: Default deny geolocation requests.
        callback?.invoke(origin, false, false)
    }

    override fun onCreateWindow(
        view: WebView?,
        isDialog: Boolean,
        isUserGesture: Boolean,
        resultMsg: Message?
    ): Boolean {
        // ADR-004 §4: Disallow unvalidated popup WebView creation.
        return false
    }

    override fun onShowCustomView(view: View?, callback: CustomViewCallback?) {
        if (view != null && callback != null) {
            callbacks.onShowCustomFullscreenView(view, callback)
        } else {
            callback?.onCustomViewHidden()
        }
    }

    override fun onHideCustomView() {
        callbacks.onHideCustomFullscreenView()
    }

    fun dismissActiveJsDialog() {
        activeJsCancelAction?.invoke()
        activeJsCancelAction = null
        activeDialog?.dismiss()
        activeDialog = null
    }
}
