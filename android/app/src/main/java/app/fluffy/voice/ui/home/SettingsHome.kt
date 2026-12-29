package app.fluffy.voice.ui.home

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Regular
import com.adamglin.phosphoricons.regular.AppWindow
import com.adamglin.phosphoricons.regular.BookOpenText
import com.adamglin.phosphoricons.regular.ChatCircle
import com.adamglin.phosphoricons.regular.GearSix
import com.adamglin.phosphoricons.regular.Microphone
import com.adamglin.phosphoricons.regular.X
import app.fluffy.voice.R
import app.fluffy.voice.ui.settings.SettingsPage
import app.fluffy.voice.util.HomePreferences
import com.product.ui.ProductScaffold
import com.product.ui.ProductTokens
import com.product.ui.SettingsCells
import com.product.ui.SettingsLinkRow
import com.product.ui.productScreenPadding
import kotlinx.coroutines.flow.first

@Composable
internal fun SettingsHome(
    state: HomeUiState,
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
    val repair = state.issues.firstOrNull { it == SetupIssue.MICROPHONE }
        ?: state.issues.firstOrNull { it != SetupIssue.BATTERY && it != SetupIssue.AUTOSTART }
    var closedNews by rememberSaveable(state.statistics.input.today.toEpochDay()) { mutableStateOf(false) }
    val newsAvailable = state.ready && !closedNews && repair == null
    ProductScaffold(title = "Fluffy", trailingAction = {
        TodayInputMetric(state.statistics) { statisticsOpen = true }
    }) { insets ->
        LazyColumn(
            Modifier.fillMaxSize().padding(insets),
            state = listState,
            contentPadding = productScreenPadding(),
            verticalArrangement = Arrangement.spacedBy(ProductTokens.Spacing.Md),
        ) {
            repair?.let { item("repair") { HomeRepairStep(it, onEvent) } }
            if (newsAvailable && invite) item("review") {
                LaunchedEffect(Unit) {
                    androidx.compose.runtime.snapshotFlow { listState.layoutInfo.visibleItemsInfo.any { it.key == "review" } }
                        .first { it }
                    HomePreferences.markReviewInviteSeen(context)
                }
                val dismiss = { HomePreferences.markReviewInviteSeen(context); invite = false }
                HomeNoticeCard(
                    title = "Как вам диктовка в Fluffy?", text = "", icon = PhosphorIcons.Regular.ChatCircle,
                    action = "Оставить отзыв", onAction = { dismiss(); onEvent(HomeEvent.OpenReview) },
                    onClose = dismiss,
                )
            }
            state.lastDictation?.let { item("recent") { RecentDictation(it, state.lastDictationOriginal) } }
            if (shouldShowDictionaryCard(state.dictionary)) item("dictionary") {
                com.product.ui.SettingsSection {
                    SettingsLinkRow(
                        PhosphorIcons.Regular.BookOpenText, stringResource(R.string.dict_title),
                        value = dictionaryStatusLabel(state.dictionary),
                        onClick = { onEvent(HomeEvent.OpenDictionary) },
                    )
                }
            }
            item("sections") {
                Column(Modifier.padding(top = ProductTokens.Settings.GroupGap)) {
                    Text(
                        "Настройки", Modifier.padding(start = ProductTokens.Spacing.Lg, bottom = ProductTokens.Spacing.Lg)
                            .semantics { heading() }, style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    HomeSettingsSections(state, onEvent)
                }
            }
        }
    }
}

@Composable
private fun HomeSettingsSections(state: HomeUiState, onEvent: (HomeEvent) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(ProductTokens.Settings.GroupGap)) {
        SettingsCells(2) { index ->
            when (index) {
                0 -> SettingsLinkRow(
                    PhosphorIcons.Regular.Microphone, "Диктовка",
                    summary = if (state.volumeKeyUnavailable) "Удержание кнопки громкости недоступно" else null,
                    onClick = { onEvent(HomeEvent.OpenSection(SettingsPage.DICTATION)) },
                )
                else -> SettingsLinkRow(
                    ImageVector.vectorResource(R.drawable.ic_bird_24), "Облачко",
                    onClick = { onEvent(HomeEvent.OpenBird) },
                )
            }
        }
        SettingsCells(2) { index ->
            when (index) {
                0 -> SettingsLinkRow(
                    PhosphorIcons.Regular.AppWindow, "API для приложений",
                    onClick = { onEvent(HomeEvent.OpenApi) },
                )
                else -> SettingsLinkRow(
                    PhosphorIcons.Regular.GearSix, "Приложение",
                    onClick = { onEvent(HomeEvent.OpenSection(SettingsPage.APPLICATION)) },
                )
            }
        }
    }
}

/** Optional news share a card with an action and a separate dismissal. */
@Composable
internal fun HomeNoticeCard(
    title: String,
    text: String,
    action: String?,
    onAction: () -> Unit,
    icon: ImageVector,
    onClose: () -> Unit,
) {
    com.product.ui.SettingsMessageCard(icon, title, trailing = {
        IconButton(onClick = onClose) {
            Icon(PhosphorIcons.Regular.X, "Закрыть «$title»", Modifier.size(ProductTokens.Size.TopBarActionIcon))
        }
    }) {
        if (text.isNotBlank()) Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (action != null) TextButton(onClick = onAction) { Text(action) }
    }
}
