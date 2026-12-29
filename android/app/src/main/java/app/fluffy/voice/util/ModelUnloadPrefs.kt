package app.fluffy.voice.util

import android.content.Context
import app.fluffy.voice.storage.FluffyPreferences

internal object ModelUnloadPrefs {
    val options = listOf(0, 2, 5, 10, 15, 60)

    fun read(context: Context): Int = FluffyPreferences.of(context, StorageKeys.PREFS_FILE)
        .getInt(StorageKeys.Key.MODEL_UNLOAD_MINUTES, 0).takeIf { it in options } ?: 0

    fun write(context: Context, minutes: Int) {
        require(minutes in options)
        FluffyPreferences.of(context, StorageKeys.PREFS_FILE).edit()
            .putInt(StorageKeys.Key.MODEL_UNLOAD_MINUTES, minutes).apply()
    }
}
