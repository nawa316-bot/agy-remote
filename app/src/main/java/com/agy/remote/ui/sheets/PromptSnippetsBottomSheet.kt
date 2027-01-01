package com.agy.remote.ui.sheets

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.appcompat.app.AlertDialog
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.agy.remote.R
import com.agy.remote.databinding.SheetPromptSnippetEditorBinding
import com.agy.remote.databinding.SheetPromptSnippetItemBinding
import com.agy.remote.databinding.SheetPromptSnippetsBinding
import com.agy.remote.model.Snippet
import com.agy.remote.model.StoreResult
import com.agy.remote.ui.ClipboardHelper
import com.agy.remote.ui.PresetSnippetsProvider
import com.agy.remote.ui.WindowPolicy
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.google.android.material.snackbar.Snackbar
import kotlinx.coroutines.launch
import java.util.UUID

/**
 * Prompt Snippets CRUD + 1-tap Copy Bottom Sheet (UI_SPEC §3.3, ADR-005 §1 & §4).
 *
 * - Displays read-only built-in presets plus user custom snippets.
 * - Copy uses Android ClipboardManager on explicit tap only (no JS injection / auto-send).
 * - Applies FLAG_SECURE when Privacy Shield is active and enforces responsive maxWidth.
 */
class PromptSnippetsBottomSheet : BottomSheetDialogFragment() {

    private var _binding: SheetPromptSnippetsBinding? = null
    private val binding get() = _binding!!

    private var hostCallback: SheetHostCallback? = null
    private lateinit var adapter: SnippetsAdapter

    fun bindHost(callback: SheetHostCallback) {
        hostCallback = callback
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = SheetPromptSnippetsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        if (hostCallback == null) {
            dismissAllowingStateLoss()
            return
        }

        adapter = SnippetsAdapter(
            onCopy = { snippet -> handleCopySnippet(snippet) },
            onDuplicatePreset = { preset -> showSnippetEditorDialog(existing = null, seedFromPreset = preset) },
            onEdit = { snippet -> showSnippetEditorDialog(existing = snippet, seedFromPreset = null) },
            onDelete = { snippet -> confirmDeleteSnippet(snippet) }
        )

        binding.recyclerSnippets.layoutManager = LinearLayoutManager(requireContext())
        binding.recyclerSnippets.adapter = adapter
        binding.btnAddSnippet.setOnClickListener {
            showSnippetEditorDialog(existing = null, seedFromPreset = null)
        }

        reloadSnippets()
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

    private fun reloadSnippets() {
        val host = hostCallback ?: return
        binding.progressSnippetsLoading.visibility = View.VISIBLE
        viewLifecycleOwner.lifecycleScope.launch {
            val presets = PresetSnippetsProvider.loadPresets(requireContext())
            val custom = host.loadCustomSnippets()
            if (_binding == null) return@launch

            binding.progressSnippetsLoading.visibility = View.GONE
            binding.txtSnippetsCorruptionNotice.visibility =
                if (host.currentStorageHealth().snippetsCorrupted ||
                    host.currentStorageHealth().schemaMismatch
                ) {
                    View.VISIBLE
                } else {
                    View.GONE
                }

            adapter.submitList(custom + presets)
            binding.emptyCustomSnippetsNotice.visibility =
                if (custom.isEmpty()) View.VISIBLE else View.GONE
        }
    }

    private fun handleCopySnippet(snippet: Snippet) {
        val outcome = ClipboardHelper.copyPlainText(
            context = requireContext(),
            label = snippet.title,
            text = snippet.text,
            markSensitive = false
        )
        if (outcome.copied) {
            if (outcome.shouldShowFallbackConfirmation) {
                hostCallback?.onSnippetCopiedFeedback(
                    getString(R.string.productivity_snippets_copied_toast)
                )
            }
            dismissAllowingStateLoss()
        } else {
            showSheetMessage(getString(R.string.productivity_snippets_copy_failed))
        }
    }

    private fun showSnippetEditorDialog(existing: Snippet?, seedFromPreset: Snippet?) {
        val host = hostCallback ?: return
        val editorBinding = SheetPromptSnippetEditorBinding.inflate(layoutInflater)
        if (existing != null) {
            editorBinding.inputSnippetTitle.setText(existing.title)
            editorBinding.inputSnippetText.setText(existing.text)
        } else if (seedFromPreset != null) {
            editorBinding.inputSnippetTitle.setText(seedFromPreset.title)
            editorBinding.inputSnippetText.setText(seedFromPreset.text)
        }

        val dialogTitle = if (existing != null) {
            R.string.productivity_snippets_dialog_edit_title
        } else {
            R.string.productivity_snippets_dialog_add_title
        }

        val alertDialog = AlertDialog.Builder(requireContext())
            .setTitle(dialogTitle)
            .setView(editorBinding.root)
            .setPositiveButton(R.string.productivity_action_save, null)
            .setNegativeButton(R.string.productivity_action_cancel, null)
            .create()

        alertDialog.setOnShowListener {
            WindowPolicy.applyPrivacyShield(alertDialog.window, host.currentSettings().privacyShield)
            alertDialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val title = editorBinding.inputSnippetTitle.text?.toString()?.trim().orEmpty()
                val text = editorBinding.inputSnippetText.text?.toString()?.trim().orEmpty()

                var hasError = false
                if (title.isEmpty() || title.length > Snippet.MAX_TITLE_LENGTH) {
                    editorBinding.layoutSnippetTitle.error =
                        "Judul wajib 1–${Snippet.MAX_TITLE_LENGTH} karakter"
                    hasError = true
                } else {
                    editorBinding.layoutSnippetTitle.error = null
                }

                if (text.isEmpty() || text.length > Snippet.MAX_TEXT_LENGTH) {
                    editorBinding.layoutSnippetText.error =
                        "Isi prompt wajib 1–${Snippet.MAX_TEXT_LENGTH} karakter"
                    hasError = true
                } else {
                    editorBinding.layoutSnippetText.error = null
                }

                if (hasError) return@setOnClickListener

                val candidate = Snippet(
                    id = existing?.id ?: UUID.randomUUID().toString(),
                    title = title,
                    text = text,
                    updatedAtEpochMs = System.currentTimeMillis(),
                    isPreset = false
                )

                viewLifecycleOwner.lifecycleScope.launch {
                    val result = host.saveCustomSnippet(candidate)
                    if (_binding == null) return@launch
                    when (result) {
                        is StoreResult.Success -> {
                            alertDialog.dismiss()
                            reloadSnippets()
                            showSheetMessage(getString(R.string.productivity_snippets_saved))
                        }
                        is StoreResult.InvalidInput -> {
                            editorBinding.layoutSnippetText.error = result.reason
                        }
                        is StoreResult.LimitReached -> {
                            editorBinding.layoutSnippetText.error = result.reason
                        }
                        is StoreResult.PersistenceFailure -> {
                            editorBinding.layoutSnippetText.error = result.reason
                        }
                        else -> {
                            editorBinding.layoutSnippetText.error = "Tidak dapat menyimpan snippet."
                        }
                    }
                }
            }
        }
        alertDialog.show()
    }

    private fun confirmDeleteSnippet(snippet: Snippet) {
        val host = hostCallback ?: return
        val alertDialog = AlertDialog.Builder(requireContext())
            .setTitle(R.string.productivity_snippets_delete_confirm_title)
            .setMessage(getString(R.string.productivity_snippets_delete_confirm_message, snippet.title))
            .setPositiveButton(R.string.productivity_action_delete) { _, _ ->
                viewLifecycleOwner.lifecycleScope.launch {
                    val result = host.deleteCustomSnippet(snippet.id)
                    if (_binding == null) return@launch
                    if (result is StoreResult.Success) {
                        reloadSnippets()
                        showSheetMessage(getString(R.string.productivity_snippets_deleted))
                    } else if (result is StoreResult.PersistenceFailure) {
                        showSheetMessage(result.reason)
                    }
                }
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

    private class SnippetsAdapter(
        private val onCopy: (Snippet) -> Unit,
        private val onDuplicatePreset: (Snippet) -> Unit,
        private val onEdit: (Snippet) -> Unit,
        private val onDelete: (Snippet) -> Unit
    ) : RecyclerView.Adapter<SnippetsAdapter.ViewHolder>() {

        private val items = mutableListOf<Snippet>()

        fun submitList(newItems: List<Snippet>) {
            items.clear()
            items.addAll(newItems)
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
            val binding = SheetPromptSnippetItemBinding.inflate(
                LayoutInflater.from(parent.context),
                parent,
                false
            )
            return ViewHolder(binding)
        }

        override fun onBindViewHolder(holder: ViewHolder, position: Int) {
            holder.bind(items[position])
        }

        override fun getItemCount(): Int = items.size

        inner class ViewHolder(
            private val itemBinding: SheetPromptSnippetItemBinding
        ) : RecyclerView.ViewHolder(itemBinding.root) {
            fun bind(snippet: Snippet) {
                itemBinding.txtSnippetTitle.text = snippet.title
                itemBinding.txtSnippetBody.text = snippet.text

                itemBinding.txtSnippetPresetBadge.visibility =
                    if (snippet.isPreset) View.VISIBLE else View.GONE
                itemBinding.btnSnippetDuplicate.visibility =
                    if (snippet.isPreset) View.VISIBLE else View.GONE
                itemBinding.btnSnippetEdit.visibility =
                    if (snippet.isPreset) View.GONE else View.VISIBLE
                itemBinding.btnSnippetDelete.visibility =
                    if (snippet.isPreset) View.GONE else View.VISIBLE

                itemBinding.btnSnippetCopy.setOnClickListener { onCopy(snippet) }
                itemBinding.btnSnippetDuplicate.setOnClickListener { onDuplicatePreset(snippet) }
                itemBinding.btnSnippetEdit.setOnClickListener { onEdit(snippet) }
                itemBinding.btnSnippetDelete.setOnClickListener { onDelete(snippet) }
            }
        }
    }

    companion object {
        const val TAG = "PromptSnippetsBottomSheet"
    }
}
