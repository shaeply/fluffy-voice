package app.fluffy.voice.util

import android.content.Context
import app.fluffy.voice.storage.FluffyPreferences

/**
 * API-only mode: Fluffy never shows its floating bubble and never starts its
 * own dictation; recognition happens only when another app calls the
 * Recognition API. Chosen on the onboarding mode step, changeable in settings.
 */
internal object ApiOnlyPrefs {
    fun isEnabled(context: Context): Boolean =
        FluffyPreferences.of(context, StorageKeys.PREFS_FILE)
            .getBoolean(StorageKeys.Key.API_ONLY_MODE, false)

    fun setEnabled(context: Context, enabled: Boolean) {
        FluffyPreferences.of(context, StorageKeys.PREFS_FILE).edit()
            .putBoolean(StorageKeys.Key.API_ONLY_MODE, enabled).apply()
    }
}
