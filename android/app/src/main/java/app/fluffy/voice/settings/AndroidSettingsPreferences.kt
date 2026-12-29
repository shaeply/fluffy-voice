package app.fluffy.voice.settings

import android.content.Context
import app.fluffy.voice.model.settings.MicrophoneMode
import app.fluffy.voice.util.MicrophonePrefs
import app.fluffy.voice.model.settings.BirdClipboardMode
import app.fluffy.voice.model.settings.SettingsChange
import app.fluffy.voice.transcriber.OfflineTranscriber
import app.fluffy.voice.settings.SettingsPreferences
import app.fluffy.voice.util.HomePreferences
import app.fluffy.voice.util.Prefs
import app.fluffy.voice.util.VolumeKeyPrefs
import app.fluffy.voice.util.ApiOnlyPrefs
import app.fluffy.voice.util.RecordingModePrefs
import app.fluffy.voice.util.UiAppearancePrefs
import app.fluffy.voice.util.VoiceMarkerPrefs

internal class AndroidSettingsPreferences(context: Context) : SettingsPreferences {
    private val context = context.applicationContext

    override fun persist(change: SettingsChange) {
        when (change) {
            is SettingsChange.SetThemeMode -> UiAppearancePrefs.setThemeMode(context, change.value)
            is SettingsChange.SetDynamicColor -> UiAppearancePrefs.setDynamicColor(context, change.enabled)
            is SettingsChange.SetBubbleSide -> Prefs.setBubbleSide(context, change.value)
            is SettingsChange.SetBubbleSize -> Prefs.setBubbleSize(context, change.value)
            is SettingsChange.SetBubbleAlpha -> Prefs.setBubbleAlpha(context, change.value)
            is SettingsChange.SetBubbleRecordingAlpha -> Prefs.setBubbleRecordingAlpha(context, change.value)
            is SettingsChange.SetBirdColor -> Prefs.setBirdColor(context, change.value)
            is SettingsChange.SetEdgeMargin -> Prefs.setBubbleEdgeMargin(context, change.value)
            is SettingsChange.SetRecordingMode -> RecordingModePrefs.write(context, change.value)
            is SettingsChange.SetHaptics -> Prefs.setHapticsEnabled(context, change.enabled)
            is SettingsChange.SetVolumeKey -> VolumeKeyPrefs.setEnabled(context, change.enabled)
            is SettingsChange.SetVolumeKeyHideBird -> VolumeKeyPrefs.setHideBird(context, change.enabled)
            is SettingsChange.SetApiOnly -> ApiOnlyPrefs.setEnabled(context, change.enabled)
            is SettingsChange.SetVolumeDoublePress -> VolumeKeyPrefs.setDoublePressEnabled(context, change.enabled)
            is SettingsChange.SetPositionLocked -> Prefs.setBubblePositionLocked(context, change.enabled)
            is SettingsChange.SetHeadsetMicrophone -> MicrophonePrefs.setMode(context, change.mode)
            is SettingsChange.SetPauseMediaForDictation -> MicrophonePrefs.setPauseMedia(context, change.enabled)
            is SettingsChange.SetPause -> Prefs.setPauseLength(context, change.value)
            is SettingsChange.SetVoiceMarkerMode -> VoiceMarkerPrefs.write(context, change.mode)
            is SettingsChange.SetHideInSearch -> Prefs.setHideInSearchEnabled(context, change.enabled)
            is SettingsChange.SetKeepScreenOn -> Prefs.setKeepScreenOnEnabled(context, change.enabled)
            is SettingsChange.SetCopyBirdDictationOnFailure -> BirdClipboardPreferences.setEnabled(context, change.enabled)
            is SettingsChange.SetBirdClipboardMode -> BirdClipboardPreferences.setMode(context, change.mode)
            is SettingsChange.SetRememberLastDictation ->
                app.fluffy.voice.service.LastDictation.setEnabled(context, change.enabled)
            is SettingsChange.SetModelUnloadMinutes -> OfflineTranscriber.setModelUnloadMinutes(context, change.minutes)
            is SettingsChange.SetAutoStop -> Prefs.setAutoStopMinutes(context, change.minutes)
        }
    }

    override fun resetAppearance() {
        Prefs.setBubbleSize(context, Prefs.BUBBLE_SIZE_DEFAULT)
        Prefs.setBubbleSide(context, Prefs.BUBBLE_SIDE_RIGHT)
        Prefs.setBubbleAlpha(context, Prefs.BUBBLE_ALPHA_DEFAULT)
        Prefs.setBubbleRecordingAlpha(context, Prefs.BUBBLE_RECORDING_ALPHA_DEFAULT)
        Prefs.setBirdColor(context, app.fluffy.voice.overlay.BirdColors.DEFAULT)
        Prefs.clearBubbleEdgeMargin(context)
    }

    override fun reset() {
        UiAppearancePrefs.reset(context)
        resetAppearance()
        Prefs.setHapticsEnabled(context, false)
        Prefs.setHideInSearchEnabled(context, false)
        Prefs.resetBubbleY(context)
        MicrophonePrefs.setMode(context, MicrophoneMode.HEADSET)
        MicrophonePrefs.setPauseMedia(context, true)
        Prefs.setPauseLength(context, Prefs.PAUSE_DEFAULT)
        HomePreferences.setShowDictionaryOnHome(
            context,
            HomePreferences.DEFAULT_SHOW_DICTIONARY_ON_HOME,
        )
        Prefs.setKeepScreenOnEnabled(context, false)
        BirdClipboardPreferences.setEnabled(context, false)
        BirdClipboardPreferences.setMode(context, BirdClipboardMode.INSERT)
        app.fluffy.voice.service.LastDictation.setEnabled(context, false)
        Prefs.setAutoStopMinutes(context, Prefs.AUTO_STOP_DEFAULT)
        OfflineTranscriber.setModelUnloadMinutes(context, 0)
        RecordingModePrefs.write(context, RecordingModePrefs.AFTER_PAUSE)
        ApiOnlyPrefs.setEnabled(context, false)
    }
}
