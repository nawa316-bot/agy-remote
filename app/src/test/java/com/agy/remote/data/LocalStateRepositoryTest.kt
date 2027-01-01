package com.agy.remote.data

import com.agy.remote.model.AppSettings
import com.agy.remote.model.Bookmark
import com.agy.remote.model.Snippet
import com.agy.remote.model.StoreResult
import com.agy.remote.model.ThemeMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalStateRepositoryTest {

    private fun newRepo(store: FakePreferenceStore = FakePreferenceStore()): DefaultLocalStateRepository {
        return DefaultLocalStateRepository(store = store, ioDispatcher = Dispatchers.Unconfined)
    }

    @Test
    fun loadsDefaultsAndSavesValidSettings() = runBlocking {
        val store = FakePreferenceStore()
        val repo = newRepo(store)

        val defaults = repo.loadSettings()
        assertEquals(AppSettings(), defaults)

        val updated = AppSettings(
            themeMode = ThemeMode.DARK,
            textZoom = 115,
            pullToRefresh = true,
            immersiveMode = true,
            keepScreenOn = true,
            privacyShield = true,
            quickPillCollapsed = false,
            quickPillXFraction = 0.0f,
            quickPillYFraction = 0.42f,
            restoreLastBookmark = false,
            lastBookmarkId = null
        )
        assertEquals(StoreResult.Success, repo.saveSettings(updated))
        assertEquals(updated, repo.loadSettings())
    }

    @Test
    fun rejectsUnknownTextZoomAndFallsBackOnCorruptStoredValues() = runBlocking {
        val store = FakePreferenceStore()
        val repo = newRepo(store)

        val result = repo.saveSettings(AppSettings(textZoom = 95))
        assertTrue(result is StoreResult.InvalidInput)

        store.putRaw(AppSettings.KEY_TEXT_ZOOM, 250)
        store.putRaw(AppSettings.KEY_THEME_MODE, "NEON_INVALID")
        store.putRaw(AppSettings.KEY_QUICK_PILL_X_FRACTION, 5.0f)
        store.putRaw(AppSettings.KEY_QUICK_PILL_Y_FRACTION, -2.0f)

        val loaded = repo.loadSettings()
        assertEquals(100, loaded.textZoom)
        assertEquals(ThemeMode.SYSTEM, loaded.themeMode)
        assertEquals(1.0f, loaded.quickPillXFraction, 0.0001f)
        assertEquals(0.0f, loaded.quickPillYFraction, 0.0001f)
    }

    @Test
    fun snippetCrudValidatesLimitsAndOversizedCollection() = runBlocking {
        val store = FakePreferenceStore()
        val repo = newRepo(store)

        val s1 = Snippet(id = "s-1", title = "Cek Log", text = "Tampilkan log error terakhir.", updatedAtEpochMs = 100L)
        assertEquals(StoreResult.Success, repo.saveSnippet(s1))
        assertEquals(listOf(s1), repo.listSnippets())

        // Update existing
        val s1Updated = s1.copy(title = "Cek Log Baru", updatedAtEpochMs = 200L)
        assertEquals(StoreResult.Success, repo.saveSnippet(s1Updated))
        assertEquals("Cek Log Baru", repo.listSnippets().first().title)

        // Reject blank title, preset override, missing delete
        assertTrue(repo.saveSnippet(s1.copy(id = "s-bad", title = "   ")) is StoreResult.InvalidInput)
        assertTrue(repo.saveSnippet(s1.copy(id = "preset-continue", isPreset = true)) is StoreResult.InvalidInput)
        assertTrue(repo.deleteSnippet("does-not-exist") is StoreResult.MissingItem)

        // Delete existing
        assertEquals(StoreResult.Success, repo.deleteSnippet("s-1"))
        assertTrue(repo.listSnippets().isEmpty())

        // Limit 100 items
        for (i in 1..Snippet.MAX_CUSTOM_SNIPPETS) {
            assertEquals(
                StoreResult.Success,
                repo.saveSnippet(Snippet("id-$i", "Title $i", "Body $i", i.toLong()))
            )
        }
        val overLimit = repo.saveSnippet(Snippet("id-101", "Over", "Body", 101L))
        assertTrue(overLimit is StoreResult.LimitReached)
    }

    @Test
    fun snippetRejectsPayloadOver512KiBUtf8() = runBlocking {
        val store = FakePreferenceStore()
        val repo = newRepo(store)

        // 4000 x 3-byte UTF-8 chars ~= 12 KiB per snippet -> 45 snippets exceed 512 KiB before reaching 100 items
        val heavyText = "あ".repeat(Snippet.MAX_TEXT_LENGTH)
        var hitLimit = false
        for (i in 1..60) {
            val res = repo.saveSnippet(Snippet("u-$i", "Unicode $i", heavyText, i.toLong()))
            if (res is StoreResult.LimitReached) {
                hitLimit = true
                break
            }
            assertEquals(StoreResult.Success, res)
        }
        assertTrue("Expected 512 KiB UTF-8 cap to trigger LimitReached", hitLimit)
    }

    @Test
    fun bookmarkCrudDeduplicatesCanonicalUrlRejectsUntrustedAndCleansOrphanReference() = runBlocking {
        val store = FakePreferenceStore()
        val repo = newRepo(store)

        val b1 = Bookmark("bm-1", "Sesi 1", "https://antigravity.google.com/remote/room-1/", 10L)
        assertEquals(StoreResult.Success, repo.saveBookmark(b1))

        val stored = repo.listBookmarks()
        assertEquals(1, stored.size)
        assertEquals("https://antigravity.google.com/remote/room-1", stored.first().url)

        // Duplicate canonical URL with different ID -> StoreResult.Duplicate
        val dup = Bookmark("bm-2", "Duplikat", "https://ANTIGRAVITY.GOOGLE.COM:443/remote/room-1", 11L)
        val dupResult = repo.saveBookmark(dup)
        assertTrue(dupResult is StoreResult.Duplicate)
        assertEquals("bm-1", (dupResult as StoreResult.Duplicate).existingId)

        // Untrusted URL rejected
        val untrusted = Bookmark("bm-bad", "Login", "https://accounts.google.com/signin", 12L)
        assertTrue(repo.saveBookmark(untrusted) is StoreResult.InvalidInput)

        // Save valid lastBookmarkId & verify startup resolution
        assertEquals(
            StoreResult.Success,
            repo.saveSettings(AppSettings(restoreLastBookmark = true, lastBookmarkId = "bm-1"))
        )
        assertEquals("https://antigravity.google.com/remote/room-1", repo.resolveStartupBookmarkUrl())

        // Delete bookmark clears orphan lastBookmarkId automatically
        assertEquals(StoreResult.Success, repo.deleteBookmark("bm-1"))
        assertNull(repo.loadSettings().lastBookmarkId)
        assertNull(repo.resolveStartupBookmarkUrl())

        // Manually inject orphan lastBookmarkId -> cleaned on loadSettings
        store.putRaw(AppSettings.KEY_LAST_BOOKMARK_ID, "orphan-id-999")
        assertNull(repo.loadSettings().lastBookmarkId)
        assertNull(store.rawValue(AppSettings.KEY_LAST_BOOKMARK_ID))
    }

    @Test
    fun preservesCorruptedJsonAndNewerSchemaWithoutDestructiveOverwrite() = runBlocking {
        val store = FakePreferenceStore()
        val brokenJson = "[{broken_json_payload"
        store.putRaw(AppSettings.KEY_CUSTOM_SNIPPETS_JSON, brokenJson)
        val repo = newRepo(store)

        assertTrue(repo.listSnippets().isEmpty())
        assertTrue(repo.storageHealth().snippetsCorrupted)
        // Original payload must be preserved until explicit reset
        assertEquals(brokenJson, store.rawValue(AppSettings.KEY_CUSTOM_SNIPPETS_JSON))

        val writeAttempt = repo.saveSnippet(Snippet("s1", "Baru", "Isi", 1L))
        assertTrue(writeAttempt is StoreResult.PersistenceFailure)
        assertEquals(brokenJson, store.rawValue(AppSettings.KEY_CUSTOM_SNIPPETS_JSON))

        // Newer schema version guard
        val futureStore = FakePreferenceStore()
        futureStore.putRaw(AppSettings.KEY_SCHEMA_VERSION, 99)
        val futureRepo = newRepo(futureStore)
        val loaded = futureRepo.loadSettings()
        assertEquals(99, loaded.schemaVersion)
        assertTrue(futureRepo.storageHealth().schemaMismatch)
        assertTrue(futureRepo.saveSettings(AppSettings(keepScreenOn = true)) is StoreResult.PersistenceFailure)
        assertEquals(99, futureStore.rawValue(AppSettings.KEY_SCHEMA_VERSION))
    }

    @Test
    fun reportsPersistenceFailureAndClearsAllDataCleanly() = runBlocking {
        val store = FakePreferenceStore()
        val repo = newRepo(store)

        store.failNextEdit = true
        assertTrue(repo.saveSettings(AppSettings(keepScreenOn = true)) is StoreResult.PersistenceFailure)

        assertEquals(StoreResult.Success, repo.saveSettings(AppSettings(keepScreenOn = true, privacyShield = true)))
        assertEquals(
            StoreResult.Success,
            repo.saveSnippet(Snippet("s1", "Test", "Isi", 1L))
        )

        store.failNextClear = true
        assertTrue(repo.clearAll() is StoreResult.PersistenceFailure)

        assertEquals(StoreResult.Success, repo.clearAll())
        assertEquals(AppSettings(), repo.loadSettings())
        assertTrue(repo.listSnippets().isEmpty())
        assertFalse(repo.storageHealth().hasWarning)
    }
}
