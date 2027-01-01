package com.agy.remote.model

/**
 * Prompt snippet data model per ADR-005 §1.
 * Preset snippets are read-only and loaded from app resources; custom snippets are persisted as JSON.
 */
data class Snippet(
    val id: String,
    val title: String,
    val text: String,
    val updatedAtEpochMs: Long,
    val isPreset: Boolean = false
) {
    companion object {
        const val MAX_CUSTOM_SNIPPETS = 100
        const val MIN_TITLE_LENGTH = 1
        const val MAX_TITLE_LENGTH = 80
        const val MIN_TEXT_LENGTH = 1
        const val MAX_TEXT_LENGTH = 4_000
        const val MAX_JSON_BYTES = 512 * 1024
        const val PRESET_ID_PREFIX = "preset-"
    }
}
