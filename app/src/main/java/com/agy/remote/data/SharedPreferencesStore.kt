package com.agy.remote.data

import android.content.Context
import android.content.SharedPreferences
import com.agy.remote.model.AppSettings

/**
 * Android SharedPreferences implementation of [PreferenceStore] backed by
 * `agy_remote_preferences_v1` in `Context.MODE_PRIVATE` (ADR-005 §1).
 *
 * Uses `commit()` so persistence failures are reported explicitly to the repository.
 * Must only be invoked on a background/IO dispatcher for write operations.
 */
class SharedPreferencesStore(context: Context) : PreferenceStore {

    private val prefs: SharedPreferences = context.applicationContext.getSharedPreferences(
        AppSettings.PREFS_NAME,
        Context.MODE_PRIVATE
    )

    override fun contains(key: String): Boolean = prefs.contains(key)

    override fun getInt(key: String, defaultValue: Int): Int {
        return try {
            prefs.getInt(key, defaultValue)
        } catch (_: ClassCastException) {
            defaultValue
        }
    }

    override fun getBoolean(key: String, defaultValue: Boolean): Boolean {
        return try {
            prefs.getBoolean(key, defaultValue)
        } catch (_: ClassCastException) {
            defaultValue
        }
    }

    override fun getFloat(key: String, defaultValue: Float): Float {
        return try {
            prefs.getFloat(key, defaultValue)
        } catch (_: ClassCastException) {
            defaultValue
        }
    }

    override fun getString(key: String, defaultValue: String?): String? {
        return try {
            prefs.getString(key, defaultValue)
        } catch (_: ClassCastException) {
            defaultValue
        }
    }

    override fun edit(block: (PreferenceEditor) -> Unit): Boolean {
        return try {
            val editor = prefs.edit()
            val adapter = object : PreferenceEditor {
                override fun putInt(key: String, value: Int) {
                    editor.putInt(key, value)
                }

                override fun putBoolean(key: String, value: Boolean) {
                    editor.putBoolean(key, value)
                }

                override fun putFloat(key: String, value: Float) {
                    editor.putFloat(key, value)
                }

                override fun putString(key: String, value: String?) {
                    if (value == null) {
                        editor.remove(key)
                    } else {
                        editor.putString(key, value)
                    }
                }

                override fun remove(key: String) {
                    editor.remove(key)
                }
            }
            block(adapter)
            editor.commit()
        } catch (_: RuntimeException) {
            false
        }
    }

    override fun clear(): Boolean {
        return try {
            prefs.edit().clear().commit()
        } catch (_: RuntimeException) {
            false
        }
    }
}
