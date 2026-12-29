package app.fluffy.voice.ui.home


data class HomeUiState(
    val ready: Boolean,
    val headline: String,
    val supportingText: String,
    val issues: List<SetupIssue>,
    val statistics: StatisticsState,
    val dictionary: DictionarySummaryState = DictionarySummaryState(),
    val lastDictation: String? = null,
    val lastDictationOriginal: String? = null,
    val volumeKeyUnavailable: Boolean = false,
) {
    companion object {
        fun loading() = HomeUiState(
            ready = false,
            headline = "Fluffy",
            supportingText = "Проверяем готовность…",
            issues = emptyList(),
            statistics = StatisticsState(),
        )
    }
}

data class StatisticsState(
    val wordsToday: Long = 0,
    val wordsTotal: Long = 0,
    val voiceSeconds: Long = 0,
    val wordHistory: List<Long> = List(14) { 0L },
    val voiceSecondHistory: List<Long> = List(14) { 0L },
    val input: app.fluffy.voice.stats.InputHistory = app.fluffy.voice.stats.InputHistory(),
)

data class DictionarySummaryState(
    val enabled: Boolean = false,
    val visible: Boolean = false,
)

internal fun shouldShowDictionaryCard(state: DictionarySummaryState): Boolean = state.visible

internal fun dictionaryStatusLabel(state: DictionarySummaryState): String =
    if (state.enabled) "Включён" else "Выключен"

enum class SetupIssue {
    MICROPHONE,
    ACCESSIBILITY,
    ACCESSIBILITY_RESTART,
    AUTOSTART,
    ACCESSIBILITY_SHORTCUT,
    BATTERY,
}

sealed interface HomeEvent {
    data class OpenSection(val page: app.fluffy.voice.ui.settings.SettingsPage) : HomeEvent
    data object OpenBird : HomeEvent
    data object OpenSettings : HomeEvent
    data object OpenDictionary : HomeEvent
    data object OpenApi : HomeEvent
    data object OpenReview : HomeEvent
    data object OpenAccessibility : HomeEvent
    data object OpenAutostart : HomeEvent
    data object RepairDictation : HomeEvent
    data object RequestMicrophone : HomeEvent
    data object RequestBattery : HomeEvent
}

internal fun Long.compactNumber(): String = when {
    this < 1_000 -> toString()
    this < 1_000_000 -> {
        val value = this / 1_000.0
        if (value >= 10 || value % 1.0 == 0.0) "${value.toInt()} тыс."
        else "${String.format(java.util.Locale.forLanguageTag("ru"), "%.1f", value)} тыс."
    }
    else -> {
        val value = this / 1_000_000.0
        "${String.format(java.util.Locale.forLanguageTag("ru"), "%.1f", value)} млн"
    }
}
