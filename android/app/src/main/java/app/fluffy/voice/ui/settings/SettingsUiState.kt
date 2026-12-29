package app.fluffy.voice.ui.settings

import app.fluffy.voice.model.settings.BirdClipboardMode
import app.fluffy.voice.model.settings.SettingsChange
import app.fluffy.voice.model.settings.MicrophoneMode
import app.fluffy.voice.util.Prefs
import app.fluffy.voice.util.UiAppearance
import app.fluffy.voice.util.RecordingModePrefs
import app.fluffy.voice.model.settings.UiThemeMode
import app.fluffy.voice.model.settings.VoiceMarkerMode

data class SettingsUiState(
    val microphoneMode: MicrophoneMode = MicrophoneMode.HEADSET,
    val pauseMediaForDictation: Boolean = true,
    val themeMode: UiThemeMode,
    val dynamicColor: Boolean,
    val bubbleSide: String,
    val bubbleSize: Float,
    val bubbleAlpha: Float,
    val edgeMargin: Int,
    val recordingMode: String,
    val haptics: Boolean,
    val volumeKey: Boolean = false,
    val volumeKeyHideBird: Boolean = false,
    val apiOnly: Boolean = false,
    val positionLocked: Boolean,
    val pause: String,
    val accessSummary: String,
    val voiceMarkerMode: VoiceMarkerMode,
    val hideInSearch: Boolean,
    val appFilterSummary: String,
    val benchmarkSpeed: String? = null,
    val keepScreenOn: Boolean,
    val autoStopMinutes: Int,
    val serviceEnabled: Boolean,
    val serviceConnected: Boolean = serviceEnabled,
    val diagnosticEvents: List<DiagnosticEventRow> = emptyList(),
    val birdConnectionNeedsAttention: Boolean = false,
    val edgeMarginCustomized: Boolean = false,
    val recordingAlpha: Float = Prefs.BUBBLE_RECORDING_ALPHA_DEFAULT,
    val birdColor: String = app.fluffy.voice.overlay.BirdColors.DEFAULT,
    val edgeMarginMax: Int = Prefs.BUBBLE_EDGE_MARGIN_MAX,
    val legacyVoiceMarker: Boolean = false,
    val modelUnloadMinutes: Int = 0,
    val copyBirdDictationOnFailure: Boolean = false,
    val rememberLastDictation: Boolean = true,
    val dictionaryRegexEnabled: Boolean = false,
    /** The documents base did not open: settings read as defaults and are not kept. */
    val storageUnavailable: Boolean = false,
    val legacyBirdOptIn: Boolean? = null,
    val volumeDoublePress: Boolean = false,
    val birdClipboardMode: BirdClipboardMode = BirdClipboardMode.INSERT,
) {
    internal val volumeKeyUnavailable get() = volumeKey && !(serviceEnabled && serviceConnected)

    companion object {
        fun loading() = SettingsUiState(
            themeMode = UiThemeMode.SYSTEM,
            dynamicColor = UiAppearance().dynamicColor,
            bubbleSide = Prefs.BUBBLE_SIDE_RIGHT,
            bubbleSize = Prefs.BUBBLE_SIZE_DEFAULT,
            bubbleAlpha = Prefs.BUBBLE_ALPHA_DEFAULT,
            edgeMargin = Prefs.BUBBLE_EDGE_MARGIN_DEFAULT,
            recordingMode = RecordingModePrefs.AFTER_PAUSE,
            haptics = false,
            positionLocked = false,
            pause = Prefs.PAUSE_DEFAULT,
            accessSummary = "",
            voiceMarkerMode = VoiceMarkerMode.OFF,
            hideInSearch = false,
            appFilterSummary = "",
            keepScreenOn = false,
            autoStopMinutes = Prefs.AUTO_STOP_DEFAULT,
            serviceEnabled = false,
        )
    }
}

data class DiagnosticEventRow(
    val day: String,
    val time: String,
    val title: String,
    val detail: String? = null,
    val attention: Boolean = false,
    val category: String = "Приложение",
    val success: Boolean = false,
    val expandable: Boolean = false,
    val compact: String? = null,
)

sealed interface SettingsEvent {
    data object Back : SettingsEvent
    data class Change(val value: SettingsChange) : SettingsEvent
    data class SetDictionaryRegex(val enabled: Boolean) : SettingsEvent
    data object OpenDictionary : SettingsEvent
    data object OpenAppFilter : SettingsEvent
    data object OpenBenchmark : SettingsEvent
    data object OpenReview : SettingsEvent
    data object OpenAuthorizedApps : SettingsEvent
    data object OpenAccessibility : SettingsEvent
    data object OpenPrivacy : SettingsEvent
    data object OpenLicenses : SettingsEvent
    data object OpenSource : SettingsEvent
    data object ReplayOnboarding : SettingsEvent
    data object RequestVolumeKeyAccess : SettingsEvent
    data object OpenJournal : SettingsEvent
    data object ClearDiagnostics : SettingsEvent
    data object CopyDiagnostics : SettingsEvent
    data object ResetAppearance : SettingsEvent

    val updatesSnapshot: Boolean
        get() = this !is Back &&
            this !is OpenDictionary &&
            this !is OpenAppFilter &&
            this !is OpenBenchmark &&
            this !is OpenReview &&
            this !is OpenAuthorizedApps &&
            this !is OpenAccessibility &&
            this !is OpenJournal &&
            this !is OpenPrivacy &&
            this !is OpenLicenses &&
            this !is OpenSource &&
            this !is ReplayOnboarding &&
            this !is RequestVolumeKeyAccess &&
            this !is CopyDiagnostics
}
