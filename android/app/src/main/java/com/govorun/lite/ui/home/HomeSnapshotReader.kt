package com.govorun.lite.ui.home

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.PowerManager
import androidx.core.content.ContextCompat
import com.govorun.lite.stats.StatsStore
import com.govorun.lite.diagnostics.AppLifecycleDiagnostics
import com.govorun.lite.util.AccessibilityHelper
import com.govorun.lite.util.DictationSurface
import com.govorun.lite.util.DictationSurfaceSettings
import com.govorun.lite.util.DictationSurfaceSettings.KeyboardSelection
import com.govorun.lite.util.HomePreferences
import com.govorun.lite.util.Prefs
import com.govorun.lite.util.VolumeKeyPrefs
import com.govorun.lite.util.XiaomiShell

/**
 * Android-backed snapshot boundary for the Compose home screen.
 *
 * It deliberately reuses the 1.x stores instead of introducing a second
 * preferences schema. The class only reads; mutations stay in MainActivity.
 */
class HomeSnapshotReader(context: Context) {
    private val appContext = context.applicationContext

    fun read(justFinished: Boolean): HomeUiState {
        val microphoneReady = ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.RECORD_AUDIO,
        ) == PackageManager.PERMISSION_GRANTED
        val accessibilityEnabled = AccessibilityHelper.isLiteServiceEnabled(appContext)
        // The in-process connection flag is the only reliable sign of a live bird:
        // MIUI/HyperOS keep the service switched on after unloading its process.
        val accessibilityReady = AccessibilityHelper.isLiteServiceOperational(appContext) &&
            AppLifecycleDiagnostics.serviceConnected.value
        val shortcutEnabled = AccessibilityHelper.isLiteShortcutEnabled(appContext)
        val batteryReady = (appContext.getSystemService(Context.POWER_SERVICE) as? PowerManager)
            ?.isIgnoringBatteryOptimizations(appContext.packageName) == true
        val keyboard = DictationSurfaceSettings.keyboardSelection(appContext)
        val surface = DictationSurfaceSettings.current(appContext, keyboard)
        val needsChoice = DictationSurfaceSettings.needsChoice(appContext, surface, accessibilityEnabled)
        val keyboardMode = surface == DictationSurface.KEYBOARD
        val keyboardReady = keyboard == KeyboardSelection.GOVORUN
        val birdKeyboardReady = keyboard == KeyboardSelection.OTHER
        val birdReady = !keyboardMode && !needsChoice && birdKeyboardReady && accessibilityReady && !shortcutEnabled
        val ready = microphoneReady && (keyboardReady || birdReady)

        val issues = buildList {
            if (!microphoneReady) add(SetupIssue.MICROPHONE)
            if (needsChoice) add(SetupIssue.CHOOSE_SURFACE)
            if (keyboardMode && !keyboardReady) {
                add(if (DictationSurfaceSettings.keyboardEnabled(appContext)) SetupIssue.KEYBOARD else SetupIssue.ENABLE_KEYBOARD)
            }
            if (!keyboardMode && !needsChoice) {
                if (!birdKeyboardReady) add(SetupIssue.OTHER_KEYBOARD)
                if (!accessibilityEnabled) add(SetupIssue.ACCESSIBILITY)
                if (accessibilityEnabled && !accessibilityReady) {
                    add(SetupIssue.ACCESSIBILITY_RESTART)
                    if (XiaomiShell.detected) add(SetupIssue.AUTOSTART)
                }
                if (accessibilityReady && shortcutEnabled) add(SetupIssue.ACCESSIBILITY_SHORTCUT)
                if (!batteryReady) add(SetupIssue.BATTERY)
            }
        }
        val headline = when {
            justFinished && ready -> "Всё готово"
            ready -> "Говорите свободно"
            else -> "Завершите настройку"
        }
        val supporting = when {
            justFinished && keyboardReady && ready -> "Птичка уже на клавиатуре"
            justFinished && ready -> "Говорун уже ждёт рядом с клавиатурой"
            ready -> "Текст появляется там, где стоит курсор"
            else -> "Исправьте пункты ниже — займёт меньше минуты"
        }
        val lastDictation = com.govorun.lite.service.LastDictation.peek(appContext)
        return HomeUiState(
            ready = ready,
            keyboardReady = keyboardReady,
            volumeKeyUnavailable = keyboardMode && VolumeKeyPrefs.isEnabled(appContext) &&
                !(accessibilityEnabled && AppLifecycleDiagnostics.serviceConnected.value),
            showKeyboardIntro = HomePreferences.keyboardIntroVisible(appContext),
            dictationSurface = surface,
            headline = headline,
            supportingText = supporting,
            issues = issues,
            statistics = statisticsState(),
            lastDictation = lastDictation?.text,
            lastDictationOriginal = lastDictation?.original,
            dictionary = DictionarySummaryState(
                enabled = Prefs.isDictionaryEnabled(appContext),
                visible = HomePreferences.showDictionaryOnHome(appContext),
            ),
        )
    }

    private fun statisticsState(): StatisticsState {
        val input = try {
            com.govorun.lite.stats.InputStatisticsStore.get(appContext).history()
        } catch (_: android.database.SQLException) {
            com.govorun.lite.stats.InputHistory()
        }
        return StatisticsState(
            input = input,
            wordsToday = StatsStore.getWordsToday(appContext),
            wordsTotal = StatsStore.getWords(appContext),
            voiceSeconds = StatsStore.getSeconds(appContext),
            wordHistory = StatsStore.getWordHistory(appContext, days = 14),
            voiceSecondHistory = StatsStore.getSecondHistory(appContext, days = 14),
        )
    }
}
