package com.govorun.lite.keyboard

import android.content.Context
import android.os.Bundle
import com.govorun.lite.overlay.KeyboardBirdPreferences
import com.govorun.lite.util.KeyboardInputPrefs

internal data class KeyboardSurfaceSettings(
    val birdOnLeft: Boolean = false,
    val fullInSearch: Boolean = false,
    val lastOrdinaryCompact: Boolean = false,
    val compactOnVolumeHold: Boolean = false,
) {
    companion object {
        fun read(context: Context): Bundle {
            return Bundle().apply {
                putBoolean("left", KeyboardBirdPreferences.onLeft(context))
                putBoolean("fullInSearch", KeyboardInputPrefs.fullKeyboardInSearch(context))
                putBoolean("compactOnVolumeHold", KeyboardInputPrefs.compactOnVolumeHold(context))
                putBoolean("lastCompact", KeyboardInputPrefs.lastOrdinaryCompact(context))
            }
        }

        fun decode(data: Bundle) = KeyboardSurfaceSettings(
            data.getBoolean("left"),
            data.getBoolean("fullInSearch"),
            data.getBoolean("lastCompact"),
            data.getBoolean("compactOnVolumeHold"),
        )
    }
}
