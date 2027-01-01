package com.agy.remote.data

import com.agy.remote.model.AppSettings
import com.agy.remote.model.Bookmark
import com.agy.remote.model.Snippet
import com.agy.remote.model.StorageHealth
import com.agy.remote.model.StoreResult
import com.agy.remote.model.ThemeMode
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicLong

/**
 * Local persistence contract per ADR-005 §2.
 */
interface LocalStateRepository {
    suspend fun loadSettings(): AppSettings
    suspend fun saveSettings(value: AppSettings): StoreResult
    suspend fun listSnippets(): List<Snippet>
    suspend fun saveSnippet(value: Snippet): StoreResult
    suspend fun deleteSnippet(id: String): StoreResult
    suspend fun listBookmarks(): List<Bookmark>
    suspend fun saveBookmark(value: Bookmark): StoreResult
    suspend fun deleteBookmark(id: String): StoreResult
    suspend fun clearAll(): StoreResult
}

/**
 * Thread-safe, single-writer implementation of [LocalStateRepository] backed by [PreferenceStore].
 *
 * Guarantees per ADR-005:
 * - Serializes all read-modify-write operations via a single [Mutex] on [ioDispatcher].
 * - Generation guard prevents in-flight writers from resurrecting data after [clearAll].
 * - Preserves newer schema versions (`schema_version > CURRENT_SCHEMA_VERSION`) without destructive overwrite.
 * - Preserves corrupted JSON without crashing or leaking payload; reports status via [storageHealth].
 * - Cleans up orphan `last_bookmark_id` references safely (fallback to HOME).
 * - Enforces item limits, character limits, canonical bookmark deduplication, and UTF-8 byte caps.
 */
class DefaultLocalStateRepository(
    private val store: PreferenceStore,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) : LocalStateRepository {

    private val writerMutex = Mutex()
    private val generation = AtomicLong(0L)

    @Volatile
    private var lastHealth: StorageHealth = StorageHealth()

    fun storageHealth(): StorageHealth = lastHealth

    /**
     * Lightweight synchronous snapshot for early startup window flags (Privacy Shield / Keep Screen On)
     * before sensitive WebView content becomes visible (ADR-002 §2, ADR-005 §2).
     */
    fun loadStartupWindowSnapshotSync(): AppSettings {
        val storedVersion = readStoredSchemaVersion()
        val themeMode = ThemeMode.fromStorage(
            store.getString(AppSettings.KEY_THEME_MODE, ThemeMode.SYSTEM.storageValue)
        ) ?: ThemeMode.SYSTEM
        val rawZoom = store.getInt(AppSettings.KEY_TEXT_ZOOM, AppSettings.DEFAULT_TEXT_ZOOM)
        val safeZoom = if (rawZoom in AppSettings.ALLOWED_TEXT_ZOOMS) rawZoom else AppSettings.DEFAULT_TEXT_ZOOM

        return AppSettings(
            schemaVersion = storedVersion,
            themeMode = themeMode,
            textZoom = safeZoom,
            pullToRefresh = store.getBoolean(AppSettings.KEY_PULL_TO_REFRESH, false),
            immersiveMode = store.getBoolean(AppSettings.KEY_IMMERSIVE_MODE, false),
            keepScreenOn = store.getBoolean(AppSettings.KEY_KEEP_SCREEN_ON, false),
            privacyShield = store.getBoolean(AppSettings.KEY_PRIVACY_SHIELD, false),
            quickPillCollapsed = store.getBoolean(AppSettings.KEY_QUICK_PILL_COLLAPSED, true),
            quickPillXFraction = AppSettings.clampFraction(
                store.getFloat(AppSettings.KEY_QUICK_PILL_X_FRACTION, AppSettings.DEFAULT_PILL_X_FRACTION),
                AppSettings.DEFAULT_PILL_X_FRACTION
            ),
            quickPillYFraction = AppSettings.clampFraction(
                store.getFloat(AppSettings.KEY_QUICK_PILL_Y_FRACTION, AppSettings.DEFAULT_PILL_Y_FRACTION),
                AppSettings.DEFAULT_PILL_Y_FRACTION
            ),
            restoreLastBookmark = store.getBoolean(AppSettings.KEY_RESTORE_LAST_BOOKMARK, false),
            lastBookmarkId = store.getString(AppSettings.KEY_LAST_BOOKMARK_ID, null)?.takeIf { it.isNotBlank() }
        )
    }

    override suspend fun loadSettings(): AppSettings = withContext(ioDispatcher) {
        writerMutex.withLock {
            loadSettingsLocked()
        }
    }

    override suspend fun saveSettings(value: AppSettings): StoreResult = withContext(ioDispatcher) {
        val capturedGen = generation.get()
        writerMutex.withLock {
            if (isNewerSchemaLocked()) {
                return@withLock StoreResult.PersistenceFailure(
                    "Versi skema penyimpanan lebih baru dari aplikasi ini; penulisan dibatalkan."
                )
            }
            if (value.textZoom !in AppSettings.ALLOWED_TEXT_ZOOMS) {
                return@withLock StoreResult.InvalidInput(
                    "Preset zoom tidak valid: ${value.textZoom}."
                )
            }
            if (value.quickPillXFraction.isNaN() || value.quickPillXFraction.isInfinite() ||
                value.quickPillYFraction.isNaN() || value.quickPillYFraction.isInfinite()
            ) {
                return@withLock StoreResult.InvalidInput("Posisi Quick Pill tidak valid.")
            }

            val clampedX = value.quickPillXFraction.coerceIn(0.0f, 1.0f)
            val clampedY = value.quickPillYFraction.coerceIn(0.0f, 1.0f)

            val validLastBookmarkId = value.lastBookmarkId?.trim()?.takeIf { candidateId ->
                candidateId.isNotEmpty() && decodeBookmarksLocked().items.any { it.id == candidateId }
            }

            if (capturedGen != generation.get()) {
                return@withLock StoreResult.PersistenceFailure("Operasi penyimpanan dibatalkan karena reset.")
            }

            val committed = store.edit { editor ->
                editor.putInt(AppSettings.KEY_SCHEMA_VERSION, AppSettings.CURRENT_SCHEMA_VERSION)
                editor.putString(AppSettings.KEY_THEME_MODE, value.themeMode.storageValue)
                editor.putInt(AppSettings.KEY_TEXT_ZOOM, value.textZoom)
                editor.putBoolean(AppSettings.KEY_PULL_TO_REFRESH, value.pullToRefresh)
                editor.putBoolean(AppSettings.KEY_IMMERSIVE_MODE, value.immersiveMode)
                editor.putBoolean(AppSettings.KEY_KEEP_SCREEN_ON, value.keepScreenOn)
                editor.putBoolean(AppSettings.KEY_PRIVACY_SHIELD, value.privacyShield)
                editor.putBoolean(AppSettings.KEY_QUICK_PILL_COLLAPSED, value.quickPillCollapsed)
                editor.putFloat(AppSettings.KEY_QUICK_PILL_X_FRACTION, clampedX)
                editor.putFloat(AppSettings.KEY_QUICK_PILL_Y_FRACTION, clampedY)
                editor.putBoolean(AppSettings.KEY_RESTORE_LAST_BOOKMARK, value.restoreLastBookmark)
                editor.putString(AppSettings.KEY_LAST_BOOKMARK_ID, validLastBookmarkId)
            }
            if (committed) StoreResult.Success
            else StoreResult.PersistenceFailure("Gagal menyimpan pengaturan ke penyimpanan lokal.")
        }
    }

    override suspend fun listSnippets(): List<Snippet> = withContext(ioDispatcher) {
        writerMutex.withLock {
            decodeSnippetsLocked().items
        }
    }

    override suspend fun saveSnippet(value: Snippet): StoreResult = withContext(ioDispatcher) {
        val capturedGen = generation.get()
        writerMutex.withLock {
            if (isNewerSchemaLocked()) {
                return@withLock StoreResult.PersistenceFailure(
                    "Versi skema penyimpanan lebih baru dari aplikasi ini."
                )
            }
            if (value.isPreset || value.id.trim().startsWith(Snippet.PRESET_ID_PREFIX)) {
                return@withLock StoreResult.InvalidInput("Snippet preset bersifat read-only.")
            }

            val id = value.id.trim()
            val title = value.title.trim()
            val text = value.text.trim()

            if (id.isEmpty()) {
                return@withLock StoreResult.InvalidInput("ID snippet tidak boleh kosong.")
            }
            if (title.length !in Snippet.MIN_TITLE_LENGTH..Snippet.MAX_TITLE_LENGTH) {
                return@withLock StoreResult.InvalidInput(
                    "Judul snippet harus ${Snippet.MIN_TITLE_LENGTH}–${Snippet.MAX_TITLE_LENGTH} karakter."
                )
            }
            if (text.length !in Snippet.MIN_TEXT_LENGTH..Snippet.MAX_TEXT_LENGTH) {
                return@withLock StoreResult.InvalidInput(
                    "Isi snippet harus ${Snippet.MIN_TEXT_LENGTH}–${Snippet.MAX_TEXT_LENGTH} karakter."
                )
            }
            if (value.updatedAtEpochMs < 0L) {
                return@withLock StoreResult.InvalidInput("Timestamp snippet tidak valid.")
            }

            val decoded = decodeSnippetsLocked()
            if (decoded.corrupted) {
                return@withLock StoreResult.PersistenceFailure(
                    "Data snippet lokal rusak; pulihkan atau hapus data terlebih dahulu."
                )
            }

            val current = decoded.items.toMutableList()
            val existingIndex = current.indexOfFirst { it.id == id }
            val normalized = Snippet(
                id = id,
                title = title,
                text = text,
                updatedAtEpochMs = value.updatedAtEpochMs,
                isPreset = false
            )

            if (existingIndex >= 0) {
                current[existingIndex] = normalized
            } else {
                if (current.size >= Snippet.MAX_CUSTOM_SNIPPETS) {
                    return@withLock StoreResult.LimitReached(
                        maxItems = Snippet.MAX_CUSTOM_SNIPPETS,
                        reason = "Maksimal ${Snippet.MAX_CUSTOM_SNIPPETS} snippet kustom tercapai."
                    )
                }
                current.add(0, normalized)
            }

            val encoded = LocalJsonCodec.encodeSnippets(current)
            val utf8Bytes = encoded.toByteArray(Charsets.UTF_8).size
            if (utf8Bytes > Snippet.MAX_JSON_BYTES) {
                return@withLock StoreResult.LimitReached(
                    maxItems = Snippet.MAX_CUSTOM_SNIPPETS,
                    reason = "Ukuran koleksi snippet melebihi batas 512 KiB."
                )
            }

            if (capturedGen != generation.get()) {
                return@withLock StoreResult.PersistenceFailure("Operasi penyimpanan dibatalkan karena reset.")
            }

            val committed = store.edit { editor ->
                editor.putInt(AppSettings.KEY_SCHEMA_VERSION, AppSettings.CURRENT_SCHEMA_VERSION)
                editor.putString(AppSettings.KEY_CUSTOM_SNIPPETS_JSON, encoded)
            }
            if (committed) StoreResult.Success
            else StoreResult.PersistenceFailure("Gagal menyimpan snippet ke penyimpanan lokal.")
        }
    }

    override suspend fun deleteSnippet(id: String): StoreResult = withContext(ioDispatcher) {
        val capturedGen = generation.get()
        writerMutex.withLock {
            if (isNewerSchemaLocked()) {
                return@withLock StoreResult.PersistenceFailure(
                    "Versi skema penyimpanan lebih baru dari aplikasi ini."
                )
            }
            val cleanId = id.trim()
            if (cleanId.isEmpty() || cleanId.startsWith(Snippet.PRESET_ID_PREFIX)) {
                return@withLock StoreResult.InvalidInput("Snippet preset tidak dapat dihapus.")
            }

            val decoded = decodeSnippetsLocked()
            if (decoded.corrupted) {
                return@withLock StoreResult.PersistenceFailure("Data snippet lokal rusak.")
            }

            val current = decoded.items.toMutableList()
            val removed = current.removeAll { it.id == cleanId }
            if (!removed) {
                return@withLock StoreResult.MissingItem(cleanId)
            }

            val encoded = LocalJsonCodec.encodeSnippets(current)
            if (capturedGen != generation.get()) {
                return@withLock StoreResult.PersistenceFailure("Operasi hapus dibatalkan karena reset.")
            }

            val committed = store.edit { editor ->
                editor.putInt(AppSettings.KEY_SCHEMA_VERSION, AppSettings.CURRENT_SCHEMA_VERSION)
                editor.putString(AppSettings.KEY_CUSTOM_SNIPPETS_JSON, encoded)
            }
            if (committed) StoreResult.Success
            else StoreResult.PersistenceFailure("Gagal menghapus snippet dari penyimpanan lokal.")
        }
    }

    override suspend fun listBookmarks(): List<Bookmark> = withContext(ioDispatcher) {
        writerMutex.withLock {
            decodeBookmarksLocked().items
        }
    }

    override suspend fun saveBookmark(value: Bookmark): StoreResult = withContext(ioDispatcher) {
        val capturedGen = generation.get()
        writerMutex.withLock {
            if (isNewerSchemaLocked()) {
                return@withLock StoreResult.PersistenceFailure(
                    "Versi skema penyimpanan lebih baru dari aplikasi ini."
                )
            }

            val id = value.id.trim()
            val title = value.title.trim()
            if (id.isEmpty()) {
                return@withLock StoreResult.InvalidInput("ID bookmark tidak boleh kosong.")
            }
            if (title.length !in Bookmark.MIN_TITLE_LENGTH..Bookmark.MAX_TITLE_LENGTH) {
                return@withLock StoreResult.InvalidInput(
                    "Judul bookmark harus ${Bookmark.MIN_TITLE_LENGTH}–${Bookmark.MAX_TITLE_LENGTH} karakter."
                )
            }
            if (value.createdAtEpochMs < 0L) {
                return@withLock StoreResult.InvalidInput("Timestamp bookmark tidak valid.")
            }

            val urlValidation = BookmarkUrlValidator.validate(value.url)
            if (urlValidation !is BookmarkUrlValidator.Result.Valid) {
                val reason = (urlValidation as BookmarkUrlValidator.Result.Invalid).reason
                return@withLock StoreResult.InvalidInput(reason)
            }
            val canonicalUrl = urlValidation.canonicalUrl

            val decoded = decodeBookmarksLocked()
            if (decoded.corrupted) {
                return@withLock StoreResult.PersistenceFailure(
                    "Data bookmark lokal rusak; pulihkan atau hapus data terlebih dahulu."
                )
            }

            val current = decoded.items.toMutableList()
            val duplicateByUrl = current.firstOrNull { it.url == canonicalUrl && it.id != id }
            if (duplicateByUrl != null) {
                return@withLock StoreResult.Duplicate(
                    existingId = duplicateByUrl.id,
                    reason = "URL sesi ini sudah tersimpan di Bookmarks."
                )
            }

            val existingIndex = current.indexOfFirst { it.id == id }
            val normalized = Bookmark(
                id = id,
                title = title,
                url = canonicalUrl,
                createdAtEpochMs = value.createdAtEpochMs
            )

            if (existingIndex >= 0) {
                current[existingIndex] = normalized
            } else {
                if (current.size >= Bookmark.MAX_BOOKMARKS) {
                    return@withLock StoreResult.LimitReached(
                        maxItems = Bookmark.MAX_BOOKMARKS,
                        reason = "Maksimal ${Bookmark.MAX_BOOKMARKS} bookmark tercapai."
                    )
                }
                current.add(0, normalized)
            }

            val encoded = LocalJsonCodec.encodeBookmarks(current)
            val utf8Bytes = encoded.toByteArray(Charsets.UTF_8).size
            if (utf8Bytes > Bookmark.MAX_JSON_BYTES) {
                return@withLock StoreResult.LimitReached(
                    maxItems = Bookmark.MAX_BOOKMARKS,
                    reason = "Ukuran koleksi bookmark melebihi batas 256 KiB."
                )
            }

            if (capturedGen != generation.get()) {
                return@withLock StoreResult.PersistenceFailure("Operasi penyimpanan dibatalkan karena reset.")
            }

            val committed = store.edit { editor ->
                editor.putInt(AppSettings.KEY_SCHEMA_VERSION, AppSettings.CURRENT_SCHEMA_VERSION)
                editor.putString(AppSettings.KEY_BOOKMARKS_JSON, encoded)
            }
            if (committed) StoreResult.Success
            else StoreResult.PersistenceFailure("Gagal menyimpan bookmark ke penyimpanan lokal.")
        }
    }

    override suspend fun deleteBookmark(id: String): StoreResult = withContext(ioDispatcher) {
        val capturedGen = generation.get()
        writerMutex.withLock {
            if (isNewerSchemaLocked()) {
                return@withLock StoreResult.PersistenceFailure(
                    "Versi skema penyimpanan lebih baru dari aplikasi ini."
                )
            }
            val cleanId = id.trim()
            if (cleanId.isEmpty()) {
                return@withLock StoreResult.InvalidInput("ID bookmark tidak valid.")
            }

            val decoded = decodeBookmarksLocked()
            if (decoded.corrupted) {
                return@withLock StoreResult.PersistenceFailure("Data bookmark lokal rusak.")
            }

            val current = decoded.items.toMutableList()
            val removed = current.removeAll { it.id == cleanId }
            if (!removed) {
                return@withLock StoreResult.MissingItem(cleanId)
            }

            val encoded = LocalJsonCodec.encodeBookmarks(current)
            val currentLastId = store.getString(AppSettings.KEY_LAST_BOOKMARK_ID, null)
            val shouldClearLastBookmark = currentLastId == cleanId

            if (capturedGen != generation.get()) {
                return@withLock StoreResult.PersistenceFailure("Operasi hapus dibatalkan karena reset.")
            }

            val committed = store.edit { editor ->
                editor.putInt(AppSettings.KEY_SCHEMA_VERSION, AppSettings.CURRENT_SCHEMA_VERSION)
                editor.putString(AppSettings.KEY_BOOKMARKS_JSON, encoded)
                if (shouldClearLastBookmark) {
                    editor.remove(AppSettings.KEY_LAST_BOOKMARK_ID)
                }
            }
            if (committed) StoreResult.Success
            else StoreResult.PersistenceFailure("Gagal menghapus bookmark dari penyimpanan lokal.")
        }
    }

    override suspend fun clearAll(): StoreResult = withContext(ioDispatcher) {
        // Bump generation immediately so any queued older writes abort before commit.
        generation.incrementAndGet()
        writerMutex.withLock {
            val cleared = store.clear()
            if (cleared) {
                lastHealth = StorageHealth()
                StoreResult.Success
            } else {
                StoreResult.PersistenceFailure("Gagal menghapus seluruh data lokal.")
            }
        }
    }

    /**
     * Resolves the startup bookmark URL if `restoreLastBookmark` is enabled and `lastBookmarkId`
     * still points to a valid bookmark; otherwise returns null (fallback to HOME).
     */
    suspend fun resolveStartupBookmarkUrl(): String? = withContext(ioDispatcher) {
        writerMutex.withLock {
            val settings = loadSettingsLocked()
            if (!settings.restoreLastBookmark) return@withLock null
            val targetId = settings.lastBookmarkId ?: return@withLock null
            val bookmark = decodeBookmarksLocked().items.firstOrNull { it.id == targetId }
                ?: return@withLock null
            val validated = BookmarkUrlValidator.validate(bookmark.url)
            (validated as? BookmarkUrlValidator.Result.Valid)?.canonicalUrl
        }
    }

    private fun loadSettingsLocked(): AppSettings {
        val storedVersion = readStoredSchemaVersion()
        val schemaMismatch = storedVersion > AppSettings.CURRENT_SCHEMA_VERSION
        val bookmarksDecoded = decodeBookmarksLocked()

        val rawLastId = store.getString(AppSettings.KEY_LAST_BOOKMARK_ID, null)?.trim()
        val validLastId = if (!rawLastId.isNullOrEmpty() &&
            bookmarksDecoded.items.any { it.id == rawLastId }
        ) {
            rawLastId
        } else {
            // Clean up orphan reference when schema is compatible and bookmarks JSON is not corrupted
            if (!rawLastId.isNullOrEmpty() && !schemaMismatch && !bookmarksDecoded.corrupted) {
                store.edit { it.remove(AppSettings.KEY_LAST_BOOKMARK_ID) }
            }
            null
        }

        lastHealth = lastHealth.copy(
            schemaMismatch = schemaMismatch,
            storedSchemaVersion = storedVersion
        )

        val base = loadStartupWindowSnapshotSync()
        return base.copy(
            schemaVersion = storedVersion,
            lastBookmarkId = validLastId
        )
    }

    private fun decodeSnippetsLocked(): LocalJsonCodec.DecodeResult<Snippet> {
        val raw = store.getString(AppSettings.KEY_CUSTOM_SNIPPETS_JSON, null)
        val result = LocalJsonCodec.decodeSnippets(raw)
        lastHealth = lastHealth.copy(
            snippetsCorrupted = result.corrupted,
            skippedInvalidSnippets = result.skippedInvalidCount
        )
        return result
    }

    private fun decodeBookmarksLocked(): LocalJsonCodec.DecodeResult<Bookmark> {
        val raw = store.getString(AppSettings.KEY_BOOKMARKS_JSON, null)
        val result = LocalJsonCodec.decodeBookmarks(raw)
        lastHealth = lastHealth.copy(
            bookmarksCorrupted = result.corrupted,
            skippedInvalidBookmarks = result.skippedInvalidCount
        )
        return result
    }

    private fun readStoredSchemaVersion(): Int {
        return if (store.contains(AppSettings.KEY_SCHEMA_VERSION)) {
            store.getInt(AppSettings.KEY_SCHEMA_VERSION, AppSettings.CURRENT_SCHEMA_VERSION)
        } else {
            AppSettings.CURRENT_SCHEMA_VERSION
        }
    }

    private fun isNewerSchemaLocked(): Boolean {
        val storedVersion = readStoredSchemaVersion()
        val newer = storedVersion > AppSettings.CURRENT_SCHEMA_VERSION
        if (newer) {
            lastHealth = lastHealth.copy(
                schemaMismatch = true,
                storedSchemaVersion = storedVersion
            )
        }
        return newer
    }
}
