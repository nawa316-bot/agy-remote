package com.agy.remote.data

/**
 * Platform-independent key-value persistence adapter per ADR-005 §2.
 * Pure Kotlin (zero Android imports) so codec, validation, and repository
 * can be unit tested on JVM with an in-memory fake.
 */
interface PreferenceStore {
    fun contains(key: String): Boolean
    fun getInt(key: String, defaultValue: Int): Int
    fun getBoolean(key: String, defaultValue: Boolean): Boolean
    fun getFloat(key: String, defaultValue: Float): Float
    fun getString(key: String, defaultValue: String?): String?

    /**
     * Applies mutations atomically and returns true only if persistence succeeded.
     * Implementations should perform synchronous commit off the UI thread.
     */
    fun edit(block: (PreferenceEditor) -> Unit): Boolean

    /**
     * Clears all stored entries atomically and returns true only if persistence succeeded.
     */
    fun clear(): Boolean
}

interface PreferenceEditor {
    fun putInt(key: String, value: Int)
    fun putBoolean(key: String, value: Boolean)
    fun putFloat(key: String, value: Float)
    fun putString(key: String, value: String?)
    fun remove(key: String)
}
