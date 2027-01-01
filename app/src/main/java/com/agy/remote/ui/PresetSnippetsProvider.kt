package com.agy.remote.ui

import android.content.Context
import com.agy.remote.R
import com.agy.remote.model.Snippet

/**
 * Provides read-only built-in preset prompt snippets from Android string resources
 * per ADR-005 §1 ("Lanjutkan; Ringkas status saat ini; Jalankan test & laporkan hasil").
 */
object PresetSnippetsProvider {

    const val ID_CONTINUE = "preset-continue"
    const val ID_SUMMARIZE = "preset-summarize"
    const val ID_RUN_TESTS = "preset-run-tests"

    fun loadPresets(context: Context): List<Snippet> {
        return listOf(
            Snippet(
                id = ID_CONTINUE,
                title = context.getString(R.string.productivity_preset_continue_title),
                text = context.getString(R.string.productivity_preset_continue_text),
                updatedAtEpochMs = 0L,
                isPreset = true
            ),
            Snippet(
                id = ID_SUMMARIZE,
                title = context.getString(R.string.productivity_preset_summarize_title),
                text = context.getString(R.string.productivity_preset_summarize_text),
                updatedAtEpochMs = 0L,
                isPreset = true
            ),
            Snippet(
                id = ID_RUN_TESTS,
                title = context.getString(R.string.productivity_preset_tests_title),
                text = context.getString(R.string.productivity_preset_tests_text),
                updatedAtEpochMs = 0L,
                isPreset = true
            )
        )
    }
}
