package app.fluffy.voice.ui

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import app.fluffy.voice.diagnostics.AppLifecycleDiagnostics
import app.fluffy.voice.model.GigaAmModel
import app.fluffy.voice.stats.AndroidStatsRecorder
import app.fluffy.voice.stats.StatsStore
import app.fluffy.voice.storage.FluffyPreferences
import app.fluffy.voice.transcriber.OfflineTranscriber
import app.fluffy.voice.transcriber.VadRecorder
import app.fluffy.voice.ui.design.FluffyTheme
import app.fluffy.voice.ui.onboarding.isBatteryAllowed
import app.fluffy.voice.ui.onboarding.requestBattery
import app.fluffy.voice.ui.onboarding.readInputSetup
import app.fluffy.voice.ui.onboarding.OnboardingScreen
import app.fluffy.voice.ui.onboarding.OnboardingState
import app.fluffy.voice.ui.onboarding.parseOnboardingStep
import app.fluffy.voice.ui.onboarding.OnboardingStep
import app.fluffy.voice.util.AccessibilityHelper
import app.fluffy.voice.util.HomePreferences
import app.fluffy.voice.util.StorageKeys
import app.fluffy.voice.util.RecordingModePrefs
import app.fluffy.voice.util.ApiOnlyPrefs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class OnboardingActivity : AppCompatActivity() {
    private val preferences by lazy { FluffyPreferences.of(this, StorageKeys.PREFS_FILE) }
    private val replay by lazy { intent.getBooleanExtra(EXTRA_REPLAY, false) }
    private var state = androidx.compose.runtime.mutableStateOf(OnboardingState())
    private var recorder: VadRecorder? = null
    private var recordStartMs = 0L

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        val needsSettings = !granted && !shouldShowRequestPermissionRationale(Manifest.permission.RECORD_AUDIO)
        HomePreferences.setMicrophoneSettingsRequired(this, needsSettings)
        update { copy(micGranted = granted, micDenied = needsSettings) }
        if (granted && !state.value.permissionOnly) startRecording()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val recovery = intent.getBooleanExtra(EXTRA_RECOVERY, false)
        if (preferences.getBoolean(KEY_ONBOARDING_DONE, false) && !recovery && !replay) {
            startActivity(MainActivity.homeIntent(this)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP))
            finish()
            return
        }
        val includeMic = savedInstanceState?.getBoolean(STATE_MIC) ?: (!hasMicPermission() || replay)
        val step = when {
            recovery && !replay -> recoveryStep()
            else -> {
                val savedStep = if (replay) savedInstanceState?.getString(KEY_STEP) else preferences.getString(KEY_STEP, null)
                runCatching { parseOnboardingStep(savedStep) }.getOrDefault(OnboardingStep.WELCOME)
            }
        }
        val initial = readState(step).copy(
            includeMicrophone = includeMic, repairing = recovery,
            recordingMode = savedInstanceState?.getString(STATE_RECORDING_MODE)
                ?: if (ApiOnlyPrefs.isEnabled(this)) RecordingModePrefs.API_ONLY
                   else RecordingModePrefs.onboardingChoice(this),
        )
        val restored = savedInstanceState?.getString(KEY_STEP)?.let { runCatching { OnboardingStep.valueOf(it) }.getOrNull() }
        val entry = (restored ?: step).takeIf { it in initial.steps } ?: initial.steps.firstOrNull()
        if (entry == null) { finish(); return }
        state.value = initial.copy(step = entry)
        setContent {
            FluffyTheme {
                OnboardingScreen(
                    state = state.value,
                    onBack = ::previousStep,
                    onContinue = { nextStep() },
                    onTry = ::tryMicrophone,
                    onAppSettings = ::openAppSettings,
                    onAccessibility = { AccessibilityHelper.openAccessibilitySettings(this) },
                    onBattery = ::requestBattery,
                    onRecordingMode = { mode -> update { copy(recordingMode = mode) } },
                )
            }
        }
        watchModel()
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                AppLifecycleDiagnostics.serviceConnected.collect { refreshSetup() }
            }
        }
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                previousStep()
            }
        })
    }

    override fun onResume() {
        super.onResume()
        refreshSetup()
    }

    private fun refreshSetup() = update {
        copy(
            micGranted = hasMicPermission(),
            accessibilityReady = accessibilityReady(),
            batteryReady = isBatteryAllowed(),
        ).readInputSetup(this@OnboardingActivity)
    }

    private fun readState(step: OnboardingStep): OnboardingState {
        return OnboardingState(
            step = step,
            micGranted = hasMicPermission(),
            micDenied = HomePreferences.microphoneSettingsRequired(this),
            modelReady = GigaAmModel.isInstalled(this),
            accessibilityReady = accessibilityReady(),
            batteryReady = isBatteryAllowed(),
        ).readInputSetup(this@OnboardingActivity)
    }

    private fun nextStep() {
        if (isFinishing) return
        val step = state.value.step
        if (step == OnboardingStep.DICTATION_SURFACE || step == OnboardingStep.TRY_IT) refreshSetup()
        if (!state.value.canContinue) return
        if (step == OnboardingStep.RECORDING_MODE) persistRecordingChoice()
        if (step == OnboardingStep.DICTATION_SURFACE && !state.value.micGranted) {
            update { copy(includeMicrophone = true) }
            showStep(OnboardingStep.TRY_IT)
            return
        }
        val entries = state.value.steps
        val index = entries.indexOf(state.value.step)
        if (index == entries.lastIndex) {
            finishOnboarding()
            return
        }
        showStep(entries[index + 1])
    }

    private fun previousStep() {
        val entries = state.value.steps
        val index = entries.indexOf(state.value.step)
        if (index <= 0) {
            finish()
            return
        }
        showStep(entries[index - 1])
    }

    private fun showStep(step: OnboardingStep) {
        if (state.value.recording) stopRecording()
        if (!replay && !state.value.repairing) preferences.edit()
            .putString(KEY_STEP, step.name).apply()
        update { copy(step = step) }
    }

    /** Applies the mode-step choice: API-only is its own flag, bubble modes are the interaction mode. */
    private fun persistRecordingChoice() {
        val mode = state.value.recordingMode
        if (mode == RecordingModePrefs.API_ONLY) {
            ApiOnlyPrefs.setEnabled(this, true)
        } else {
            ApiOnlyPrefs.setEnabled(this, false)
            if (mode == RecordingModePrefs.AFTER_PAUSE || mode == RecordingModePrefs.REPEAT_TAP) {
                RecordingModePrefs.write(this, mode)
            }
        }
    }

    private fun finishOnboarding() {
        if (state.value.repairing) { finish(); return }
        if (replay) {
            finish()
            return
        }
        preferences.edit()
            .putBoolean(KEY_ONBOARDING_DONE, true)
            .remove(KEY_STEP)
            .apply()
        startActivity(MainActivity.homeIntent(this).putExtra(MainActivity.EXTRA_JUST_FINISHED, true))
        finish()
    }

    private fun tryMicrophone() {
        when {
            !hasMicPermission() -> permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            state.value.recording -> stopRecording()
            else -> startRecording()
        }
    }

    @SuppressLint("MissingPermission")
    private fun startRecording() {
        if (state.value.recording || !state.value.modelReady) return
        update { copy(recording = true, transcript = "") }
        recordStartMs = android.os.SystemClock.elapsedRealtime()
        val appContext = applicationContext
        recorder = VadRecorder(appContext).also { active ->
            active.start(
                scope = lifecycleScope,
                transcriberProvider = {
                    withContext(Dispatchers.IO) {
                        OfflineTranscriber.getInstance(appContext)
                    }
                },
                onSegment = ::appendSegment,
            )
        }
    }

    private fun stopRecording() {
        if (!state.value.recording) return
        recorder?.stop()
        recorder = null
        update { copy(recording = false) }
        if (recordStartMs > 0) {
            AndroidStatsRecorder.create(applicationContext).addSeconds((android.os.SystemClock.elapsedRealtime() - recordStartMs) / 1000L,
            )
            recordStartMs = 0
        }
    }

    private suspend fun appendSegment(text: String) {
        if (text.isBlank()) return
        withContext(Dispatchers.Main) {
            update {
                copy(transcript = listOf(transcript, text.trim()).filter(String::isNotBlank).joinToString(" "))
            }
            AndroidStatsRecorder.create(applicationContext).addWords(StatsStore.countWords(text))
        }
    }

    private fun watchModel() {
        lifecycleScope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching { GigaAmModel.ensureInstalled(this@OnboardingActivity) }.isSuccess &&
                    GigaAmModel.isInstalled(this@OnboardingActivity)
            }
            update { copy(modelReady = ok, modelError = !ok) }
        }
    }

    private fun openAppSettings() {
        startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))
    }

    private fun hasMicPermission() = ContextCompat.checkSelfPermission(
        this,
        Manifest.permission.RECORD_AUDIO,
    ) == PackageManager.PERMISSION_GRANTED

    private fun accessibilityReady(): Boolean =
        AccessibilityHelper.isLiteServiceOperational(this) &&
            (AppLifecycleDiagnostics.serviceConnected.value) &&
            !app.fluffy.voice.util.AccessibilityHelper.isLiteShortcutEnabled(this)

    private fun recoveryStep(): OnboardingStep = when {
        !hasMicPermission() -> OnboardingStep.TRY_IT
        else -> OnboardingStep.DICTATION_SURFACE
    }

    private fun update(block: OnboardingState.() -> OnboardingState) { state.value = state.value.block() }

    override fun onPause() {
        if (state.value.recording) stopRecording()
        super.onPause()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putBoolean(STATE_MIC, state.value.includeMicrophone)
        outState.putString(KEY_STEP, state.value.step.name)
        outState.putString(STATE_RECORDING_MODE, state.value.recordingMode)
        super.onSaveInstanceState(outState)
    }

    companion object {
        const val EXTRA_RECOVERY = "recover_core_setup"
        private const val EXTRA_REPLAY = "replay_onboarding"
        internal fun replayIntent(context: android.content.Context) =
            Intent(context, OnboardingActivity::class.java).putExtra(EXTRA_REPLAY, true)
        private const val STATE_MIC = "setup_microphone_step"
        private const val STATE_RECORDING_MODE = "onboarding_recording_mode"
        private const val KEY_STEP = StorageKeys.Key.ONBOARDING_STEP
        private const val KEY_ONBOARDING_DONE = StorageKeys.Key.ONBOARDING_DONE
    }
}
