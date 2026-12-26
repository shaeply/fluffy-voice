package com.govorun.lite.ui.home

import kotlinx.coroutines.flow.first
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Regular
import com.adamglin.phosphoricons.regular.GearSix
import com.adamglin.phosphoricons.regular.BookOpenText
import com.adamglin.phosphoricons.regular.ChatCircle
import com.adamglin.phosphoricons.regular.Keyboard
import com.adamglin.phosphoricons.regular.Microphone
import com.govorun.lite.R
import com.govorun.lite.ui.settings.SettingsPage
import com.govorun.lite.util.DictationSurface
import com.govorun.lite.util.HomePreferences
import com.product.ui.SettingsMessageCard
import com.product.ui.ProductScaffold
import com.product.ui.ProductTokens
import com.product.ui.SettingsCells
import com.product.ui.SettingsLinkRow
import com.product.ui.productScreenPadding

private const val KEYBOARD_BENEFIT = "На клавиатуре Говоруна можно диктовать, набирать слова свайпом и редактировать написанное."

@Composable
internal fun SettingsHome(
    state: HomeUiState,
    updateCard: (@Composable () -> Unit)?,
    onReturnToEditor: (() -> Unit)?,
    onEvent: (HomeEvent) -> Unit,
) {
    var statisticsOpen by rememberSaveable { mutableStateOf(false) }
    val listState = rememberLazyListState()
    if (statisticsOpen) {
        BackHandler { statisticsOpen = false }
        InputStatisticsScreen(state.statistics) { statisticsOpen = false }
        return
    }
    val context = LocalContext.current
    val eligibleForReview = state.statistics.wordHistory.takeLast(7).count { it > 0L } >= 3
    var invite by rememberSaveable(eligibleForReview) {
        mutableStateOf(eligibleForReview && !HomePreferences.reviewInviteSeen(context))
    }
    androidx.lifecycle.compose.LifecycleResumeEffect(Unit) {
        if (HomePreferences.reviewInviteSeen(context)) invite = false
        onPauseOrDispose { }
    }
    val repair = state.issues.firstOrNull { it == SetupIssue.MICROPHONE }
        ?: state.issues.firstOrNull { it != SetupIssue.BATTERY && it != SetupIssue.AUTOSTART }
    var closedNews by rememberSaveable(state.statistics.input.today.toEpochDay()) { mutableStateOf(false) }
    val newsAvailable = state.ready && !closedNews && repair == null && updateCard == null
    BackHandler(enabled = onReturnToEditor != null) { onReturnToEditor?.invoke() }
    ProductScaffold(title = "Говорун", onBack = onReturnToEditor, trailingAction = {
        TodayInputMetric(state.statistics) { statisticsOpen = true }
    }) { insets ->
        LazyColumn(Modifier.fillMaxSize().padding(insets), state = listState, contentPadding = productScreenPadding(),
            verticalArrangement = Arrangement.spacedBy(ProductTokens.Spacing.Md)) {
            if (state.offerUpgradeKeyboard) item("keyboard-intro") {
                SettingsMessageCard(PhosphorIcons.Regular.Keyboard, "Попробуйте клавиатуру Говоруна") {
                    Text(KEYBOARD_BENEFIT, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Button(onClick = { onEvent(HomeEvent.OpenUpgradeSetup) }) { Text("Выбрать способ ввода") }
                }
            }
            when {
                repair != null && (!state.offerUpgradeKeyboard || repair == SetupIssue.MICROPHONE) ->
                    item("repair") { HomeRepairStep(repair, onEvent) }
                state.offerUpgradeKeyboard -> Unit
                updateCard != null && state.ready -> item("update") { updateCard() }
                invite -> item("review") {
                    LaunchedEffect(Unit) {
                        androidx.compose.runtime.snapshotFlow { listState.layoutInfo.visibleItemsInfo.any { it.key == "review" } }
                            .first { it }
                        HomePreferences.markReviewInviteSeen(context)
                    }
                    val dismiss = { HomePreferences.markReviewInviteSeen(context); invite = false }
                    HomeNoticeCard(
                        title = "Как вам диктовка в Говоруне?", text = "", icon = PhosphorIcons.Regular.ChatCircle,
                        action = "Оставить отзыв", onAction = { dismiss(); onEvent(HomeEvent.OpenReview) },
                        onClose = dismiss,
                    )
                }
            }
            state.lastDictation?.let { item("recent") { RecentDictation(it, state.lastDictationOriginal) } }
            if (shouldShowDictionaryCard(state.dictionary)) item("dictionary") {
                com.product.ui.SettingsSection {
                    SettingsLinkRow(PhosphorIcons.Regular.BookOpenText, stringResource(R.string.dict_title),
                        value = dictionaryStatusLabel(state.dictionary), onClick = { onEvent(HomeEvent.OpenDictionary) })
                }
            }
            item("sections") {
                Column(Modifier.padding(top = ProductTokens.Settings.GroupGap)) {
                    Text("Настройки", Modifier.padding(start = ProductTokens.Spacing.Lg, bottom = ProductTokens.Spacing.Lg)
                        .semantics { heading() }, style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onSurface)
                    HomeSettingsSections(state, onEvent)
                }
            }
        }
    }
}

@Composable
private fun HomeSettingsSections(state: HomeUiState, onEvent: (HomeEvent) -> Unit) {
    val needsChoice = SetupIssue.CHOOSE_SURFACE in state.issues
    SettingsCells(if (needsChoice) 3 else 3) { index ->
        when (if (needsChoice && index == 2) 2 else index) {
            0 -> SettingsLinkRow(PhosphorIcons.Regular.Microphone, "Диктовка",
                summary = if (state.volumeKeyUnavailable) "Удержание кнопки громкости недоступно" else null,
                onClick = { onEvent(HomeEvent.OpenSection(SettingsPage.DICTATION)) })
            1 -> if (state.dictationSurface == DictationSurface.KEYBOARD) {
                SettingsLinkRow(PhosphorIcons.Regular.Keyboard, "Клавиатура", onClick = { onEvent(HomeEvent.OpenKeyboard) })
            } else SettingsLinkRow(ImageVector.vectorResource(R.drawable.ic_bird_24), "Птичка", onClick = { onEvent(HomeEvent.OpenBird) })
            2 -> SettingsLinkRow(PhosphorIcons.Regular.GearSix, "Приложение",
                onClick = { onEvent(HomeEvent.OpenSection(SettingsPage.APPLICATION)) })
        }
    }
}
