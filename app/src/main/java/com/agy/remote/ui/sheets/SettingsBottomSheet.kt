package com.agy.remote.ui.sheets

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.appcompat.app.AlertDialog
import com.agy.remote.R
import com.agy.remote.databinding.SheetSettingsBinding
import com.agy.remote.model.AppSettings
import com.agy.remote.model.ThemeMode
import com.agy.remote.ui.WindowPolicy
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.google.android.material.snackbar.Snackbar

/**
 * Native Settings Bottom Sheet (UI_SPEC §3.6, ADR-005 §4 & §6).
 *
 * Covers:
 * - Display & Zoom (Theme, Text Zoom 85/100/115/130, Immersive, Pull-to-Refresh, Restore Last Bookmark)
 * - Screen & Privacy (Keep Screen On FLAG_KEEP_SCREEN_ON, Privacy Shield FLAG_SECURE)
 * - Auth & Session Data (Custom Tabs fallback, Clear Cache vs Reset All Data with confirmation)
 * - Device Diagnostics (App version, Android API level, WebView package/version + outdated warning)
 */
class SettingsBottomSheet : BottomSheetDialogFragment() {

    private var _binding: SheetSettingsBinding? = null
    private val binding get() = _binding!!

    private var hostCallback: SheetHostCallback? = null
    private var bindingUi: Boolean = false

    fun bindHost(callback: SheetHostCallback) {
        hostCallback = callback
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = SheetSettingsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val host = hostCallback
        if (host == null) {
            dismissAllowingStateLoss()
            return
        }

        renderSettings(host.currentSettings())
        renderDiagnostics()
        setupListeners()
    }

    override fun onStart() {
        super.onStart()
        val host = hostCallback ?: return
        WindowPolicy.applyPrivacyShield(dialog?.window, host.currentSettings().privacyShield)
        applyResponsiveSheetWidth()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    private fun applyResponsiveSheetWidth() {
        val maxWidth = resources.getDimensionPixelSize(R.dimen.productivity_sheet_max_width)
        if (maxWidth > 0) {
            dialog?.window?.setLayout(maxWidth, ViewGroup.LayoutParams.WRAP_CONTENT)
        }
    }

    private fun renderSettings(settings: AppSettings) {
        bindingUi = true
        when (settings.themeMode) {
            ThemeMode.SYSTEM -> binding.chipGroupTheme.check(R.id.chipThemeSystem)
            ThemeMode.LIGHT -> binding.chipGroupTheme.check(R.id.chipThemeLight)
            ThemeMode.DARK -> binding.chipGroupTheme.check(R.id.chipThemeDark)
        }

        when (settings.textZoom) {
            85 -> binding.chipGroupZoom.check(R.id.chipZoom85)
            115 -> binding.chipGroupZoom.check(R.id.chipZoom115)
            130 -> binding.chipGroupZoom.check(R.id.chipZoom130)
            else -> binding.chipGroupZoom.check(R.id.chipZoom100)
        }

        binding.switchImmersiveMode.isChecked = settings.immersiveMode
        binding.switchPullToRefresh.isChecked = settings.pullToRefresh
        binding.switchRestoreLastBookmark.isChecked = settings.restoreLastBookmark
        binding.switchKeepScreenOn.isChecked = settings.keepScreenOn
        binding.switchPrivacyShield.isChecked = settings.privacyShield
        bindingUi = false
    }

    private fun renderDiagnostics() {
        val host = hostCallback ?: return
        val diag = host.currentDiagnostics()

        binding.txtDiagAppVersion.text =
            getString(R.string.productivity_settings_diag_app, diag.appVersionName)
        binding.txtDiagApiLevel.text =
            getString(R.string.productivity_settings_diag_api, diag.androidApiLevel)

        if (!diag.webViewPackageName.isNullOrBlank() && !diag.webViewVersionName.isNullOrBlank()) {
            binding.txtDiagWebViewVersion.text = getString(
                R.string.productivity_settings_diag_webview,
                diag.webViewPackageName,
                diag.webViewVersionName
            )
        } else {
            binding.txtDiagWebViewVersion.setText(R.string.productivity_settings_diag_webview_unknown)
        }

        binding.txtDiagWebViewOutdated.visibility =
            if (diag.isWebViewOutdated) View.VISIBLE else View.GONE
    }

    private fun setupListeners() {
        binding.chipGroupTheme.setOnCheckedStateChangeListener { _, checkedIds ->
            if (bindingUi || checkedIds.isEmpty()) return@setOnCheckedStateChangeListener
            val mode = when (checkedIds.first()) {
                R.id.chipThemeLight -> ThemeMode.LIGHT
                R.id.chipThemeDark -> ThemeMode.DARK
                else -> ThemeMode.SYSTEM
            }
            hostCallback?.onUpdateSettings(
                transform = { it.copy(themeMode = mode) },
                feedbackMessage = getString(R.string.productivity_settings_theme_applied_notice)
            )
        }

        binding.chipGroupZoom.setOnCheckedStateChangeListener { _, checkedIds ->
            if (bindingUi || checkedIds.isEmpty()) return@setOnCheckedStateChangeListener
            val zoom = when (checkedIds.first()) {
                R.id.chipZoom85 -> 85
                R.id.chipZoom115 -> 115
                R.id.chipZoom130 -> 130
                else -> 100
            }
            hostCallback?.onUpdateSettings(transform = { it.copy(textZoom = zoom) })
        }

        binding.switchImmersiveMode.setOnCheckedChangeListener { _, isChecked ->
            if (bindingUi) return@setOnCheckedChangeListener
            hostCallback?.onUpdateSettings(transform = { it.copy(immersiveMode = isChecked) })
        }

        binding.switchPullToRefresh.setOnCheckedChangeListener { _, isChecked ->
            if (bindingUi) return@setOnCheckedChangeListener
            hostCallback?.onUpdateSettings(transform = { it.copy(pullToRefresh = isChecked) })
        }

        binding.switchRestoreLastBookmark.setOnCheckedChangeListener { _, isChecked ->
            if (bindingUi) return@setOnCheckedChangeListener
            hostCallback?.onUpdateSettings(transform = { it.copy(restoreLastBookmark = isChecked) })
        }

        binding.switchKeepScreenOn.setOnCheckedChangeListener { _, isChecked ->
            if (bindingUi) return@setOnCheckedChangeListener
            hostCallback?.onUpdateSettings(transform = { it.copy(keepScreenOn = isChecked) })
        }

        binding.switchPrivacyShield.setOnCheckedChangeListener { _, isChecked ->
            if (bindingUi) return@setOnCheckedChangeListener
            WindowPolicy.applyPrivacyShield(dialog?.window, isChecked)
            hostCallback?.onUpdateSettings(transform = { it.copy(privacyShield = isChecked) })
        }

        binding.btnSettingsOpenBrowser.setOnClickListener {
            val opened = hostCallback?.onOpenRemoteInBrowser() == true
            if (opened) {
                dismissAllowingStateLoss()
            } else {
                showSheetMessage(getString(R.string.productivity_settings_open_browser_failed))
            }
        }

        binding.btnSettingsClearCache.setOnClickListener { button ->
            button.isEnabled = false
            hostCallback?.onClearCacheRequested()
            showSheetMessage(getString(R.string.productivity_settings_clear_cache_done))
            button.postDelayed({ button.isEnabled = true }, 600L)
        }

        binding.btnSettingsResetAll.setOnClickListener {
            showResetAllConfirmationDialog()
        }
    }

    private fun showResetAllConfirmationDialog() {
        val host = hostCallback ?: return
        val alertDialog = AlertDialog.Builder(requireContext())
            .setTitle(R.string.productivity_settings_reset_confirm_title)
            .setMessage(R.string.productivity_settings_reset_confirm_message)
            .setPositiveButton(R.string.productivity_settings_reset_confirm_positive) { _, _ ->
                host.onResetAllDataRequested()
                dismissAllowingStateLoss()
            }
            .setNegativeButton(R.string.productivity_action_cancel, null)
            .create()

        alertDialog.setOnShowListener {
            WindowPolicy.applyPrivacyShield(alertDialog.window, host.currentSettings().privacyShield)
        }
        alertDialog.show()
    }

    private fun showSheetMessage(message: String) {
        val root = _binding?.root ?: return
        Snackbar.make(root, message, Snackbar.LENGTH_SHORT).show()
    }

    companion object {
        const val TAG = "SettingsBottomSheet"
    }
}
