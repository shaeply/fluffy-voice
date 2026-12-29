package app.fluffy.voice.util

import android.content.Context
import app.fluffy.voice.storage.FluffyPreferences

/** Device-local choices that only affect the Android home screen. */
object HomePreferences {
    private const val FILE_NAME = StorageKeys.PREFS_FILE
    private const val KEY_SHOW_DICTIONARY_ON_HOME = "show_dictionary_on_home"
    private const val KEY_MICROPHONE_SETTINGS_REQUIRED = "microphone_settings_required"

    const val DEFAULT_SHOW_DICTIONARY_ON_HOME = false

    fun showDictionaryOnHome(context: Context): Boolean =
        FluffyPreferences.of(context, FILE_NAME)
            .getBoolean(
                KEY_SHOW_DICTIONARY_ON_HOME,
                DEFAULT_SHOW_DICTIONARY_ON_HOME,
            )

    fun setShowDictionaryOnHome(context: Context, visible: Boolean) {
        FluffyPreferences.of(context, FILE_NAME)
            .edit()
            .putBoolean(KEY_SHOW_DICTIONARY_ON_HOME, visible)
            .apply()
    }

    fun reviewInviteSeen(context: Context) = FluffyPreferences.of(context, FILE_NAME)
        .getBoolean("statistics_review_seen", false)

    fun markReviewInviteSeen(context: Context) {
        FluffyPreferences.of(context, FILE_NAME).edit().putBoolean("statistics_review_seen", true).apply()
    }

    // This is an explicit choice in setup. A denied or revoked permission alone isn't a choice.
    fun microphoneDeferred(context: Context) = FluffyPreferences.of(context, FILE_NAME)
        .getBoolean("keyboard_microphone_deferred", false)

    fun deferMicrophone(context: Context, deferred: Boolean) {
        FluffyPreferences.of(context, FILE_NAME).edit()
            .putBoolean("keyboard_microphone_deferred", deferred).apply()
    }

    fun microphoneSettingsRequired(context: Context): Boolean = FluffyPreferences.of(context, FILE_NAME)
        .getBoolean(KEY_MICROPHONE_SETTINGS_REQUIRED, false)

    fun setMicrophoneSettingsRequired(context: Context, required: Boolean) {
        FluffyPreferences.of(context, FILE_NAME)
            .edit().putBoolean(KEY_MICROPHONE_SETTINGS_REQUIRED, required).apply()
    }
}
