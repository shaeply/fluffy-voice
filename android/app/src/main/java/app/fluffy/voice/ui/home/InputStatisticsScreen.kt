package app.fluffy.voice.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.product.ui.FeedSectionHeader
import com.product.ui.ProductDivider
import com.product.ui.ProductScaffold
import com.product.ui.ProductTokens
import com.product.ui.SettingsSection
import com.product.ui.SettingsSummaryRow
import com.product.ui.productScreenPadding

@Composable
internal fun TodayInputMetric(state: StatisticsState, onOpenStatistics: () -> Unit) {
    val words = (state.dailyVoiceWords().last() + (state.input.days.lastOrNull()?.keys ?: 0L)).wordsLabel(compact = false)
    TextButton(onClick = onOpenStatistics, modifier = Modifier.semantics(mergeDescendants = true) {
        contentDescription = "Статистика. Сегодня: $words"
    }) {
        Column(horizontalAlignment = Alignment.End, modifier = Modifier.clearAndSetSemantics {}) {
            Text(words, style = MaterialTheme.typography.titleSmall, maxLines = 1)
            Text("сегодня", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
internal fun InputStatisticsScreen(state: StatisticsState, back: () -> Unit) {
    val voice = state.dailyVoiceWords()
    val speech = state.voiceSecondHistory.takeLast(7).sum()
    val activeDays = voice.count { it > 0L }
    val peakWords = voice.maxOrNull() ?: 0L
    val previousWeekWords = state.wordHistory.takeLast(14).dropLast(7).sum()
    var historyOpen by rememberSaveable { mutableStateOf(false) }
    ProductScaffold(title = "Статистика", onBack = back) { inset ->
        Column(
            Modifier.fillMaxSize().padding(inset).verticalScroll(rememberScrollState())
                .padding(productScreenPadding()),
            verticalArrangement = Arrangement.spacedBy(ProductTokens.Spacing.Section),
        ) {
            WeeklyActivityChart(voice, state.input.today)
            SettingsSection("За 7 дней") {
                SettingsSummaryRow("Голосом", voice.sum().wordsLabel(), summary = speech.speechDurationLabel())
                ProductDivider()
                SettingsSummaryRow("Активных дней", "$activeDays из 7")
                ProductDivider()
                SettingsSummaryRow("Лучший день", peakWords.wordsLabel())
                if (voice.sum() > 0L || previousWeekWords > 0L) {
                    ProductDivider()
                    Text(
                        weekComparison(voice.sum(), previousWeekWords),
                        modifier = Modifier.padding(ProductTokens.Spacing.Section),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            SettingsSection {
                FeedSectionHeader("За всё время", expanded = historyOpen, onToggle = { historyOpen = !historyOpen })
                if (historyOpen) {
                    ProductDivider()
                    SettingsSummaryRow("Продиктовано", state.wordsTotal.wordsLabel())
                    SettingsSummaryRow("Время речи", state.voiceSeconds.speechDurationLabel())
                }
            }
        }
    }
}
