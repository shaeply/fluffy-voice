package app.fluffy.voice.util

/** Current preference names; preserve them when changing UI or adapters. */
internal object StorageKeys {
    const val PREFS_FILE = "fluffy_prefs"

    object Key {
        // Declare ordinary portable switches here once. Consent, access and local state stay plain keys.
        private val switches = linkedSetOf<String>()
        internal val portableSwitches: Set<String> get() = switches
        private fun portableSwitch(key: String) = key.also { check(switches.add(it)) }

        val HEADSET_MICROPHONE = portableSwitch("headset_microphone")
        const val AUTOMATIC_MICROPHONE = "automatic_microphone"
        val PAUSE_MEDIA_FOR_DICTATION = portableSwitch("pause_media_for_dictation")
        val HAPTICS_ENABLED = portableSwitch("haptics_enabled")
        const val VOLUME_KEY_ENABLED = "volume_key_enabled"
        /** Never show the bubble overlay; volume-key dictation only. */
        const val VOLUME_KEY_HIDE_BIRD = "volume_key_hide_bird"
        const val API_ONLY_MODE = "api_only_mode"
        // The old switch controlled both gestures. Keep it as a read-only upgrade fallback.
        const val LEGACY_HOLD_PLAIN = "volume_key_plain"
        val BUTTON_HOLD_PLAIN = portableSwitch("dictation_button_hold_plain")
        val VOLUME_HOLD_PLAIN = portableSwitch("volume_hold_plain")
        val HIDE_IN_SEARCH = portableSwitch("hide_in_search")
        const val BUBBLE_ALPHA = "bubble_alpha"
        const val BUBBLE_RECORDING_ALPHA = "bubble_recording_alpha"
        const val BUBBLE_COLOR = "bubble_color"
        val BUBBLE_ALPHA_CHOSEN_FOR_COLOR = portableSwitch("bubble_alpha_chosen_for_color")
        const val BUBBLE_SIZE = "bubble_size"
        const val BUBBLE_Y = "bubble_y"
        const val BUBBLE_Y_PORTRAIT = "bubble_y_portrait"
        const val BUBBLE_Y_LANDSCAPE = "bubble_y_landscape"
        const val BUBBLE_SIDE = "bubble_side"
        const val BUBBLE_EDGE_MARGIN = "bubble_edge_margin"
        val BUBBLE_POSITION_LOCKED = portableSwitch("bubble_position_locked")
        const val DICTIONARY = "dictionary_text"
        const val DICTIONARY_PHONETIC = "dictionary_phonetic_beta"
        const val DICTIONARY_REGEX = "dictionary_regex_experiment"
        const val DICTIONARY_ENABLED = "dictionary_enabled"
        /** Read only: the choice before 2.0.48, when «medium» was stored for everyone. */
        const val PAUSE_LENGTH = "pause_length"
        const val PAUSE_CHOICE = "pause_choice"
        val KEEP_SCREEN_ON = portableSwitch("keep_screen_on")
        const val COPY_BIRD_DICTATION_ON_FAILURE = "copy_bird_dictation_on_failure"
        const val REMEMBER_LAST_DICTATION = "remember_last_dictation"
        const val MODEL_UNLOAD_MINUTES = "model_unload_minutes"
        const val AUTO_STOP_MINUTES = "auto_stop_minutes"
        const val APP_FILTER_MODE = "app_filter_mode"
        const val APP_FILTER_PACKAGES = "app_filter_packages"
        const val ONBOARDING_STEP = "onboarding_step"
        const val ONBOARDING_DONE = "onboarding_done"
        const val STATS_WORDS = "stats_words_total"
        const val STATS_SECONDS = "stats_seconds_total"
        const val STATS_WORDS_TODAY = "stats_words_today"
        const val STATS_TODAY_DATE = "stats_today_date"
    }
}
