package com.govorun.lite.util

import android.content.Context
import com.govorun.lite.storage.GovorunPreferences

/** How one dictation turn is started and finished; stored locally. */
internal object RecordingModePrefs {
    const val AFTER_PAUSE = "after_pause"
    const val REPEAT_TAP = "repeat_tap"

    private const val KEY = "recording_interaction_mode_v2"

    fun onboardingChoice(context: Context): String = read(context)

    fun read(context: Context): String {
        val prefs = GovorunPreferences.of(context, StorageKeys.PREFS_FILE)
        return prefs.getString(KEY, null)
            ?: REPEAT_TAP.takeIf { DictationSurfaceSettings.preferred(context) == DictationSurface.KEYBOARD }
            ?: AFTER_PAUSE
    }

    fun write(context: Context, value: String) {
        require(value == AFTER_PAUSE || value == REPEAT_TAP) { "Invalid recording mode: $value" }
        GovorunPreferences.of(context, StorageKeys.PREFS_FILE).edit().putString(KEY, value).apply()
    }
}
