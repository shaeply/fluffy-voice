package app.fluffy.voice.util

import android.content.Context
import app.fluffy.voice.storage.FluffyPreferences

internal object DictionaryRegexPrefs {
    fun read(context: Context): Boolean = FluffyPreferences.of(context, StorageKeys.PREFS_FILE)
        .getBoolean(StorageKeys.Key.DICTIONARY_REGEX, false)

    fun write(context: Context, enabled: Boolean) {
        FluffyPreferences.of(context, StorageKeys.PREFS_FILE).edit()
            .putBoolean(StorageKeys.Key.DICTIONARY_REGEX, enabled)
            .apply()
    }
}
