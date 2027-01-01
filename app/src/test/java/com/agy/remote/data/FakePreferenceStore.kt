package com.agy.remote.data

/**
 * Deterministic in-memory [PreferenceStore] fake for JVM unit tests (ADR-005 §2).
 * Supports raw injection of corrupted data / schema versions and simulated commit failures.
 */
class FakePreferenceStore : PreferenceStore {

    private val values = LinkedHashMap<String, Any>()
    var failNextEdit: Boolean = false
    var failNextClear: Boolean = false

    fun putRaw(key: String, value: Any) {
        values[key] = value
    }

    fun rawValue(key: String): Any? = values[key]

    override fun contains(key: String): Boolean = values.containsKey(key)

    override fun getInt(key: String, defaultValue: Int): Int =
        (values[key] as? Int) ?: defaultValue

    override fun getBoolean(key: String, defaultValue: Boolean): Boolean =
        (values[key] as? Boolean) ?: defaultValue

    override fun getFloat(key: String, defaultValue: Float): Float =
        (values[key] as? Float) ?: defaultValue

    override fun getString(key: String, defaultValue: String?): String? =
        (values[key] as? String) ?: defaultValue

    override fun edit(block: (PreferenceEditor) -> Unit): Boolean {
        if (failNextEdit) {
            failNextEdit = false
            return false
        }
        val staged = LinkedHashMap(values)
        val editor = object : PreferenceEditor {
            override fun putInt(key: String, value: Int) {
                staged[key] = value
            }

            override fun putBoolean(key: String, value: Boolean) {
                staged[key] = value
            }

            override fun putFloat(key: String, value: Float) {
                staged[key] = value
            }

            override fun putString(key: String, value: String?) {
                if (value == null) staged.remove(key) else staged[key] = value
            }

            override fun remove(key: String) {
                staged.remove(key)
            }
        }
        block(editor)
        values.clear()
        values.putAll(staged)
        return true
    }

    override fun clear(): Boolean {
        if (failNextClear) {
            failNextClear = false
            return false
        }
        values.clear()
        return true
    }
}
