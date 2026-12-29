package app.fluffy.voice.ui.home

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.PowerManager
import androidx.core.content.ContextCompat
import app.fluffy.voice.stats.StatsStore
import app.fluffy.voice.diagnostics.AppLifecycleDiagnostics
import app.fluffy.voice.util.AccessibilityHelper
import app.fluffy.voice.util.HomePreferences
import app.fluffy.voice.util.Prefs
import app.fluffy.voice.util.VolumeKeyPrefs
import app.fluffy.voice.util.XiaomiShell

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
        val birdReady = accessibilityReady && !shortcutEnabled
        val ready = microphoneReady && birdReady

        val issues = buildList {
            if (!microphoneReady) add(SetupIssue.MICROPHONE)
            if (!accessibilityEnabled) add(SetupIssue.ACCESSIBILITY)
            if (accessibilityEnabled && !accessibilityReady) {
                add(SetupIssue.ACCESSIBILITY_RESTART)
                if (XiaomiShell.detected) add(SetupIssue.AUTOSTART)
            }
            if (accessibilityReady && shortcutEnabled) add(SetupIssue.ACCESSIBILITY_SHORTCUT)
            if (!batteryReady) add(SetupIssue.BATTERY)
        }
        val headline = when {
            justFinished && ready -> "Всё готово"
            ready -> "Говорите свободно"
            else -> "Завершите настройку"
        }
        val supporting = when {
            justFinished && ready -> "Облачко уже ждёт команды"
            ready -> "Текст появляется там, где стоит курсор"
            else -> "Исправьте пункты ниже — займёт меньше минуты"
        }
        val lastDictation = app.fluffy.voice.service.LastDictation.peek(appContext)
        return HomeUiState(
            ready = ready,
            volumeKeyUnavailable = VolumeKeyPrefs.isEnabled(appContext) &&
                !(accessibilityEnabled && AppLifecycleDiagnostics.serviceConnected.value),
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
            app.fluffy.voice.stats.InputStatisticsStore.get(appContext).history()
        } catch (_: android.database.SQLException) {
            app.fluffy.voice.stats.InputHistory()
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
