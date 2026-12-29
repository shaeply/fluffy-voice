package app.fluffy.voice.ui.home

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Regular
import com.adamglin.phosphoricons.regular.CheckCircle
import com.adamglin.phosphoricons.regular.Clock
import com.adamglin.phosphoricons.regular.Microphone
import com.adamglin.phosphoricons.regular.Warning

@Composable
internal fun HomeScreen(
    state: HomeUiState,
    onEvent: (HomeEvent) -> Unit,
) {
    if (state == HomeUiState.loading()) return
    // The fork is bird-only: the surface is always the floating bird, so the
    // home is the steady-state SettingsHome layout from upstream 2.3.2.
    SettingsHome(state, onEvent)
}

@Composable
internal fun HomeRepairStep(issue: SetupIssue, onEvent: (HomeEvent) -> Unit) {
    val content = issueContent(issue)
    com.product.ui.SettingsMessageCard(content.icon, content.title) {
        Text(content.body, style = MaterialTheme.typography.bodyMedium)
        androidx.compose.material3.Button(onClick = { onEvent(HomeEvent.RepairDictation) }) { Text("Восстановить диктовку") }
    }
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
    SetupIssue.ACCESSIBILITY -> IssueContent(
        PhosphorIcons.Regular.CheckCircle,
        "Плавающая кнопка отключена",
        "Чтобы снова диктовать, включите «Fluffy — голосовой ввод» в спецвозможностях Android.",
        HomeEvent.OpenAccessibility,
    )
    SetupIssue.ACCESSIBILITY_RESTART -> IssueContent(
        PhosphorIcons.Regular.Warning,
        "Переподключите облачко",
        "В Android выключите и снова включите «Fluffy — голосовой ввод»",
        HomeEvent.OpenAccessibility,
    )
    SetupIssue.AUTOSTART -> IssueContent(
        PhosphorIcons.Regular.Clock,
        "Разрешите автозапуск",
        "Чтобы оболочка не выгружала облачко",
        HomeEvent.OpenAutostart,
    )
    SetupIssue.ACCESSIBILITY_SHORTCUT -> IssueContent(
        PhosphorIcons.Regular.Warning,
        "Отключите системную кнопку",
        "Она может случайно выключить Fluffy",
        HomeEvent.OpenAccessibility,
    )
    SetupIssue.BATTERY -> IssueContent(
        PhosphorIcons.Regular.Clock,
        "Разрешите работу в фоне",
        "Для стабильной диктовки",
        HomeEvent.RequestBattery,
    )
}
