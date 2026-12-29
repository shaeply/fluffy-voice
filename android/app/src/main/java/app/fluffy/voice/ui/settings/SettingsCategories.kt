package app.fluffy.voice.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.res.stringResource
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Regular
import com.adamglin.phosphoricons.regular.Waveform
import com.adamglin.phosphoricons.regular.BookOpenText
import com.adamglin.phosphoricons.regular.CreditCard
import com.adamglin.phosphoricons.regular.Copy
import com.adamglin.phosphoricons.regular.DeviceMobile
import com.adamglin.phosphoricons.regular.FileText
import com.adamglin.phosphoricons.regular.Gauge
import com.adamglin.phosphoricons.regular.GearSix
import com.adamglin.phosphoricons.regular.Globe
import com.adamglin.phosphoricons.regular.HandTap
import com.adamglin.phosphoricons.regular.Ghost
import com.adamglin.phosphoricons.regular.Info
import com.adamglin.phosphoricons.regular.Microphone
import com.adamglin.phosphoricons.regular.PauseCircle
import app.fluffy.voice.model.settings.MicrophoneMode
import com.adamglin.phosphoricons.regular.Palette
import com.adamglin.phosphoricons.regular.Question
import com.adamglin.phosphoricons.regular.ShieldCheck
import com.adamglin.phosphoricons.regular.Sparkle
import com.adamglin.phosphoricons.regular.Swatches
import com.adamglin.phosphoricons.regular.Tag
import com.adamglin.phosphoricons.regular.Timer
import com.adamglin.phosphoricons.regular.UserCircle
import com.adamglin.phosphoricons.regular.ArrowsLeftRight
import com.product.ui.SettingsActionCard
import app.fluffy.voice.R
import app.fluffy.voice.shared.SharedDictationDelivery
import app.fluffy.voice.shared.SharedDictationRules
import app.fluffy.voice.model.settings.SettingsChange
import app.fluffy.voice.model.settings.UiThemeMode
import app.fluffy.voice.model.settings.VoiceMarkerMode
import app.fluffy.voice.model.settings.BirdClipboardMode
import app.fluffy.voice.util.ModelUnloadPrefs
import app.fluffy.voice.util.Prefs

internal data class SettingChoice<T>(
    val value: T,
    val label: String,
)

@Composable
internal fun DictationSettings(
    state: SettingsUiState,
    onEvent: (SettingsEvent) -> Unit,
    onOpenBirdPage: (BirdSettingsPage) -> Unit,
) {
    SettingsSection {
        SettingsLinkRow(
            icon = PhosphorIcons.Regular.HandTap,
            title = "Управление диктовкой",
            summary = if (state.volumeKeyUnavailable) "Кнопке громкости нужен доступ к спецвозможностям"
                else "Кнопка громкости и завершение записи",
            onClick = { onOpenBirdPage(BirdSettingsPage.CONTROLS) },
        )
        SettingsDivider()
        SettingsLinkRow(
            icon = PhosphorIcons.Regular.BookOpenText,
            title = stringResource(R.string.dict_title),
            summary = stringResource(R.string.settings_dict_card_body),
            onClick = { onEvent(SettingsEvent.OpenDictionary) },
        )
    }
    SettingsSection("Запись и звук") {
        ChoiceValueRow(
            icon = PhosphorIcons.Regular.Microphone,
            title = "Микрофон",
            summary = if (state.microphoneMode == MicrophoneMode.HEADSET)
                "Если музыка в Bluetooth-наушниках продолжит играть, запись пойдёт с телефона" else null,
            selected = state.microphoneMode,
            choices = listOf(
                SettingChoice(MicrophoneMode.HEADSET, "Гарнитура, если подключена"),
                SettingChoice(MicrophoneMode.PHONE, "Телефон"),
            ),
            onSelected = { onEvent(SettingsEvent.Change(SettingsChange.SetHeadsetMicrophone(it))) },
        )
        SettingsDivider()
        SettingsSwitchRow(
            icon = PhosphorIcons.Regular.PauseCircle,
            title = "Приостанавливать музыку при диктовке",
            summary = "Пауза и продолжение после записи зависят от плеера",
            checked = state.pauseMediaForDictation,
            onCheckedChange = { onEvent(SettingsEvent.Change(SettingsChange.SetPauseMediaForDictation(it))) },
        )
        SettingsDivider()
        ChoiceValueRow(
            icon = PhosphorIcons.Regular.Timer,
            title = "Пауза после речи",
            summary = "Длинная пауза помогает говорить медленнее, не разрывая фразу",
            selected = state.pause,
            choices = listOf(
                SettingChoice(Prefs.PAUSE_AUTO, "Авто"),
                SettingChoice(Prefs.PAUSE_SHORT, "Короткая · 0,5 с"),
                SettingChoice(Prefs.PAUSE_MEDIUM, "Средняя · 1 с"),
                SettingChoice(Prefs.PAUSE_LONG, "Длинная · 2 с"),
            ),
            onSelected = { onEvent(SettingsEvent.Change(SettingsChange.SetPause(it))) },
        )
        SettingsDivider()
        SettingsSwitchRow(
            icon = PhosphorIcons.Regular.DeviceMobile,
            title = "Не блокировать экран",
            summary = if (state.keepScreenOn) {
                "Пока Fluffy записывает речь"
            } else {
                "Android блокирует экран как обычно"
            },
            checked = state.keepScreenOn,
            onCheckedChange = { onEvent(SettingsEvent.Change(SettingsChange.SetKeepScreenOn(it))) },
        )
        if (state.keepScreenOn) {
            SettingsDivider()
            ChoiceValueRow(
                icon = PhosphorIcons.Regular.Timer,
                title = "Остановить запись через",
                selected = state.autoStopMinutes,
                choices = listOf(
                    SettingChoice(Prefs.AUTO_STOP_5M, "5 минут"),
                    SettingChoice(Prefs.AUTO_STOP_10M, "10 минут"),
                    SettingChoice(Prefs.AUTO_STOP_15M, "15 минут"),
                    SettingChoice(Prefs.AUTO_STOP_1H, "1 час"),
                    SettingChoice(Prefs.AUTO_STOP_3H, "3 часа"),
                    SettingChoice(Prefs.AUTO_STOP_OFF, "Без ограничения"),
                ),
                onSelected = { onEvent(SettingsEvent.Change(SettingsChange.SetAutoStop(it))) },
            )
        }
    }
    SettingsSection("Текст и вставка") {
        ChoiceValueRow(
            icon = PhosphorIcons.Regular.Tag,
            title = "Помечать голосовой текст",
            summary = if (state.legacyVoiceMarker) "Дописывает «[текст распознан с голоса]» на новой строке после каждой диктовки."
                else voiceMarkerSummary(state.voiceMarkerMode).takeUnless { state.voiceMarkerMode == VoiceMarkerMode.OFF },
            selected = state.voiceMarkerMode,
            choices = listOf(
                SettingChoice(VoiceMarkerMode.OFF, "Не помечать"),
                SettingChoice(VoiceMarkerMode.MICROPHONE, "Краткий — 🔊 в начале"),
                SettingChoice(VoiceMarkerMode.TEXT, "Подробный — строка в конце"),
            ),
            onSelected = { onEvent(SettingsEvent.Change(SettingsChange.SetVoiceMarkerMode(it))) },
        )
        SettingsDivider()
        ChoiceValueRow(
            icon = PhosphorIcons.Regular.Copy,
            title = stringResource(R.string.bird_dictation_result),
            summary = if (state.birdClipboardMode == BirdClipboardMode.INSERT_AND_COPY)
                stringResource(R.string.bird_dictation_insert_and_copy_summary) else null,
            selected = state.birdClipboardMode,
            choices = listOf(
                SettingChoice(BirdClipboardMode.INSERT, stringResource(R.string.bird_dictation_insert)),
                SettingChoice(BirdClipboardMode.INSERT_AND_COPY, stringResource(R.string.bird_dictation_insert_and_copy)),
                SettingChoice(BirdClipboardMode.COPY_ONLY, stringResource(R.string.bird_dictation_copy_only)),
            ),
            enabled = !state.storageUnavailable,
            onSelected = { onEvent(SettingsEvent.Change(SettingsChange.SetBirdClipboardMode(it))) },
        )
        if (state.birdClipboardMode == BirdClipboardMode.INSERT) {
            SettingsDivider()
            SettingsSwitchRow(
                icon = PhosphorIcons.Regular.Copy,
                title = stringResource(R.string.settings_copy_bird_dictation),
                summary = stringResource(R.string.settings_copy_bird_dictation_description),
                checked = state.copyBirdDictationOnFailure,
                enabled = !state.storageUnavailable,
                onCheckedChange = { onEvent(SettingsEvent.Change(SettingsChange.SetCopyBirdDictationOnFailure(it))) },
            )
        }
    }
    SettingsSection("Память и история") {
        SettingsSwitchRow(
            icon = PhosphorIcons.Regular.FileText,
            title = "Сохранять недавнюю запись",
            summary = "Только в памяти, до следующей диктовки. Скопировать её можно на главном экране",
            checked = state.rememberLastDictation,
            onCheckedChange = { onEvent(SettingsEvent.Change(SettingsChange.SetRememberLastDictation(it))) },
        )
        SettingsDivider()
        ChoiceValueRow(
            icon = PhosphorIcons.Regular.Timer,
            title = "Выгружать модель из памяти",
            summary = "После простоя. Следующая диктовка займёт чуть больше времени",
            selected = state.modelUnloadMinutes,
            choices = ModelUnloadPrefs.options.map { minutes ->
                SettingChoice(minutes, if (minutes == 0) "Никогда" else "Через $minutes мин")
            },
            onSelected = { onEvent(SettingsEvent.Change(SettingsChange.SetModelUnloadMinutes(it))) },
        )
    }
}

@Composable
internal fun ApplicationSettings(
    state: SettingsUiState,
    openAbout: () -> Unit,
    onEvent: (SettingsEvent) -> Unit,
) {
    SettingsSection("Оформление") {
        ChoiceValueRow(
            icon = PhosphorIcons.Regular.Palette,
            title = "Тема приложения",
            selected = state.themeMode,
            choices = listOf(
                SettingChoice(UiThemeMode.SYSTEM, "Как в системе"),
                SettingChoice(UiThemeMode.LIGHT, "Светлая"),
                SettingChoice(UiThemeMode.DARK, "Тёмная"),
                SettingChoice(UiThemeMode.AMOLED, "AMOLED"),
            ),
            onSelected = { onEvent(SettingsEvent.Change(SettingsChange.SetThemeMode(it))) },
        )
        SettingsDivider()
        SettingsSwitchRow(
            icon = PhosphorIcons.Regular.Swatches,
            title = "Цвета системы",
            summary = "Подстраивать палитру под обои устройства",
            checked = state.dynamicColor,
            onCheckedChange = { onEvent(SettingsEvent.Change(SettingsChange.SetDynamicColor(it))) },
        )
    }
    if (state.volumeKey || state.serviceEnabled) SettingsSection("Системный доступ") {
        SettingsLinkRow(
            icon = PhosphorIcons.Regular.ShieldCheck,
            title = "Спецвозможности Android",
            summary = "Облачко поверх приложений и удержание кнопки громкости",
            value = when {
                !state.serviceEnabled -> "Выключено"
                !state.serviceConnected -> "Нет связи со службой"
                else -> "Включено"
            },
            onClick = { onEvent(SettingsEvent.OpenAccessibility) },
        )
    }
    SettingsSection("Справка") {
        SettingsLinkRow(
            icon = PhosphorIcons.Regular.Question, title = "Как начать",
            summary = "Повторить знакомство с Fluffy",
            onClick = { onEvent(SettingsEvent.ReplayOnboarding) },
        )
        SettingsDivider()
        SettingsLinkRow(
            icon = PhosphorIcons.Regular.FileText, title = "Логи",
            onClick = { onEvent(SettingsEvent.OpenJournal) },
        )
        SettingsDivider()
        SettingsLinkRow(
            icon = PhosphorIcons.Regular.Gauge, title = "Скорость распознавания",
            value = state.benchmarkSpeed,
            valueAtEnd = true,
            onClick = { onEvent(SettingsEvent.OpenBenchmark) },
        )
        SettingsDivider()
        SettingsLinkRow(
            icon = PhosphorIcons.Regular.Info, title = stringResource(R.string.about_title),
            summary = "Версия, отзыв и ссылки", onClick = openAbout,
        )
    }
}

@Composable
internal fun <T> ChoiceValueRow(
    title: String,
    summary: String? = null,
    selected: T,
    choices: List<SettingChoice<T>>,
    icon: ImageVector,
    enabled: Boolean = true,
    onSelected: (T) -> Unit,
) {
    var sheetOpen by remember { mutableStateOf(false) }
    val current = choices.firstOrNull { it.value == selected } ?: choices.last()

    SettingsLinkRow(
        icon = icon,
        title = title,
        summary = summary,
        value = current.label,
        enabled = enabled,
        onClick = { sheetOpen = true },
    )
    if (sheetOpen && enabled) {
        SettingsChoiceSheet(
            title = title,
            selected = current,
            options = choices,
            optionLabel = SettingChoice<T>::label,
            onSelected = { onSelected(it.value) },
            onDismissRequest = { sheetOpen = false },
        )
    }
}

private fun voiceMarkerSummary(mode: VoiceMarkerMode): String {
    val minimum = SharedDictationRules.minimumCharacters
    return when (mode) {
        VoiceMarkerMode.OFF ->
            "Показывает собеседнику, что длинное сообщение продиктовано · от $minimum символов"
        VoiceMarkerMode.MICROPHONE ->
            "🔊 добавляется перед текстом · только от $minimum символов"
        VoiceMarkerMode.TEXT ->
            "В конце отдельная строка «${SharedDictationDelivery.signature}» · только от $minimum символов"
    }
}
