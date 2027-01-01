package com.agy.remote.model

/**
 * Immutable local settings snapshot backed by SharedPreferences `agy_remote_preferences_v1`.
 * Keys, defaults, and constraints match ADR-005 §1.
 */
data class AppSettings(
    val schemaVersion: Int = CURRENT_SCHEMA_VERSION,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val textZoom: Int = DEFAULT_TEXT_ZOOM,
    val pullToRefresh: Boolean = false,
    val immersiveMode: Boolean = false,
    val keepScreenOn: Boolean = false,
    val privacyShield: Boolean = false,
    val quickPillCollapsed: Boolean = true,
    val quickPillXFraction: Float = DEFAULT_PILL_X_FRACTION,
    val quickPillYFraction: Float = DEFAULT_PILL_Y_FRACTION,
    val restoreLastBookmark: Boolean = false,
    val lastBookmarkId: String? = null
) {
    companion object {
        const val PREFS_NAME = "agy_remote_preferences_v1"
        const val CURRENT_SCHEMA_VERSION = 1

        const val DEFAULT_TEXT_ZOOM = 100
        val ALLOWED_TEXT_ZOOMS: Set<Int> = setOf(85, 100, 115, 130)
        val ORDERED_TEXT_ZOOMS: List<Int> = listOf(85, 100, 115, 130)

        const val DEFAULT_PILL_X_FRACTION = 1.0f
        const val DEFAULT_PILL_Y_FRACTION = 0.65f

        const val KEY_SCHEMA_VERSION = "schema_version"
        const val KEY_THEME_MODE = "theme_mode"
        const val KEY_TEXT_ZOOM = "text_zoom"
        const val KEY_PULL_TO_REFRESH = "pull_to_refresh"
        const val KEY_IMMERSIVE_MODE = "immersive_mode"
        const val KEY_KEEP_SCREEN_ON = "keep_screen_on"
        const val KEY_PRIVACY_SHIELD = "privacy_shield"
        const val KEY_QUICK_PILL_COLLAPSED = "quick_pill_collapsed"
        const val KEY_QUICK_PILL_X_FRACTION = "quick_pill_x_fraction"
        const val KEY_QUICK_PILL_Y_FRACTION = "quick_pill_y_fraction"
        const val KEY_RESTORE_LAST_BOOKMARK = "restore_last_bookmark"
        const val KEY_LAST_BOOKMARK_ID = "last_bookmark_id"
        const val KEY_CUSTOM_SNIPPETS_JSON = "custom_snippets_json"
        const val KEY_BOOKMARKS_JSON = "bookmarks_json"

        fun clampFraction(value: Float, fallback: Float): Float {
            if (value.isNaN() || value.isInfinite()) return fallback
            return value.coerceIn(0.0f, 1.0f)
        }
    }
}
