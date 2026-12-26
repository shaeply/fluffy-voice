package com.govorun.lite.util

import android.content.Context
import com.govorun.lite.storage.GovorunPreferences

/** Device-local choices that only affect the Android home screen. */
object HomePreferences {
    private const val FILE_NAME = StorageKeys.PREFS_FILE
    private const val KEY_SHOW_DICTIONARY_ON_HOME = "show_dictionary_on_home"
    private const val KEY_MICROPHONE_SETTINGS_REQUIRED = "microphone_settings_required"

    const val DEFAULT_SHOW_DICTIONARY_ON_HOME = false

    fun showDictionaryOnHome(context: Context): Boolean =
        GovorunPreferences.of(context, FILE_NAME)
            .getBoolean(
                KEY_SHOW_DICTIONARY_ON_HOME,
                DEFAULT_SHOW_DICTIONARY_ON_HOME,
            )

    fun setShowDictionaryOnHome(context: Context, visible: Boolean) {
        GovorunPreferences.of(context, FILE_NAME)
            .edit()
            .putBoolean(KEY_SHOW_DICTIONARY_ON_HOME, visible)
            .apply()
    }

    fun keyboardIntroVisible(context: Context) = GovorunPreferences.of(context, FILE_NAME)
        .getBoolean(DictationSurfaceSettings.KEYBOARD_INTRO, false)

    fun dismissKeyboardIntro(context: Context) {
        GovorunPreferences.of(context, FILE_NAME).edit().remove(DictationSurfaceSettings.KEYBOARD_INTRO).apply()
    }

    fun reviewInviteSeen(context: Context) = GovorunPreferences.of(context, FILE_NAME)
        .getBoolean("statistics_review_seen", false)

    fun markReviewInviteSeen(context: Context) {
        GovorunPreferences.of(context, FILE_NAME).edit().putBoolean("statistics_review_seen", true).apply()
    }

    fun microphoneSettingsRequired(context: Context): Boolean = GovorunPreferences.of(context, FILE_NAME)
        .getBoolean(KEY_MICROPHONE_SETTINGS_REQUIRED, false)

    fun setMicrophoneSettingsRequired(context: Context, required: Boolean) {
        GovorunPreferences.of(context, FILE_NAME)
            .edit().putBoolean(KEY_MICROPHONE_SETTINGS_REQUIRED, required).apply()
    }
}
