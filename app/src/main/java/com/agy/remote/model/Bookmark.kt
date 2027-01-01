package com.agy.remote.model

/**
 * Validated Antigravity Remote session bookmark per ADR-005 §1 and §3.
 */
data class Bookmark(
    val id: String,
    val title: String,
    val url: String,
    val createdAtEpochMs: Long
) {
    companion object {
        const val MAX_BOOKMARKS = 100
        const val MIN_TITLE_LENGTH = 1
        const val MAX_TITLE_LENGTH = 100
        const val MAX_URL_LENGTH = 2_048
        const val MAX_JSON_BYTES = 256 * 1024
    }
}
