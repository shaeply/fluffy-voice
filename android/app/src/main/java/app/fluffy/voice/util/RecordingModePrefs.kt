package app.fluffy.voice.util

import android.content.Context
import app.fluffy.voice.storage.FluffyPreferences

/** How one dictation turn is started and finished; stored locally. */
internal object RecordingModePrefs {
    const val AFTER_PAUSE = "after_pause"
    const val REPEAT_TAP = "repeat_tap"
    /** Onboarding-only selection, kept out of the interaction-mode key. */
    const val API_ONLY = "api_only"

    private const val KEY = "recording_interaction_mode_v2"

    fun onboardingChoice(context: Context): String = read(context)

    fun read(context: Context): String {
        val prefs = FluffyPreferences.of(context, StorageKeys.PREFS_FILE)
        return prefs.getString(KEY, null) ?: AFTER_PAUSE
    }

    fun write(context: Context, value: String) {
        require(value == AFTER_PAUSE || value == REPEAT_TAP) { "Invalid recording mode: $value" }
        FluffyPreferences.of(context, StorageKeys.PREFS_FILE).edit().putString(KEY, value).apply()
    }
}
