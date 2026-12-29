package app.fluffy.voice.util

import android.content.Context
import app.fluffy.voice.storage.FluffyPreferences

/**
 * Opt-in for volume-down dictation with the keyboard or bird. Recording in another
 * app from the lock screen uses that app's separate volume-key grant.
 */
internal object VolumeKeyPrefs {
    internal const val DOUBLE_PRESS = "volume_key_double_press"

    fun doublePressEnabled(context: Context): Boolean =
        FluffyPreferences.of(context, StorageKeys.PREFS_FILE).getBoolean(DOUBLE_PRESS, false)

    fun setDoublePressEnabled(context: Context, enabled: Boolean) {
        FluffyPreferences.of(context, StorageKeys.PREFS_FILE).edit().putBoolean(DOUBLE_PRESS, enabled).apply()
    }

    fun isEnabled(context: Context): Boolean =
        FluffyPreferences.of(context, StorageKeys.PREFS_FILE).getBoolean(StorageKeys.Key.VOLUME_KEY_ENABLED, false)

    fun setEnabled(context: Context, enabled: Boolean) {
        FluffyPreferences.of(context, StorageKeys.PREFS_FILE).edit().putBoolean(StorageKeys.Key.VOLUME_KEY_ENABLED, enabled).apply()
    }

    /** When true (with volume-key dictation enabled), the bubble overlay is never shown at all. */
    fun isHideBird(context: Context): Boolean =
        FluffyPreferences.of(context, StorageKeys.PREFS_FILE).getBoolean(StorageKeys.Key.VOLUME_KEY_HIDE_BIRD, false)

    fun setHideBird(context: Context, hide: Boolean) {
        FluffyPreferences.of(context, StorageKeys.PREFS_FILE).edit().putBoolean(StorageKeys.Key.VOLUME_KEY_HIDE_BIRD, hide).apply()
    }
}
