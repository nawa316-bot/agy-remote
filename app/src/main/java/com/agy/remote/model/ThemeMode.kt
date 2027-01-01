package com.agy.remote.model

/**
 * Native app theme preference stored locally in SharedPreferences.
 * Matches ADR-005 schema key `theme_mode` with allowed values: SYSTEM, LIGHT, DARK.
 */
enum class ThemeMode(val storageValue: String) {
    SYSTEM("SYSTEM"),
    LIGHT("LIGHT"),
    DARK("DARK");

    companion object {
        fun fromStorage(raw: String?): ThemeMode? {
            if (raw.isNullOrBlank()) return null
            return entries.firstOrNull { it.storageValue == raw }
        }
    }
}
