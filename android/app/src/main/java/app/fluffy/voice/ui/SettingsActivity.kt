package app.fluffy.voice.ui

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import app.fluffy.voice.settings.SettingsController
import app.fluffy.voice.settings.AndroidSettingsModule
import app.fluffy.voice.R
import app.fluffy.voice.api.AuthorizedAppsActivity
import app.fluffy.voice.model.settings.SettingsChange
import app.fluffy.voice.ui.design.FluffyTheme
import app.fluffy.voice.ui.settings.SettingsEvent
import app.fluffy.voice.ui.settings.SettingsScreen
import app.fluffy.voice.ui.settings.SettingsSnapshotReader
import app.fluffy.voice.ui.settings.SettingsUiState
import app.fluffy.voice.util.AccessibilityHelper
import app.fluffy.voice.util.DictionaryRegexPrefs
import kotlinx.coroutines.launch
/**
 * Compose shell: renders snapshots and handles Android navigation.
 * Preference rules and persistence are composed at the application boundary.
 */
class SettingsActivity : ComponentActivity() {

    private lateinit var settings: SettingsController
    private lateinit var snapshotReader: SettingsSnapshotReader
    private var uiState by mutableStateOf(SettingsUiState.loading())
    private val volumeKeyAccess = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        settings.apply(SettingsChange.SetVolumeKey(AccessibilityHelper.isLiteServiceEnabled(this)))
        refresh()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        snapshotReader = SettingsSnapshotReader(this)
        settings = AndroidSettingsModule.create(this)
        setContent {
            FluffyTheme {
                SettingsScreen(
                    uiState,
                    initialPage = app.fluffy.voice.ui.settings.SettingsPage.entries.firstOrNull { it.name == intent.getStringExtra(EXTRA_PAGE) },
                    openAbout = intent.getBooleanExtra(EXTRA_ABOUT, false),
                    openBird = intent.getBooleanExtra(EXTRA_BIRD, false),
                    openControls = intent.getBooleanExtra(EXTRA_DICTATION_CONTROLS, false),
                    onEvent = ::handleEvent,
                )
            }
        }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch { app.fluffy.voice.diagnostics.LifecycleJournal.changes.collect { refresh() } }
                launch { app.fluffy.voice.diagnostics.AppLifecycleDiagnostics.serviceConnected.collect { refresh() } }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    private fun refresh() {
        uiState = snapshotReader.read()
    }

    private fun handleEvent(event: SettingsEvent) {
        when (event) {
            SettingsEvent.Back -> finish()
            is SettingsEvent.Change -> settings.apply(event.value)
            is SettingsEvent.SetDictionaryRegex -> DictionaryRegexPrefs.write(this, event.enabled)
            SettingsEvent.OpenDictionary -> open(DictionaryActivity::class.java)
            SettingsEvent.OpenAppFilter -> open(AppFilterActivity::class.java)
            SettingsEvent.OpenBenchmark -> open(BenchmarkActivity::class.java)
            SettingsEvent.OpenReview -> openRuStoreReview()
            SettingsEvent.OpenAuthorizedApps -> open(AuthorizedAppsActivity::class.java)
            SettingsEvent.OpenPrivacy -> openExternal(R.string.about_privacy_url)
            SettingsEvent.OpenLicenses -> open(LicensesActivity::class.java)
            SettingsEvent.OpenSource -> openExternal(R.string.about_github_url)
            SettingsEvent.ReplayOnboarding -> startActivity(OnboardingActivity.replayIntent(this))
            SettingsEvent.RequestVolumeKeyAccess -> {
                val intent = AccessibilityHelper.buildOpenAccessibilityIntent(this)
                intent.flags = intent.flags and Intent.FLAG_ACTIVITY_NEW_TASK.inv()
                try {
                    volumeKeyAccess.launch(intent)
                } catch (_: ActivityNotFoundException) {
                    Toast.makeText(this, "Не удалось открыть спецвозможности Android", Toast.LENGTH_SHORT).show()
                }
            }
            SettingsEvent.OpenAccessibility ->
                AccessibilityHelper.openAccessibilitySettings(this)
            SettingsEvent.OpenJournal -> Unit // Nested navigation is owned by SettingsScreen.
            SettingsEvent.ClearDiagnostics ->
                app.fluffy.voice.diagnostics.LifecycleJournal.clear(this)
            SettingsEvent.CopyDiagnostics -> {
                val text = app.fluffy.voice.ui.settings.journalText(
                    app.fluffy.voice.diagnostics.LifecycleJournal.read(this),
                )
                val clipboard = getSystemService(android.content.ClipboardManager::class.java)
                val copied = clipboard != null
                if (copied) clipboard?.setPrimaryClip(android.content.ClipData.newPlainText("Журнал Fluffy", text))
                if (!copied || android.os.Build.VERSION.SDK_INT < 33) {
                    Toast.makeText(this, if (copied) "Журнал скопирован" else "Не удалось скопировать журнал",
                        Toast.LENGTH_SHORT).show()
                }
            }
            SettingsEvent.ResetAppearance -> settings.resetAppearance()
        }
        if (event.updatesSnapshot) refresh()
    }

    private fun open(destination: Class<*>) {
        startActivity(Intent(this, destination))
    }

    private fun openExternal(url: Int) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(getString(url))))
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(this, "Не удалось открыть ссылку", Toast.LENGTH_SHORT).show()
        }
    }

    companion object {
        internal const val EXTRA_PAGE = "settings_page"
        internal const val EXTRA_ABOUT = "open_about"
        internal const val EXTRA_BIRD = "open_bird"
        internal const val EXTRA_DICTATION_CONTROLS = "open_dictation_controls"
    }

}
