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
import com.agy.remote.data.BookmarkUrlValidator
import com.agy.remote.databinding.SheetSessionBookmarkItemBinding
import com.agy.remote.databinding.SheetSessionBookmarksBinding
import com.agy.remote.model.Bookmark
import com.agy.remote.model.StoreResult
import com.agy.remote.ui.WindowPolicy
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.google.android.material.snackbar.Snackbar
import kotlinx.coroutines.launch
import java.util.UUID

/**
 * Session Bookmarks Bottom Sheet (UI_SPEC §3.4, ADR-005 §3).
 *
 * - Validates current URL strictly via [BookmarkUrlValidator] before enabling Save.
 * - Disables Save with clear helper text when outside `https://antigravity.google.com/remote`.
 * - Deleting a bookmark never interrupts or reloads the active WebView session.
 */
class SessionBookmarksBottomSheet : BottomSheetDialogFragment() {

    private var _binding: SheetSessionBookmarksBinding? = null
    private val binding get() = _binding!!

    private var hostCallback: SheetHostCallback? = null
    private lateinit var adapter: BookmarksAdapter
    private var cachedBookmarks: List<Bookmark> = emptyList()

    fun bindHost(callback: SheetHostCallback) {
        hostCallback = callback
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = SheetSessionBookmarksBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        if (hostCallback == null) {
            dismissAllowingStateLoss()
            return
        }

        adapter = BookmarksAdapter(
            onOpen = { bookmark -> handleOpenBookmark(bookmark) },
            onDelete = { bookmark -> confirmDeleteBookmark(bookmark) }
        )

        binding.recyclerBookmarks.layoutManager = LinearLayoutManager(requireContext())
        binding.recyclerBookmarks.adapter = adapter
        binding.btnSaveCurrentBookmark.setOnClickListener { handleSaveCurrentSession() }

        reloadBookmarks()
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

    fun refreshCurrentUrlState() {
        if (_binding != null) {
            bindCurrentSessionCard()
        }
    }

    private fun applyResponsiveSheetWidth() {
        val maxWidth = resources.getDimensionPixelSize(R.dimen.productivity_sheet_max_width)
        if (maxWidth > 0) {
            dialog?.window?.setLayout(maxWidth, ViewGroup.LayoutParams.WRAP_CONTENT)
        }
    }

    private fun reloadBookmarks() {
        val host = hostCallback ?: return
        binding.progressBookmarksLoading.visibility = View.VISIBLE
        viewLifecycleOwner.lifecycleScope.launch {
            val loaded = host.loadBookmarks()
            if (_binding == null) return@launch

            cachedBookmarks = loaded
            binding.progressBookmarksLoading.visibility = View.GONE
            binding.txtBookmarksCorruptionNotice.visibility =
                if (host.currentStorageHealth().bookmarksCorrupted ||
                    host.currentStorageHealth().schemaMismatch
                ) {
                    View.VISIBLE
                } else {
                    View.GONE
                }

            adapter.submitList(loaded)
            binding.emptyBookmarksState.visibility =
                if (loaded.isEmpty()) View.VISIBLE else View.GONE
            bindCurrentSessionCard()
        }
    }

    private fun bindCurrentSessionCard() {
        val host = hostCallback ?: return
        val rawUrl = host.currentBookmarkableUrl()
        val validation = BookmarkUrlValidator.validate(rawUrl)

        if (validation is BookmarkUrlValidator.Result.Valid) {
            val canonical = validation.canonicalUrl
            val alreadySaved = cachedBookmarks.any { it.url == canonical }

            binding.txtCurrentSessionUrl.visibility = View.VISIBLE
            binding.txtCurrentSessionUrl.text = canonical
            binding.txtBookmarkUrlWarning.visibility = View.GONE
            binding.txtBookmarkAlreadySavedBadge.visibility =
                if (alreadySaved) View.VISIBLE else View.GONE
            binding.bookmarkSaveFormRow.visibility = View.VISIBLE
            binding.btnSaveCurrentBookmark.isEnabled = !alreadySaved
            binding.inputBookmarkTitle.isEnabled = !alreadySaved

            if (binding.inputBookmarkTitle.text.isNullOrBlank()) {
                val suggested = suggestTitleFromUrl(canonical)
                binding.inputBookmarkTitle.setText(suggested)
            }
        } else {
            binding.txtCurrentSessionUrl.visibility = View.GONE
            binding.txtBookmarkAlreadySavedBadge.visibility = View.GONE
            binding.txtBookmarkUrlWarning.visibility = View.VISIBLE
            binding.bookmarkSaveFormRow.visibility = View.GONE
            binding.btnSaveCurrentBookmark.isEnabled = false
        }
    }

    private fun handleSaveCurrentSession() {
        val host = hostCallback ?: return
        val rawUrl = host.currentBookmarkableUrl()
        val validation = BookmarkUrlValidator.validate(rawUrl)
        if (validation !is BookmarkUrlValidator.Result.Valid) {
            bindCurrentSessionCard()
            return
        }

        val title = binding.inputBookmarkTitle.text?.toString()?.trim().orEmpty()
        if (title.isEmpty() || title.length > Bookmark.MAX_TITLE_LENGTH) {
            binding.layoutBookmarkTitle.error = "Judul wajib 1–${Bookmark.MAX_TITLE_LENGTH} karakter"
            return
        }
        binding.layoutBookmarkTitle.error = null

        val candidate = Bookmark(
            id = UUID.randomUUID().toString(),
            title = title,
            url = validation.canonicalUrl,
            createdAtEpochMs = System.currentTimeMillis()
        )

        viewLifecycleOwner.lifecycleScope.launch {
            val result = host.saveBookmark(candidate)
            if (_binding == null) return@launch
            when (result) {
                is StoreResult.Success -> {
                    binding.inputBookmarkTitle.setText("")
                    reloadBookmarks()
                    showSheetMessage(getString(R.string.productivity_bookmarks_saved))
                }
                is StoreResult.Duplicate -> {
                    reloadBookmarks()
                    showSheetMessage(result.reason)
                }
                is StoreResult.InvalidInput -> {
                    binding.layoutBookmarkTitle.error = result.reason
                }
                is StoreResult.LimitReached -> {
                    showSheetMessage(result.reason)
                }
                is StoreResult.PersistenceFailure -> {
                    showSheetMessage(result.reason)
                }
                else -> {
                    showSheetMessage("Gagal menyimpan bookmark.")
                }
            }
        }
    }

    private fun handleOpenBookmark(bookmark: Bookmark) {
        val host = hostCallback ?: return
        if (host.onOpenBookmarkRequested(bookmark)) {
            dismissAllowingStateLoss()
        } else {
            showSheetMessage(getString(R.string.productivity_bookmarks_open_failed))
        }
    }

    private fun confirmDeleteBookmark(bookmark: Bookmark) {
        val host = hostCallback ?: return
        val alertDialog = AlertDialog.Builder(requireContext())
            .setTitle(R.string.productivity_bookmarks_delete_confirm_title)
            .setMessage(getString(R.string.productivity_bookmarks_delete_confirm_message, bookmark.title))
            .setPositiveButton(R.string.productivity_action_delete) { _, _ ->
                viewLifecycleOwner.lifecycleScope.launch {
                    val result = host.deleteBookmark(bookmark.id)
                    if (_binding == null) return@launch
                    if (result is StoreResult.Success) {
                        reloadBookmarks()
                        showSheetMessage(getString(R.string.productivity_bookmarks_deleted))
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

    private fun suggestTitleFromUrl(canonicalUrl: String): String {
        val suffix = canonicalUrl.removePrefix(BookmarkUrlValidator.REMOTE_HOME_URL).trim('/')
        return if (suffix.isEmpty()) {
            "AGY Remote Beranda"
        } else {
            "Sesi $suffix".take(Bookmark.MAX_TITLE_LENGTH)
        }
    }

    private fun showSheetMessage(message: String) {
        val root = _binding?.root ?: return
        Snackbar.make(root, message, Snackbar.LENGTH_SHORT).show()
    }

    private class BookmarksAdapter(
        private val onOpen: (Bookmark) -> Unit,
        private val onDelete: (Bookmark) -> Unit
    ) : RecyclerView.Adapter<BookmarksAdapter.ViewHolder>() {

        private val items = mutableListOf<Bookmark>()

        fun submitList(newItems: List<Bookmark>) {
            items.clear()
            items.addAll(newItems)
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
            val binding = SheetSessionBookmarkItemBinding.inflate(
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
            private val itemBinding: SheetSessionBookmarkItemBinding
        ) : RecyclerView.ViewHolder(itemBinding.root) {
            fun bind(bookmark: Bookmark) {
                itemBinding.txtBookmarkTitle.text = bookmark.title
                itemBinding.txtBookmarkUrl.text = bookmark.url
                itemBinding.bookmarkItemRoot.setOnClickListener { onOpen(bookmark) }
                itemBinding.btnBookmarkDelete.setOnClickListener { onDelete(bookmark) }
            }
        }
    }

    companion object {
        const val TAG = "SessionBookmarksBottomSheet"
    }
}
