package app.fluffy.voice.util

import app.fluffy.voice.model.settings.UiThemeMode
import android.content.Context
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import app.fluffy.voice.storage.FluffyPreferences

data class UiAppearance(
    val themeMode: UiThemeMode = UiThemeMode.SYSTEM,
    val dynamicColor: Boolean = false,
)

/**
 * Small application-scoped state holder for the Compose theme.
 *
 * Persistence remains outside composables, while every open activity observes
 * one state and reacts immediately when the user changes the appearance.
 */
object UiAppearancePrefs {
    private const val FILE_NAME = "fluffy_ui_v2"
    private const val KEY_THEME_MODE = "theme_mode"
    private const val KEY_DYNAMIC_COLOR = "dynamic_color_enabled"

    private val mutableAppearance = mutableStateOf(UiAppearance())
    val appearance: State<UiAppearance> = mutableAppearance

    // No ContentResolver notification: the keyboard styles provider it used to
    // notify was stripped with the keyboard, and nobody observes that URI here.
    // Notifying a missing authority threw SecurityException and crashed the
    // process on every appearance change, losing the just-written value.
    private fun publish(appearance: UiAppearance) {
        if (mutableAppearance.value == appearance) return
        mutableAppearance.value = appearance
    }

    internal fun reload(context: Context) = publish(read(context))

    fun initialize(context: Context) {
        mutableAppearance.value = read(context)
    }

    fun read(context: Context): UiAppearance {
        val prefs = FluffyPreferences.of(context, FILE_NAME)
        return UiAppearance(
            themeMode = UiThemeMode.fromId(prefs.getString(KEY_THEME_MODE, null)),
            dynamicColor = prefs.getBoolean(KEY_DYNAMIC_COLOR, UiAppearance().dynamicColor),
        )
    }

    fun setThemeMode(context: Context, mode: UiThemeMode) {
        FluffyPreferences.of(context, FILE_NAME)
            .edit()
            .putString(KEY_THEME_MODE, mode.id)
            .apply()
        publish(mutableAppearance.value.copy(themeMode = mode))
    }

    fun setDynamicColor(context: Context, enabled: Boolean) {
        FluffyPreferences.of(context, FILE_NAME)
            .edit()
            .putBoolean(KEY_DYNAMIC_COLOR, enabled)
            .apply()
        publish(mutableAppearance.value.copy(dynamicColor = enabled))
    }

    fun reset(context: Context) {
        FluffyPreferences.of(context, FILE_NAME)
            .edit()
            .clear()
            .apply()
        publish(UiAppearance())
    }
}
