package app.fluffy.voice.ui.settings

import android.content.Context
import app.fluffy.voice.R
import app.fluffy.voice.diagnostics.AppLifecycleDiagnostics
import app.fluffy.voice.util.AccessibilityHelper
import app.fluffy.voice.util.BenchmarkResultStore
import app.fluffy.voice.util.ModelUnloadPrefs
import app.fluffy.voice.util.MicrophonePrefs
import app.fluffy.voice.settings.BirdClipboardPreferences
import app.fluffy.voice.util.DictionaryRegexPrefs
import app.fluffy.voice.util.Prefs
import app.fluffy.voice.util.VolumeKeyPrefs
import app.fluffy.voice.util.ApiOnlyPrefs
import app.fluffy.voice.util.RecordingModePrefs
import app.fluffy.voice.util.UiAppearancePrefs
import app.fluffy.voice.util.VoiceMarkerPrefs

/**
 * Read-only bridge to the existing 1.x stores. No settings are renamed or
 * copied, so an in-place RuStore update sees exactly the user's prior values.
 */
class SettingsSnapshotReader(context: Context) {
    private val appContext = context.applicationContext

    fun read(): SettingsUiState {
        val appearance = UiAppearancePrefs.read(appContext)
        val birdServiceEnabled = AccessibilityHelper.isLiteServiceEnabled(appContext)
        val serviceConnected = AppLifecycleDiagnostics.serviceConnected.value
        return SettingsUiState(
            storageUnavailable = app.fluffy.voice.storage.FluffyPreferences.unavailable(appContext),
            themeMode = appearance.themeMode,
            dynamicColor = appearance.dynamicColor,
            bubbleSide = Prefs.getBubbleSide(appContext),
            bubbleSize = Prefs.getBubbleSize(appContext),
            bubbleAlpha = Prefs.getBubbleAlpha(appContext),
            edgeMargin = Prefs.getBubbleEdgeMargin(appContext),
            recordingAlpha = Prefs.getBubbleRecordingAlpha(appContext),
            birdColor = Prefs.getBirdColor(appContext),
            edgeMarginMax = Prefs.bubbleEdgeMarginMax(appContext),
            edgeMarginCustomized = app.fluffy.voice.overlay.BubblePlacement.hasCustomMargin(appContext),
            recordingMode = RecordingModePrefs.read(appContext),
            haptics = Prefs.isHapticsEnabled(appContext),
            volumeKey = VolumeKeyPrefs.isEnabled(appContext),
            volumeKeyHideBird = VolumeKeyPrefs.isHideBird(appContext),
            apiOnly = ApiOnlyPrefs.isEnabled(appContext),
            volumeDoublePress = VolumeKeyPrefs.doublePressEnabled(appContext),
            positionLocked = Prefs.isBubblePositionLocked(appContext),
            pause = Prefs.getPauseLength(appContext),
            microphoneMode = MicrophonePrefs.mode(appContext),
            pauseMediaForDictation = MicrophonePrefs.pauseMedia(appContext),
            accessSummary = "",            voiceMarkerMode = VoiceMarkerPrefs.read(appContext),
            legacyVoiceMarker = VoiceMarkerPrefs.deliveryMarker(appContext) == "legacy_text",
            hideInSearch = Prefs.isHideInSearchEnabled(appContext),
            appFilterSummary = appFilterSummary(),
            benchmarkSpeed = BenchmarkResultStore.lastSpeedLabel(appContext),
            keepScreenOn = Prefs.isKeepScreenOnEnabled(appContext),
            copyBirdDictationOnFailure = BirdClipboardPreferences.isEnabled(appContext),
            birdClipboardMode = BirdClipboardPreferences.mode(appContext),
            rememberLastDictation = app.fluffy.voice.service.LastDictation.isEnabled(appContext),
            dictionaryRegexEnabled = DictionaryRegexPrefs.read(appContext),
            modelUnloadMinutes = ModelUnloadPrefs.read(appContext),
            autoStopMinutes = Prefs.getAutoStopMinutes(appContext),
            serviceEnabled = birdServiceEnabled,
            serviceConnected = serviceConnected,
            diagnosticEvents = localDiagnosticRows(appContext),
            birdConnectionNeedsAttention = birdConnectionNeedsAttention(birdServiceEnabled, serviceConnected),
        )
    }

    private fun appFilterSummary(): String {
        val mode = Prefs.getAppFilterMode(appContext)
        val count = Prefs.getAppFilterPackages(appContext).size
        return when {
            count == 0 -> appContext.getString(R.string.settings_app_filter_body_all)
            mode == Prefs.APP_FILTER_WHITELIST ->
                appContext.getString(R.string.settings_app_filter_body_whitelist, count)
            else -> appContext.getString(R.string.settings_app_filter_body_blacklist, count)
        }
    }
}
