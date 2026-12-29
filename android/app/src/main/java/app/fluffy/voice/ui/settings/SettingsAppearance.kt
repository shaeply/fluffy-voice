package app.fluffy.voice.ui.settings

import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.clickable
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.res.stringResource
import app.fluffy.voice.R
import app.fluffy.voice.overlay.BirdColors
import androidx.compose.material3.Icon
import androidx.compose.ui.platform.LocalContext
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Regular
import com.adamglin.phosphoricons.regular.AppWindow
import com.adamglin.phosphoricons.regular.Check
import com.adamglin.phosphoricons.regular.MagnifyingGlass
import com.adamglin.phosphoricons.regular.SquaresFour
import com.adamglin.phosphoricons.regular.SpeakerHigh
import com.adamglin.phosphoricons.regular.Timer
import com.adamglin.phosphoricons.regular.Vibrate
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import app.fluffy.voice.model.settings.SettingsChange
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.fluffy.voice.ui.design.FluffySpacing
import app.fluffy.voice.util.Prefs
import app.fluffy.voice.util.RecordingModePrefs
import com.product.ui.ProductModalSheet
import com.product.ui.SettingsSliderRow
import com.product.ui.ProductTokens
import com.product.ui.SettingsCells
import kotlin.math.roundToInt

internal enum class BirdSettingsPage(val title: String) {
    APPEARANCE("Облачко"),
    CONTROLS("Управление диктовкой"),
    VISIBILITY("Где показывать облачко"),
}

@Composable
internal fun BirdSettingsDetails(
    page: BirdSettingsPage,
    state: SettingsUiState,
    onEvent: (SettingsEvent) -> Unit,
    onOpen: (BirdSettingsPage) -> Unit,
) {
    when (page) {
        BirdSettingsPage.APPEARANCE -> {
            SettingsSection("Показ") {
                SettingsLinkRow(
                    PhosphorIcons.Regular.AppWindow, "Где показывать", state.appFilterSummary,
                    onClick = { onOpen(BirdSettingsPage.VISIBILITY) },
                )
                if (!state.serviceEnabled) {
                    SettingsDivider()
                    SettingsLinkRow(
                        icon = PhosphorIcons.Regular.AppWindow,
                        title = "Разрешить облачко",
                        summary = "Для показа поверх приложений откройте спецвозможности Android",
                        onClick = { onEvent(SettingsEvent.OpenAccessibility) },
                    )
                }
            }
            FloatingBirdSettings(state, onEvent)
        }
        BirdSettingsPage.CONTROLS -> BirdControlSettings(state, onEvent)
        BirdSettingsPage.VISIBILITY -> BirdVisibilitySettings(state, onEvent)
    }
}

@Composable
private fun FloatingBirdSettings(state: SettingsUiState, onEvent: (SettingsEvent) -> Unit) {
    SettingsSection("Положение") {
        BubbleSideSetting(state.bubbleSide) { onEvent(SettingsEvent.Change(SettingsChange.SetBubbleSide(it))) }
        SettingsDivider()
        SettingsSliderRow(
            title = "Отступ от края",
            valueText = if (state.edgeMarginCustomized) "${state.edgeMargin} dp" else "Стандартный",
            value = state.edgeMargin.coerceAtMost(state.edgeMarginMax).toFloat(),
            range = Prefs.BUBBLE_EDGE_MARGIN_MIN.toFloat()..state.edgeMarginMax.toFloat(),
            steps = (state.edgeMarginMax - Prefs.BUBBLE_EDGE_MARGIN_MIN) / Prefs.BUBBLE_EDGE_MARGIN_STEP - 1,
            onValueChange = { onEvent(SettingsEvent.Change(SettingsChange.SetEdgeMargin(it.roundToInt()))) },
        )
        SettingsDivider()
        SettingsSwitchRow(
            title = "Зафиксировать позицию",
            checked = state.positionLocked,
            onCheckedChange = { onEvent(SettingsEvent.Change(SettingsChange.SetPositionLocked(it))) },
        )
    }
    SettingsSection("Оформление") {
        SettingsSliderRow(
            title = "Размер",
            valueText = percent(state.bubbleSize),
            value = state.bubbleSize,
            range = Prefs.BUBBLE_SIZE_MIN..Prefs.BUBBLE_SIZE_MAX,
            steps = 7,
            onValueChange = { onEvent(SettingsEvent.Change(SettingsChange.SetBubbleSize(it))) },
        )
        SettingsDivider()
        BirdColorSetting(state.birdColor) { onEvent(SettingsEvent.Change(SettingsChange.SetBirdColor(it))) }
        SettingsDivider()
        SettingsSliderRow(
            title = "Прозрачность в покое",
            valueText = percent(state.bubbleAlpha),
            value = state.bubbleAlpha,
            range = Prefs.BUBBLE_ALPHA_MIN..Prefs.BUBBLE_ALPHA_MAX,
            steps = 13,
            onValueChange = { onEvent(SettingsEvent.Change(SettingsChange.SetBubbleAlpha(it))) },
        )
        SettingsDivider()
        SettingsSliderRow(
            title = "Прозрачность при записи",
            valueText = percent(state.recordingAlpha),
            value = state.recordingAlpha,
            range = Prefs.BUBBLE_ALPHA_MIN..Prefs.BUBBLE_ALPHA_MAX,
            steps = 13,
            onValueChange = { onEvent(SettingsEvent.Change(SettingsChange.SetBubbleRecordingAlpha(it))) },
        )
    }
    SettingsSection {
        SettingsLinkRow(
            title = "Сбросить внешний вид",
            onClick = { onEvent(SettingsEvent.ResetAppearance) },
        )
    }
}

private fun percent(value: Float) = (value * 100).roundToInt().toString() + "%"

@Composable
private fun BirdControlSettings(state: SettingsUiState, onEvent: (SettingsEvent) -> Unit) {
    SettingsSection("Кнопка диктовки") {
        RecordingModeSetting(state.recordingMode) {
            onEvent(SettingsEvent.Change(SettingsChange.SetRecordingMode(it)))
        }
        SettingsDivider()
        SettingsSwitchRow(
            title = "Вибрация облачка",
            summary = "Отклик при записи и двойной сигнал при ошибке",
            checked = state.haptics,
            onCheckedChange = { onEvent(SettingsEvent.Change(SettingsChange.SetHaptics(it))) },
            icon = PhosphorIcons.Regular.Vibrate,
        )
    }
    SettingsSection("Дополнительно") {
        VolumeKeySetting(
            checked = state.volumeKey,
            accessibilityEnabled = state.serviceEnabled,
            unavailable = state.volumeKeyUnavailable,
            onChange = { onEvent(SettingsEvent.Change(SettingsChange.SetVolumeKey(it))) },
            onAccessibility = { onEvent(SettingsEvent.RequestVolumeKeyAccess) },
            onRecover = { onEvent(SettingsEvent.OpenAccessibility) },
        )
        SettingsDivider()
        SettingsSwitchRow(
            title = "Не показывать облачко",
            summary = if (!state.volumeKey) "Сначала включите диктовку кнопкой уменьшения громкости"
                else "Облачко скрыто всегда: диктовка только кнопкой уменьшения громкости",
            checked = state.volumeKeyHideBird,
            enabled = state.volumeKey,
            onCheckedChange = { onEvent(SettingsEvent.Change(SettingsChange.SetVolumeKeyHideBird(it))) },
            icon = PhosphorIcons.Regular.SpeakerHigh,
        )
        SettingsDivider()
        SettingsSwitchRow(
            title = "Только для приложений",
            summary = "Облачко скрыто всегда: распознавание только по запросу приложений через API",
            checked = state.apiOnly,
            onCheckedChange = { onEvent(SettingsEvent.Change(SettingsChange.SetApiOnly(it))) },
            icon = PhosphorIcons.Regular.AppWindow,
        )
        SettingsDivider()
        SettingsSwitchRow(
            title = stringResource(R.string.additional_volume_double_press),
            summary = stringResource(
                if (state.volumeKey) R.string.additional_volume_double_press_summary
                else R.string.additional_volume_double_press_requires_volume,
            ),
            checked = state.volumeDoublePress,
            enabled = !state.storageUnavailable && state.volumeKey,
            onCheckedChange = { onEvent(SettingsEvent.Change(SettingsChange.SetVolumeDoublePress(it))) },
        )

    }
}

@Composable
private fun BirdVisibilitySettings(state: SettingsUiState, onEvent: (SettingsEvent) -> Unit) {
    SettingsCells(2) { row ->
        if (row == 0) {
            SettingsSwitchRow(
                title = "Скрывать в строках поиска",
                checked = state.hideInSearch,
                onCheckedChange = { onEvent(SettingsEvent.Change(SettingsChange.SetHideInSearch(it))) },
                icon = PhosphorIcons.Regular.MagnifyingGlass,
            )
        } else {
                SettingsLinkRow(
                    PhosphorIcons.Regular.AppWindow, "Выбрать приложения", state.appFilterSummary,
                    onClick = { onEvent(SettingsEvent.OpenAppFilter) },
                )
            }
        }
    }

@Composable
private fun RecordingModeSetting(
    selected: String,
    onSelected: (String) -> Unit,
) {
    var sheetOpen by remember { mutableStateOf(false) }
    val options = listOf(
        RecordingModePrefs.AFTER_PAUSE to "После паузы",
        RecordingModePrefs.REPEAT_TAP to "Повторным нажатием",
    )
    val current = options.firstOrNull { it.first == selected } ?: options.first()
    SettingsLinkRow(
        icon = PhosphorIcons.Regular.Timer,
        title = "Завершение диктовки",
        summary = if (current.first == RecordingModePrefs.AFTER_PAUSE) "В этом режиме текст вставляется без улучшения" else null,
        value = current.second,
        onClick = { sheetOpen = true },
    )
    if (sheetOpen) {
        SettingsChoiceSheet(
            title = "Завершение диктовки",
            selected = current,
            options = options,
            optionLabel = Pair<String, String>::second,
            onSelected = { onSelected(it.first) },
            onDismissRequest = { sheetOpen = false },
        )
    }
}

@Composable
@OptIn(ExperimentalMaterial3Api::class)
internal fun BubbleSideSetting(
    selected: String,
    title: String = "Сторона экрана",
    onSelected: (String) -> Unit,
) {
    val options = listOf(
        Prefs.BUBBLE_SIDE_LEFT to "Слева",
        Prefs.BUBBLE_SIDE_RIGHT to "Справа",
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = FluffySpacing.xLarge, vertical = FluffySpacing.medium),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        SingleChoiceSegmentedButtonRow {
            options.forEachIndexed { index, (value, label) ->
                SegmentedButton(
                    selected = value == selected,
                    onClick = { onSelected(value) },
                    shape = SegmentedButtonDefaults.itemShape(index, options.size),
                ) { Text(label) }
            }
        }
    }
}

/** The strong (recording) tone of a bird colour and the colour drawn on it. */
@Composable
private fun birdAccent(id: String): Pair<Color, Color> {
    val tone = BirdColors.tone(LocalContext.current, id)
    return Color(tone.fill) to Color(tone.onFill)
}

/** A Material colour swatch: a filled circle, ringed and ticked when selected. */
@Composable
private fun BirdSwatch(id: String, selected: Boolean, size: Dp) {
    val (accent, onAccent) = birdAccent(id)
    Box(
        modifier = Modifier
            .size(size)
            .then(
                if (selected) Modifier.border(2.dp, MaterialTheme.colorScheme.primary, CircleShape).padding(4.dp)
                else Modifier,
            )
            .clip(CircleShape)
            .background(accent),
        contentAlignment = Alignment.Center,
    ) {
        if (selected) {
            Icon(
                PhosphorIcons.Regular.Check,
                contentDescription = null,
                tint = onAccent,
                modifier = Modifier.size(size * 0.4f),
            )
        }
    }
}

@Composable
@OptIn(ExperimentalMaterial3Api::class)
internal fun BirdColorSetting(
    selected: String,
    onSelected: (String) -> Unit,
) {
    var sheetOpen by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { sheetOpen = true }
            .padding(horizontal = FluffySpacing.xLarge, vertical = FluffySpacing.large),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text("Цвет облачка", style = MaterialTheme.typography.bodyMedium)
            Text(
                BirdColors.label(selected),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        BirdSwatch(selected, selected = false, size = 28.dp)
    }
    if (sheetOpen) {
        ProductModalSheet(onDismissRequest = { sheetOpen = false }) {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                .padding(horizontal = ProductTokens.Spacing.Section).padding(bottom = ProductTokens.Spacing.Screen)) {
                Text("Цвет облачка", style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.height(FluffySpacing.large))
                Column(Modifier.selectableGroup()) {
                    BirdColors.ids.chunked(3).forEach { row ->
                        Row(Modifier.fillMaxWidth()) {
                            row.forEach { id ->
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(MaterialTheme.shapes.medium)
                                        .selectable(
                                            selected = id == selected,
                                            role = Role.RadioButton,
                                            onClick = {
                                                onSelected(id)
                                                sheetOpen = false
                                            },
                                        )
                                        .padding(vertical = FluffySpacing.medium),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                ) {
                                    BirdSwatch(id, selected = id == selected, size = 48.dp)
                                    Text(
                                        BirdColors.label(id),
                                        style = MaterialTheme.typography.labelLarge,
                                        textAlign = TextAlign.Center,
                                        modifier = Modifier.padding(top = FluffySpacing.small),
                                    )
                                }
                            }
                            repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
            }
        }
    }
}
