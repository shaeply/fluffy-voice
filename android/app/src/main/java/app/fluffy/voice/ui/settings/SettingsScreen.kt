package app.fluffy.voice.ui.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Regular
import com.adamglin.phosphoricons.regular.GearSix
import com.adamglin.phosphoricons.regular.Microphone
import app.fluffy.voice.R
import app.fluffy.voice.model.settings.SettingsChange
import com.product.ui.FeedCard
import com.product.ui.ProductSettingsScaffold
import com.product.ui.ProgressiveHeaderStyle
import com.product.ui.ProductTokens
import com.product.ui.SettingsDestination
import com.product.ui.SettingsDestinationList
import com.product.ui.productSettingsPadding

enum class SettingsPage(val title: String) {
    DICTATION("Диктовка"),
    APPLICATION("Приложение"),
}

@Composable
fun SettingsScreen(
    state: SettingsUiState,
    initialPage: SettingsPage? = null,
    openAbout: Boolean = false,
    openBird: Boolean = false,
    openControls: Boolean = false,
    onEvent: (SettingsEvent) -> Unit,
) {
    var selectedPage by rememberSaveable {
        mutableStateOf(initialPage)
    }
    val listState = key(selectedPage) { rememberLazyListState() }
    var journalOpen by rememberSaveable { mutableStateOf(false) }
    var aboutOpen by rememberSaveable { mutableStateOf(openAbout) }
    var birdPage by rememberSaveable {
        mutableStateOf(when {
            openControls -> BirdSettingsPage.CONTROLS
            openBird -> BirdSettingsPage.APPEARANCE
            else -> null
        })
    }
    var controlsFromDictation by rememberSaveable { mutableStateOf(false) }
    birdPage?.let { page ->
        val back: () -> Unit = {
            if (openControls || openBird && page == BirdSettingsPage.APPEARANCE) onEvent(SettingsEvent.Back)
            else {
                birdPage = BirdSettingsPage.APPEARANCE.takeIf {
                    page != BirdSettingsPage.APPEARANCE && !controlsFromDictation
                }
                controlsFromDictation = false
            }
        }
        BackHandler(onBack = back)
        BirdSettingsScaffold(page, state, back, onEvent, onOpen = { birdPage = it })
        return
    }

    if (aboutOpen) {
        val back: () -> Unit = {
            if (openAbout) onEvent(SettingsEvent.Back) else aboutOpen = false
        }
        BackHandler(onBack = back)
        ProjectAboutScreen(state, onBack = back, onEvent = onEvent)
        return
    }

    if (journalOpen) {
        BackHandler { journalOpen = false }
        JournalScreen(state, onBack = { journalOpen = false }, onEvent = onEvent)
        return
    }

    val page = selectedPage
    val back: () -> Unit = {
        if (page == null || initialPage == page) onEvent(SettingsEvent.Back) else selectedPage = null
    }
    BackHandler(enabled = page != null, onBack = back)
    ProductSettingsScaffold(title = page?.title ?: "Настройки Fluffy", onBack = back) { insets ->
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize().padding(insets),
            contentPadding = productSettingsPadding(),
            verticalArrangement = Arrangement.spacedBy(ProductTokens.Settings.GroupGap),
        ) {
            if (state.storageUnavailable) item { SettingsStorageWarning() }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(ProductTokens.Settings.GroupGap)) {
                    when (page) {
                        null -> SettingsIndex(state, onSelect = { selectedPage = it }, onEvent = onEvent)
                        SettingsPage.DICTATION -> DictationSettings(state, onEvent, onOpenBirdPage = {
                            controlsFromDictation = it == BirdSettingsPage.CONTROLS
                            birdPage = it
                        })
                        SettingsPage.APPLICATION -> ApplicationSettings(state, openAbout = { aboutOpen = true }) {                            when (it) {
                                SettingsEvent.OpenJournal -> journalOpen = true
                                else -> onEvent(it)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsIndex(
    state: SettingsUiState,
    onSelect: (SettingsPage) -> Unit,
    onEvent: (SettingsEvent) -> Unit,
) {
    SettingsDestinationList(buildList {
        add(
            SettingsDestination(
                icon = PhosphorIcons.Regular.Microphone,
                title = SettingsPage.DICTATION.title,
                summary = "Способ, управление, распознавание и словарь",
                onClick = { onSelect(SettingsPage.DICTATION) },
            )
        )
        add(
            SettingsDestination(
                icon = PhosphorIcons.Regular.GearSix,
                title = SettingsPage.APPLICATION.title,
                summary = "Оформление и справка",
                onClick = { onSelect(SettingsPage.APPLICATION) },
            )
        )
    })
}

@Composable
private fun BirdSettingsScaffold(
    page: BirdSettingsPage,
    state: SettingsUiState,
    onBack: () -> Unit,
    onEvent: (SettingsEvent) -> Unit,
    onOpen: (BirdSettingsPage) -> Unit,
) {
    val showPreview = page == BirdSettingsPage.APPEARANCE
    val pinPreview = showPreview && LocalConfiguration.current.screenHeightDp >= 560
    ProductSettingsScaffold(title = page.title, onBack = onBack) { insets ->
        Column(
            Modifier.fillMaxSize().padding(insets)
                .padding(top = if (ProgressiveHeaderStyle.ENABLED) ProgressiveHeaderStyle.headerHeight else 0.dp),
        ) {
            if (pinPreview) {
                Column(Modifier.padding(
                    start = ProductTokens.Spacing.Section,
                    end = ProductTokens.Spacing.Section,
                    top = ProductTokens.Spacing.Lg,
                )) { BubblePreview(state) }
            }
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = productSettingsPadding(includeHeaderHeight = false),
                verticalArrangement = Arrangement.spacedBy(ProductTokens.Settings.GroupGap),
            ) {
                if (state.storageUnavailable) item { SettingsStorageWarning() }
                if (showPreview && !pinPreview) item { BubblePreview(state) }
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(ProductTokens.Settings.GroupGap)) {
                        BirdSettingsDetails(page, state, onEvent, onOpen)
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsStorageWarning() {
    FeedCard {
        Text("Настройки сейчас не сохраняются: не удалось открыть хранилище. Диктовка работает.",
            modifier = Modifier.padding(ProductTokens.Spacing.Section), style = MaterialTheme.typography.bodyMedium)
    }
}
