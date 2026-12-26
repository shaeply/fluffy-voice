package com.govorun.lite.ui.home

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Regular
import com.adamglin.phosphoricons.regular.CaretRight
import com.adamglin.phosphoricons.regular.CheckCircle
import com.adamglin.phosphoricons.regular.Clock
import com.adamglin.phosphoricons.regular.Keyboard
import com.adamglin.phosphoricons.regular.Microphone
import com.adamglin.phosphoricons.regular.Warning
import com.product.ui.FeedSectionHeader
import com.product.ui.FeedCard
import com.product.ui.ProductDivider
import com.product.ui.ProductScaffold
import com.product.ui.ProductTokens
import com.product.ui.ProductTopAction
import com.product.ui.productFeedCard
import com.product.ui.productScreenPadding

@Composable
internal fun HomeScreen(
    state: HomeUiState,
    updateCard: (@Composable () -> Unit)? = null,
    onReturnToEditor: (() -> Unit)? = null,
    onEvent: (HomeEvent) -> Unit,
) {
    if (state.dictationSurface != null) {
        SettingsHome(state, updateCard, onReturnToEditor, onEvent)
        return
    }
    if (state == HomeUiState.loading()) return
    HomeDrawerLayout(onEvent) { openDrawer ->
        ProductScaffold(
            title = "Говорун",
            navigationAction = ProductTopAction(
                PhosphorIcons.Regular.List,
                "Меню",
                openDrawer,
            ),
        ) { innerPadding ->
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(innerPadding),
                contentPadding = productScreenPadding(),
                verticalArrangement = Arrangement.spacedBy(ProductTokens.Spacing.Md),
            ) {
                updateCard?.let { card -> item(key = "keyboard-test-update") { card() } }
                if (state.issues.isNotEmpty()) {
                    item(key = "readiness") { ReadinessCard(state, onEvent) }
                }
                state.lastDictation?.let { text ->
                    item { Box(Modifier.feedCard()) { RecentDictation(text, state.lastDictationOriginal, settingsLayout = false) } }
                }
                item(key = "statistics") {
                    StatisticsCard(state.statistics, onEvent)
                }
                if (shouldShowDictionaryCard(state.dictionary)) {
                    item { Box(Modifier.feedCard()) { DictionaryCard(state.dictionary, onEvent) } }
                }
            }
        }
    }
}

@Composable
internal fun HomeRepairStep(issue: SetupIssue, onEvent: (HomeEvent) -> Unit) {
    if (issue == SetupIssue.CHOOSE_SURFACE) {
        SetupCard(listOf(issue), selectedSurface = true) { onEvent(HomeEvent.OpenDictationSurface) }
    } else {
        val content = issueContent(issue)
        com.product.ui.SettingsMessageCard(content.icon, content.title) {
            Text(content.body, style = MaterialTheme.typography.bodyMedium)
            val action = when (issue) {
                SetupIssue.ACCESSIBILITY, SetupIssue.ACCESSIBILITY_RESTART, SetupIssue.ACCESSIBILITY_SHORTCUT,
                SetupIssue.OTHER_KEYBOARD -> "Выбрать способ ввода"
                else -> "Восстановить диктовку"
            }
            androidx.compose.material3.Button(onClick = { onEvent(HomeEvent.RepairDictation) }) { Text(action) }
        }
    }
}

@Composable
private fun ReadinessCard(
    state: HomeUiState,
    onEvent: (HomeEvent) -> Unit,
) {
    when {
        state.issues.isNotEmpty() -> SetupCard(state.issues, selectedSurface = state.dictationSurface != null, onIssue = { issue ->
            onEvent(issueContent(issue).event)
        })
        state.ready -> ReadyStatusCard(state.keyboardReady, state.dictationSurface != null)
        else -> CheckingStatusCard()
    }
}

@Composable
private fun ReadyStatusCard(keyboard: Boolean, hasSelectedSurface: Boolean) {
    val successColor = if (MaterialTheme.colorScheme.background.luminance() > 0.5f) {
        ProductTokens.Color.Success
    } else {
        ProductTokens.Color.SuccessDark
    }
    Card(
        modifier = Modifier.feedCard(),
        shape = RoundedCornerShape(ProductTokens.Radius.Card),
        colors = productCardColors(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = ProductTokens.Size.Row)
                .padding(
                    horizontal = ProductTokens.Spacing.Section,
                    vertical = ProductTokens.Spacing.Xl,
                ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                PhosphorIcons.Regular.CheckCircle,
                contentDescription = null,
                modifier = Modifier.size(ProductTokens.Size.ActiveIcon),
                tint = successColor,
            )
            Spacer(Modifier.width(ProductTokens.Spacing.Xl))
            Text(
                if (keyboard) "Клавиатура готова" else if (hasSelectedSurface) "Птичка готова" else "Всё готово",
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
            )
            Text(
                "Говорун работает",
                style = MaterialTheme.typography.labelSmall,
                color = successColor,
            )
        }
    }
}

@Composable
private fun CheckingStatusCard() {
    Card(
        modifier = Modifier.feedCard(),
        shape = RoundedCornerShape(ProductTokens.Radius.Card),
        colors = productCardColors(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = ProductTokens.Size.Row)
                .padding(
                    horizontal = ProductTokens.Spacing.Section,
                    vertical = ProductTokens.Spacing.Xl,
                ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                PhosphorIcons.Regular.Clock,
                contentDescription = null,
                modifier = Modifier.size(ProductTokens.Size.ActiveIcon),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.width(ProductTokens.Spacing.Xl))
            Text(
                "Проверяем готовность…",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun SetupCard(
    issues: List<SetupIssue>,
    selectedSurface: Boolean,
    onIssue: (SetupIssue) -> Unit,
) {
    if (selectedSurface) {
        var expanded by rememberSaveable(issues) { mutableStateOf(true) }
        com.product.ui.SettingsSection {
            if (issues.size > 1) {
                com.product.ui.SettingsLinkRow(PhosphorIcons.Regular.Warning, "Нужно настроить",
                    value = if (expanded) "Свернуть" else "Показать", onClick = { expanded = !expanded })
            }
            if (issues.size == 1 || expanded) {
                issues.forEach { issue ->
                    if (issues.size > 1) CompactDivider()
                    val info = issueContent(issue)
                    if (issues.size == 1 && issue == SetupIssue.ACCESSIBILITY) {
                        com.product.ui.SettingsLinkRow(PhosphorIcons.Regular.Warning, "Птичка отключена",
                            value = "Настроить", onClick = { onIssue(issue) })
                    } else {
                        com.product.ui.SettingsLinkRow(info.icon, info.title, summary = info.body, onClick = { onIssue(issue) })
                    }
                }
            }
        }
        return
    }
    val single = issues.singleOrNull()
    if (single == SetupIssue.KEYBOARD || single == SetupIssue.OTHER_KEYBOARD) {
        FeedCard { SetupIssueRow(single, onIssue) }
        return
    }
    var expanded by rememberSaveable(issues.map(SetupIssue::name)) {
        mutableStateOf(true)
    }
    Card(
        modifier = Modifier.feedCard(),
        shape = RoundedCornerShape(ProductTokens.Radius.Card),
        colors = productCardColors(),
    ) {
        Column {
            FeedSectionHeader(
                title = "Нужно настроить",
                count = issues.size,
                expanded = expanded,
                onToggle = { expanded = !expanded },
            )
            AnimatedVisibility(expanded) {
                Column {
                    CompactDivider()
                    issues.forEachIndexed { index, issue ->
                        if (index > 0) CompactDivider()
                        SetupIssueRow(issue, onIssue)
                    }
                }
            }
        }
    }
}

@Composable
private fun SetupIssueRow(issue: SetupIssue, onIssue: (SetupIssue) -> Unit) {
    val content = issueContent(issue)
    ActionRow(content.icon, content.title, content.body) { onIssue(issue) }
}

private data class IssueContent(
    val icon: ImageVector,
    val title: String,
    val body: String,
    val event: HomeEvent,
)

private fun issueContent(issue: SetupIssue): IssueContent = when (issue) {
    SetupIssue.MICROPHONE -> IssueContent(
        PhosphorIcons.Regular.Microphone,
        "Разрешите доступ к микрофону",
        "Микрофон нужен для записи речи.",
        HomeEvent.RequestMicrophone,
    )
    SetupIssue.CHOOSE_SURFACE -> IssueContent(PhosphorIcons.Regular.Microphone, "Как будете диктовать?",
        "Выбрать клавиатуру Говоруна или птичку", HomeEvent.OpenDictationSurface)
    SetupIssue.ENABLE_KEYBOARD -> IssueContent(PhosphorIcons.Regular.Keyboard, "Включить клавиатуру Говоруна",
        "Открыть список клавиатур Android", HomeEvent.EnableKeyboard)
    SetupIssue.KEYBOARD -> IssueContent(
        PhosphorIcons.Regular.Keyboard,
        "Выбрать клавиатуру Говоруна",
        "Сейчас выбрана другая клавиатура",
        HomeEvent.PickKeyboard,
    )
    SetupIssue.OTHER_KEYBOARD -> IssueContent(
        PhosphorIcons.Regular.Keyboard,
        "Выбрать клавиатуру для птички",
        "Птичка работает с другой клавиатурой",
        HomeEvent.OpenDictationSurface,
    )
    SetupIssue.ACCESSIBILITY -> IssueContent(
        PhosphorIcons.Regular.CheckCircle,
        "Плавающая кнопка отключена",
        "Чтобы снова диктовать с другой клавиатурой, включите «Говорун — голосовой ввод» в спецвозможностях Android.",
        HomeEvent.OpenAccessibility,
    )
    SetupIssue.ACCESSIBILITY_RESTART -> IssueContent(
        PhosphorIcons.Regular.Warning,
        "Переподключите птичку",
        "В Android выключите и снова включите «Говорун — голосовой ввод»",
        HomeEvent.OpenAccessibility,
    )
    SetupIssue.AUTOSTART -> IssueContent(
        PhosphorIcons.Regular.Clock,
        "Разрешите автозапуск",
        "Чтобы оболочка не выгружала птичку",
        HomeEvent.OpenAutostart,
    )
    SetupIssue.ACCESSIBILITY_SHORTCUT -> IssueContent(
        PhosphorIcons.Regular.Warning,
        "Отключите системную кнопку",
        "Она может случайно выключить Говоруна",
        HomeEvent.OpenAccessibility,
    )
    SetupIssue.BATTERY -> IssueContent(
        PhosphorIcons.Regular.Clock,
        "Разрешите работу в фоне",
        "Для стабильной диктовки",
        HomeEvent.RequestBattery,
    )
}

@Composable
internal fun ActionRow(
    icon: ImageVector,
    title: String,
    body: String,
    iconColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    bodyMaxLines: Int = 1,
    onClick: () -> Unit,
) {
    Surface(onClick = onClick, color = Color.Transparent) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = ProductTokens.Size.Row)
                .padding(
                    horizontal = ProductTokens.Spacing.Section,
                    vertical = ProductTokens.Spacing.Md,
                ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                icon,
                contentDescription = null,
                modifier = Modifier.size(ProductTokens.Size.ActiveIcon),
                tint = iconColor,
            )
            Spacer(Modifier.width(ProductTokens.Spacing.Xl))
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.bodyMedium)
                Text(
                    body,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = bodyMaxLines,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Icon(
                PhosphorIcons.Regular.CaretRight,
                contentDescription = null,
                modifier = Modifier.size(ProductTokens.Size.ActiveIcon),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

internal fun Modifier.feedCard(): Modifier = this.productFeedCard()

@Composable
internal fun CompactDivider() {
    ProductDivider()
}
