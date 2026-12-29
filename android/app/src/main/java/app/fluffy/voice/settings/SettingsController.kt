package app.fluffy.voice.settings

import app.fluffy.voice.model.settings.SettingsChange
import org.json.JSONObject

internal interface SettingsPreferences {
    fun persist(change: SettingsChange)
    fun reset()
    fun resetAppearance()
}

internal enum class SettingsEffect { THEME, SIZE, ALPHA, SIDE, EDGE_MARGIN }

internal fun interface SettingsRuntime {
    fun apply(effects: Set<SettingsEffect>)
}

/** Applies preference rules before notifying the running platform service. */
internal class SettingsController(
    private val preferences: SettingsPreferences,
    private val runtime: SettingsRuntime,
) {
    fun apply(change: SettingsChange) {
        preferences.persist(change)
        val effect = when (change) {
            is SettingsChange.SetThemeMode, is SettingsChange.SetDynamicColor -> SettingsEffect.THEME
            is SettingsChange.SetBubbleSize -> SettingsEffect.SIZE
            is SettingsChange.SetBubbleAlpha,
            is SettingsChange.SetBubbleRecordingAlpha,
            is SettingsChange.SetBirdColor,
            -> SettingsEffect.ALPHA
            is SettingsChange.SetBubbleSide -> SettingsEffect.SIDE
            is SettingsChange.SetEdgeMargin -> SettingsEffect.EDGE_MARGIN
            else -> null
        }
        if (effect != null) runtime.apply(setOf(effect))
    }

    /** Only the floating bird's look, as listed under «Внешний вид». */
    fun resetAppearance() {
        preferences.resetAppearance()
        runtime.apply(setOf(SettingsEffect.SIZE, SettingsEffect.ALPHA, SettingsEffect.SIDE, SettingsEffect.EDGE_MARGIN))
    }

    fun reset() {
        preferences.reset()
        runtime.apply(SettingsEffect.entries.toSet())
    }
}
