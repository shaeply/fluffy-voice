package app.fluffy.voice.settings

import android.content.Context
import app.fluffy.voice.storage.FluffyPreferences
import app.fluffy.voice.util.StorageKeys
import app.fluffy.voice.util.VolumeKeyPrefs

internal object AdditionalFeaturesPrefs {
    private const val ENABLED = "additional_features_enabled"
    private val switches = listOf(
        BirdClipboardPreferences.CLIPBOARD_ONLY,
        BirdClipboardPreferences.INSERT_AND_COPY,
        VolumeKeyPrefs.DOUBLE_PRESS,
        StorageKeys.Key.DICTIONARY_REGEX,
    )

    fun enabled(context: Context): Boolean = prefs(context).let { values ->
        if (values.contains(ENABLED)) values.getBoolean(ENABLED, false)
        else switches.any { values.getBoolean(it, false) }
    }

    fun setEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().apply {
            putBoolean(ENABLED, enabled)
            if (!enabled) {
                switches.forEach { putBoolean(it, false) }
            }
        }.apply()
    }

    private fun prefs(context: Context) = FluffyPreferences.of(context, StorageKeys.PREFS_FILE)
}
