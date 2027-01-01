package com.agy.remote.data

import com.agy.remote.model.Bookmark
import com.agy.remote.model.Snippet
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalJsonCodecTest {

    @Test
    fun roundTripsSnippetsWithUnicodeEmojiQuotesAndNewlines() {
        val original = listOf(
            Snippet(
                id = "id-1",
                title = "Ringkas \"Status\" 🚀 — 日本語",
                text = "Baris 1\nBaris 2\t\\path\\to\\file \"kutip\" 👍🏽",
                updatedAtEpochMs = 1_735_689_600_000L
            ),
            Snippet(
                id = "id-2",
                title = "Uji Keamanan",
                text = "Jalankan ./gradlew testDebugUnitTest && lintDebug",
                updatedAtEpochMs = 1_735_689_700_000L
            )
        )

        val encoded = LocalJsonCodec.encodeSnippets(original)
        val decoded = LocalJsonCodec.decodeSnippets(encoded)

        assertFalse(decoded.corrupted)
        assertEquals(0, decoded.skippedInvalidCount)
        assertEquals(original, decoded.items)
    }

    @Test
    fun roundTripsBookmarksAndCanonicalizesOnDecode() {
        val original = listOf(
            Bookmark(
                id = "bm-1",
                title = "Sesi Utama — Produksi",
                url = "https://antigravity.google.com/remote/alpha",
                createdAtEpochMs = 1_735_689_600_000L
            )
        )

        val encoded = LocalJsonCodec.encodeBookmarks(original)
        val decoded = LocalJsonCodec.decodeBookmarks(encoded)

        assertFalse(decoded.corrupted)
        assertEquals(0, decoded.skippedInvalidCount)
        assertEquals(original, decoded.items)
    }

    @Test
    fun handlesCorruptedJsonWithoutCrashing() {
        val malformedPayloads = listOf(
            "{not-valid-json",
            "[{\"id\":\"1\"",
            "{\"wrong\":\"root-object\"}",
            "[] trailing",
            "\"just-a-string\""
        )
        for (payload in malformedPayloads) {
            val snippetResult = LocalJsonCodec.decodeSnippets(payload)
            assertTrue("Expected corrupted snippet JSON for: $payload", snippetResult.corrupted)
            assertTrue(snippetResult.items.isEmpty())

            val bookmarkResult = LocalJsonCodec.decodeBookmarks(payload)
            assertTrue("Expected corrupted bookmark JSON for: $payload", bookmarkResult.corrupted)
            assertTrue(bookmarkResult.items.isEmpty())
        }
    }

    @Test
    fun skipsDuplicateIdsAndInvalidRecordsSafely() {
        val rawSnippets = """
            [
              {"id":"s1","title":"Valid","text":"Isi valid","updatedAtEpochMs":10},
              {"id":"s1","title":"Duplicate ID","text":"Harus dilewati","updatedAtEpochMs":11},
              {"id":"preset-hack","title":"Preset prefix","text":"Ditolak","updatedAtEpochMs":12},
              {"id":"s2","title":"   ","text":"Judul kosong","updatedAtEpochMs":13},
              {"id":"s3","title":"Valid 2","text":"Isi 2","updatedAtEpochMs":14}
            ]
        """.trimIndent()

        val decodedSnippets = LocalJsonCodec.decodeSnippets(rawSnippets)
        assertFalse(decodedSnippets.corrupted)
        assertEquals(2, decodedSnippets.items.size)
        assertEquals(3, decodedSnippets.skippedInvalidCount)
        assertEquals(listOf("s1", "s3"), decodedSnippets.items.map { it.id })

        val rawBookmarks = """
            [
              {"id":"b1","title":"Valid","url":"https://antigravity.google.com/remote/s1/","createdAtEpochMs":10},
              {"id":"b1","title":"Dup ID","url":"https://antigravity.google.com/remote/s2","createdAtEpochMs":11},
              {"id":"b2","title":"Dup URL","url":"https://antigravity.google.com/remote/s1","createdAtEpochMs":12},
              {"id":"b3","title":"Untrusted","url":"https://accounts.google.com/signin","createdAtEpochMs":13},
              {"id":"b4","title":"Valid 2","url":"https://antigravity.google.com/remote/s2","createdAtEpochMs":14}
            ]
        """.trimIndent()

        val decodedBookmarks = LocalJsonCodec.decodeBookmarks(rawBookmarks)
        assertFalse(decodedBookmarks.corrupted)
        assertEquals(2, decodedBookmarks.items.size)
        assertEquals(3, decodedBookmarks.skippedInvalidCount)
        assertEquals("https://antigravity.google.com/remote/s1", decodedBookmarks.items[0].url)
        assertEquals("https://antigravity.google.com/remote/s2", decodedBookmarks.items[1].url)
    }
}
