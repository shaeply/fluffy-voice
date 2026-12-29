package app.fluffy.voice.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import app.fluffy.voice.ui.design.FluffyTheme
import app.fluffy.voice.ui.home.HomeEvent
import app.fluffy.voice.ui.home.HomeScreen
import app.fluffy.voice.ui.home.HomeSnapshotReader
import app.fluffy.voice.ui.home.HomeUiState
import app.fluffy.voice.util.AccessibilityHelper
import app.fluffy.voice.util.HomePreferences
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Fluffy 2.0 Compose shell.
 *
 * The component name intentionally stays unchanged so a signed 1.x install can
 * update in place. Android side effects remain at this activity boundary; the
 * composable receives immutable state and emits explicit events.
 */
class MainActivity : ComponentActivity() {

    private lateinit var snapshotReader: HomeSnapshotReader
    private var uiState by mutableStateOf(HomeUiState.loading())
    private var showJustFinished = false
    private var refreshJob: kotlinx.coroutines.Job? = null
    private var refreshRequested = false
    private val microphonePermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        HomePreferences.setMicrophoneSettingsRequired(
            this, !granted && !shouldShowRequestPermissionRationale(Manifest.permission.RECORD_AUDIO),
        )
        refresh()
    }

    private val inputStatisticsReceiver = object : android.content.BroadcastReceiver() {
        override fun onReceive(context: android.content.Context, intent: Intent) = refresh()
    }

    private val accessibilityObserver = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) = refresh()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        snapshotReader = HomeSnapshotReader(this)
        showJustFinished = intent.getBooleanExtra(EXTRA_JUST_FINISHED, false)
        intent.removeExtra(EXTRA_JUST_FINISHED)

        setContent {
            FluffyTheme {
                HomeScreen(
                    state = uiState,
                    onEvent = ::handleEvent,
                )
            }
        }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    app.fluffy.voice.diagnostics.AppLifecycleDiagnostics.serviceConnected.collect { refresh() }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (HomePreferences.microphoneSettingsRequired(this) &&
            checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        ) HomePreferences.setMicrophoneSettingsRequired(this, false)
        ContextCompat.registerReceiver(this, inputStatisticsReceiver,
            android.content.IntentFilter(app.fluffy.voice.stats.InputStatisticsStore.ACTION_CHANGED), ContextCompat.RECEIVER_NOT_EXPORTED)
        refresh()
        registerAccessibilityObservers()
    }

    override fun onPause() {
        unregisterReceiver(inputStatisticsReceiver)
        contentResolver.unregisterContentObserver(accessibilityObserver)
        super.onPause()
    }

    private fun refresh() {
        refreshRequested = true
        if (refreshJob?.isActive == true) return
        refreshJob = lifecycleScope.launch {
            while (refreshRequested) {
                refreshRequested = false
                val justFinished = showJustFinished
                showJustFinished = false
                val next = withContext(Dispatchers.IO) { snapshotReader.read(justFinished) }
                if (next != uiState) uiState = next
            }
        }
    }

    private fun handleEvent(event: HomeEvent) {
        when (event) {
            is HomeEvent.OpenSection -> startActivity(Intent(this, SettingsActivity::class.java)
                .putExtra(SettingsActivity.EXTRA_PAGE, event.page.name))
            HomeEvent.OpenBird -> startActivity(Intent(this, SettingsActivity::class.java).putExtra(SettingsActivity.EXTRA_BIRD, true))
            HomeEvent.OpenSettings -> startActivity(Intent(this, SettingsActivity::class.java))
            HomeEvent.OpenDictionary ->
                startActivity(Intent(this, DictionaryActivity::class.java))
            HomeEvent.OpenApi ->
                startActivity(Intent(this, app.fluffy.voice.api.AuthorizedAppsActivity::class.java))
            HomeEvent.OpenReview -> openRuStoreReview()
            HomeEvent.OpenAccessibility ->
                AccessibilityHelper.openAccessibilitySettings(this)
            HomeEvent.OpenAutostart -> app.fluffy.voice.util.XiaomiShell.openAutostart(this)
            HomeEvent.RepairDictation -> startActivity(
                Intent(this, OnboardingActivity::class.java)
                    .putExtra(OnboardingActivity.EXTRA_RECOVERY, true),
            )
            HomeEvent.RequestMicrophone -> requestMicrophone()
            HomeEvent.RequestBattery -> requestBatteryExemption()
        }
    }

    private fun registerAccessibilityObservers() {
        val observedSettings = listOf(Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
            "accessibility_button_targets", "accessibility_shortcut_target_service")
        for (setting in observedSettings) {
            contentResolver.registerContentObserver(Settings.Secure.getUriFor(setting), false, accessibilityObserver)
        }
    }

    private fun requestMicrophone() {
        val permission = Manifest.permission.RECORD_AUDIO
        if (!HomePreferences.microphoneSettingsRequired(this) || shouldShowRequestPermissionRationale(permission)) {
            microphonePermission.launch(permission)
            return
        }
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.fromParts("package", packageName, null)
        }
        runCatching { startActivity(intent) }
    }

    @Suppress("BatteryLife")
    private fun requestBatteryExemption() {
        val direct = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
            data = Uri.fromParts("package", packageName, null)
        }
        runCatching { startActivity(direct) }.onFailure {
            runCatching {
                startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
            }
        }
    }

    companion object {
        internal fun homeIntent(source: OnboardingActivity): Intent = Intent(source, MainActivity::class.java)

        const val EXTRA_JUST_FINISHED = "just_finished"
    }
}
