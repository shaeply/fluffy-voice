package app.fluffy.voice.transfer

import app.fluffy.voice.model.settings.UiThemeMode
import app.fluffy.voice.model.settings.VoiceMarkerMode
import app.fluffy.voice.overlay.BirdColors
import app.fluffy.voice.util.ModelUnloadPrefs
import app.fluffy.voice.util.Prefs
import app.fluffy.voice.util.RecordingModePrefs
import app.fluffy.voice.util.StorageKeys.Key

internal enum class Store { VOICE, APP }
internal enum class Scope { SYSTEM, KEYBOARD, PERSONAL }
internal data class Field(
    val store: Store,
    val decimal: Boolean = false,
    val scope: Scope = Scope.SYSTEM,
    val source: String? = null,
    val accepts: (Any) -> Boolean,
) {
    // Only fixed, ordinary preferences can be explicitly reset to their factory default.
    val resettable get() = scope == Scope.KEYBOARD && source == null
}
internal typealias Values = Map<String, Any?>

/**
 * Stable IDs, never a dump of a preferences file. Missing IDs are no-ops.
 * Retire IDs without recycling them. Adding or removing a field does not change the file version.
 * Old names belong here if a storage key is renamed. Switches register at their declaration. Complex settings also validate their value here.
 */
internal object SettingFields {
    private fun flags(store: Store) = Field(store) { it is Boolean }
    private fun choice(store: Store, options: Set<String>) =
        Field(store) { it is String && it in options }

    val known: Map<String, Field> = buildMap {
        put("forget_last_dictation", Field(Store.VOICE, source = Key.REMEMBER_LAST_DICTATION) { it == false })

        for (key in Key.portableSwitches) {
            put(key, Field(Store.VOICE) { it is Boolean })
        }
        put(Key.AUTOMATIC_MICROPHONE, flags(Store.VOICE)) // decode historical snapshots
        fun voiceChoice(key: String, values: Collection<String>) =
            put(key, choice(Store.VOICE, values.toSet()))
        voiceChoice("recording_interaction_mode_v2", listOf(RecordingModePrefs.AFTER_PAUSE, RecordingModePrefs.REPEAT_TAP))
        voiceChoice("voice_marker_mode", VoiceMarkerMode.entries.map { it.storageId })
        voiceChoice(Key.PAUSE_CHOICE, listOf(Prefs.PAUSE_AUTO, Prefs.PAUSE_SHORT, Prefs.PAUSE_MEDIUM, Prefs.PAUSE_LONG))
        voiceChoice(Key.BUBBLE_COLOR, BirdColors.ids)
        voiceChoice(Key.BUBBLE_SIDE, listOf(Prefs.BUBBLE_SIDE_LEFT, Prefs.BUBBLE_SIDE_RIGHT))
        put(Key.AUTO_STOP_MINUTES, Field(Store.VOICE) {
            it is Int && it in listOf(0, 5, 10, 15, 60, 180)
        })
        put(Key.MODEL_UNLOAD_MINUTES, Field(Store.VOICE) { it is Int && it in ModelUnloadPrefs.options })
        put(Key.BUBBLE_EDGE_MARGIN, Field(Store.VOICE) {
            it is Int && it in Prefs.BUBBLE_EDGE_MARGIN_MIN..Prefs.BUBBLE_EDGE_MARGIN_MAX
        })
        for (key in listOf(Key.BUBBLE_ALPHA, Key.BUBBLE_RECORDING_ALPHA, Key.BUBBLE_SIZE)) {
            val range = if (key == Key.BUBBLE_SIZE) Prefs.BUBBLE_SIZE_MIN..Prefs.BUBBLE_SIZE_MAX else 0f..1f
            put(key, Field(Store.VOICE, decimal = true) { it is Float && it in range })
        }

        put("theme_mode", choice(Store.APP, UiThemeMode.entries.map { it.id }.toSet()))
        put("dynamic_color_enabled", flags(Store.APP))
    }

    fun find(key: String): Field? = known[key]

    fun changes(merged: Values, current: Values): Values =
        merged.filterTo(mutableMapOf()) { (key, value) -> current[key] != value }
}
