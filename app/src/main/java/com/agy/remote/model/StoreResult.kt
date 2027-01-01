package com.agy.remote.model

/**
 * Explicit result contract for LocalStateRepository operations per ADR-005 §2.
 */
sealed class StoreResult {
    data object Success : StoreResult()
    data class InvalidInput(val reason: String) : StoreResult()
    data class LimitReached(val maxItems: Int, val reason: String) : StoreResult()
    data class Duplicate(val existingId: String, val reason: String) : StoreResult()
    data class MissingItem(val id: String) : StoreResult()
    data class PersistenceFailure(val reason: String) : StoreResult()
}

/**
 * Non-sensitive diagnostic summary of local storage health.
 * Never includes raw JSON payloads, prompt text, or URLs.
 */
data class StorageHealth(
    val schemaMismatch: Boolean = false,
    val storedSchemaVersion: Int = AppSettings.CURRENT_SCHEMA_VERSION,
    val snippetsCorrupted: Boolean = false,
    val bookmarksCorrupted: Boolean = false,
    val skippedInvalidSnippets: Int = 0,
    val skippedInvalidBookmarks: Int = 0
) {
    val hasWarning: Boolean
        get() = schemaMismatch || snippetsCorrupted || bookmarksCorrupted
}
