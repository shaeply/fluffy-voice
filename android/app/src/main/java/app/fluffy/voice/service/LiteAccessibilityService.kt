package app.fluffy.voice.service

import android.Manifest
import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.InputMethod
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.util.Log
import android.view.View
import android.view.accessibility.AccessibilityEvent
import androidx.annotation.RequiresApi
import androidx.core.content.ContextCompat
import app.fluffy.voice.R
import app.fluffy.voice.diagnostics.AppLifecycleDiagnostics
import app.fluffy.voice.diagnostics.LifecycleDiagnosticReason
import app.fluffy.voice.diagnostics.LifecycleJournal
import java.util.concurrent.atomic.AtomicBoolean
import app.fluffy.voice.model.GigaAmModel
import app.fluffy.voice.stats.AndroidStatsRecorder
import app.fluffy.voice.stats.StatsStore
import app.fluffy.voice.transcriber.OfflineTranscriber
import app.fluffy.voice.transcriber.PendingMicrophoneCapture
import app.fluffy.voice.transcriber.VadRecorder
import app.fluffy.voice.ui.MainActivity
import app.fluffy.voice.util.AccessibilityFrameworkCrashGuard
import app.fluffy.voice.util.AppLog
import app.fluffy.voice.util.Haptics
import app.fluffy.voice.settings.BirdClipboardPreferences
import app.fluffy.voice.model.settings.BirdClipboardMode
import app.fluffy.voice.util.Prefs
import app.fluffy.voice.util.RecordingModePrefs
import app.fluffy.voice.util.ApiOnlyPrefs
import app.fluffy.voice.util.VolumeKeyPrefs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
/**
 * Accessibility dictation service shown while the IME is visible. Legacy
 * mode inserts pause-split local recognition immediately. Contextual tap and
 * hold modes collect those fragments, then insert the complete
 * phrase after confirmation. Text insertion uses InputMethod.commitText on
 * Android 13+ with an accessibility-node fallback.
 */
class LiteAccessibilityService : AccessibilityService() {

    companion object {
        var instance: LiteAccessibilityService? = null
            private set
        private const val TAG = "LiteAccessibility"

        /**
         * Used by [app.fluffy.voice.util.Haptics] to dispatch haptic
         * feedback through our floating bubble — that view is alive
         * whenever the bubble is on screen, regardless of whether a
         * caller has an Activity context handy.
         */
        fun getBubbleViewIfAttached(): View? = instance?.bubbleOverlay?.getView()
    }

    private var bubbleOverlay: BubbleOverlayController? = null

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var vadRecorder: VadRecorder? = null
    private val pendingMicrophone by lazy { PendingMicrophoneCapture(this, scope) }
    @Volatile private var isVadActive = false
    private var recordingUiMode = BubbleOverlayController.RecordingUiMode.LEGACY
    /**
     * True when the bubble must never show: API-only mode, or the user asked to
     * never show it (volume-key dictation only). Read from prefs on each use so
     * toggling the setting takes effect immediately.
     */
    private fun cloudHiddenBySetting() =
        ApiOnlyPrefs.isEnabled(this) ||
            (VolumeKeyPrefs.isEnabled(this) && VolumeKeyPrefs.isHideBird(this))
    private var birdSession: BirdDictationDelivery? = null
    private var dictationTiming: DictationTiming? = null
    private val birdModel by lazy { BirdRecognitionModel(this, scope) }
    private val visibilityController by lazy {
        BubbleVisibilityController(
            service = this,
            overlay = { bubbleOverlay },
            isRecording = { isVadActive },
            recordingMode = { recordingUiMode },
            stopRecording = { stopVadRecording(silent = true) },
            editorInfo = ::currentEditorInfo,
            updateBirdModel = birdModel::update,
            birdHidden = { cloudHiddenBySetting() },
        )
    }

    private val inputMethodBridge by lazy { InputMethodBridgeFactory.create(this) }

    // Keep sub-second speech durations across fragments.
    @Volatile private var speechMillisRemainder: Long = 0L

    private val recordingLimit by lazy {
        RecordingLimitController(
            this,
            ::stopVadRecording,
            showNotice = { if (!cloudHiddenBySetting()) bubbleOverlay?.showNotice(it) },
        )
    }

    private val speechGrace = RecordingSpeechGrace { keep ->
        if (!cloudHiddenBySetting()) bubbleOverlay?.setKeepScreenOnOverride(keep)
    }

    private val screenOffReceiver = actionBroadcastReceiver(Intent.ACTION_SCREEN_OFF) {
        birdSession?.discard()
        stopVadRecording(silent = true)
    }

    // A retained IME can stay focused across unlock without a windows-changed event.
    private val userPresentReceiver = actionBroadcastReceiver(Intent.ACTION_USER_PRESENT) {
        visibilityController.update()
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        // Contain known framework input-method bookkeeping failures.
        AccessibilityFrameworkCrashGuard.install()
        instance = this
        AppLifecycleDiagnostics.onConnected(this)

        bubbleOverlay = BubbleOverlayController(this, bubbleCallbacks) { }.also {
            it.create(initiallyVisible = false)
        }

        registerActionReceiver(screenOffReceiver, Intent.ACTION_SCREEN_OFF)
        registerActionReceiver(userPresentReceiver, Intent.ACTION_USER_PRESENT)
        birdModel.update(true)

        bubbleOverlay?.getView()?.post { visibilityController.update() }

        if (GigaAmModel.isInstalled(this)) {
            scope.launch(Dispatchers.IO) {
                try {
                    VadRecorder.warmUp(this@LiteAccessibilityService)
                    Log.i(TAG, "VAD pre-warmed")
                } catch (e: Exception) {
                    Log.w(TAG, "Pre-warm failed: ${e.message}")
                }
            }
        }
    }

    private val cameraWindow by lazy { CameraVolumeWindow(this) }
    private val volumeKey by lazy {
        volumeKeyForDictation(
            this, bubbleCallbacks, { !ApiOnlyPrefs.isEnabled(this) && visibilityController.canUseVolumeKey() },
            startBirdHandsFree = ::startBirdHandsFree,
            activeWindow = { rootInActiveWindow?.windowId },
            cameraInForeground = { cameraWindow.isActive(visibilityController.currentForegroundPackage) },
        )
    }
    override fun onKeyEvent(event: android.view.KeyEvent): Boolean = volumeKey.onKeyEvent(event)
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        event ?: return
        visibilityController.onAccessibilityEvent(event)
        birdSession?.onEditorEvent(event)
    }

    private val textInserter by lazy {
        TextInserter(this, inputMethodBridge) { dictationTiming?.insertionFinished() }
    }
    internal fun beginBirdDelivery(mode: BubbleOverlayController.RecordingUiMode): BirdDictationDelivery {
        birdSession?.discard()
        val clipboardMode = BirdClipboardPreferences.mode(this)
        val clipboard = if (clipboardMode != BirdClipboardMode.INSERT || BirdClipboardPreferences.isEnabled(this))
            BirdClipboardDelivery(this, inputMethodBridge::activeStatisticsEditor, clipboardMode) else null
        return BirdDictationDelivery(this, mode,
            { BirdInsertionTarget.current(this, inputMethodBridge.activeStatisticsEditor()) },
            paste = { value, target -> attemptTextInsertion(insert = { textInserter.insert(value, target, clipboard) },
                reportFailure = { Log.w(TAG, "Paste: editor operation failed (${it.javaClass.simpleName})") }) },
            clipboard = clipboard,
        ).also { birdSession = it }
    }
    private fun currentEditorInfo() = resolveCurrentEditorInfo(this, inputMethodBridge)

    @SuppressLint("MissingPermission")
    private fun startVadRecording(
        uiMode: BubbleOverlayController.RecordingUiMode = BubbleOverlayController.RecordingUiMode.LEGACY,
        fromVolumeKey: Boolean = false,
    ) {
        // Keep ownership until onDone while a stopped recorder flushes its tail.
        if (isVadActive || vadRecorder != null) return
        recordingUiMode = uiMode
        // Bubble visibility follows cloudHiddenBySetting() for every recording source.
        // A one-time mic permission may be revoked between service sessions.
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
            != PackageManager.PERMISSION_GRANTED) {
            AppLog.log(this, "Service: tap with revoked RECORD_AUDIO → opening MainActivity")
            val intent = Intent(this, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
            try { startActivity(intent) } catch (e: Exception) {
                Log.w(TAG, "Failed to open MainActivity from bubble tap: ${e.message}")
            }
            return
        }
        if (!GigaAmModel.isInstalled(this)) {
            Log.w(TAG, "GigaAM model not installed — cannot start recording")
            AppLog.log(this, "Service: start attempt, but model not installed")
            return
        }
        val deliverySession = beginBirdDelivery(uiMode)
        val recorder = VadRecorder(this)
        val recognitionFailed = AtomicBoolean(false)
        val silentCapture = AtomicBoolean(false)
        val timing = DictationTiming().also { dictationTiming = it }
        recorder.start(
            scope = scope,
            preparedCapture = pendingMicrophone.take(),
            transcriberProvider = { OfflineTranscriber.getInstance(this@LiteAccessibilityService, timing::model) },
            onRecordingDuration = timing::audio,
            onSilentCapture = { silentCapture.set(true) },
            minSilenceSeconds = Prefs.getPauseLengthSeconds(this, atEnd = true),
            onSegment = deliverySession::accept,
            onDone = { hadText ->
                val countDictation = hadText && birdSession === deliverySession && vadRecorder === recorder
                if (!hadText && birdSession === deliverySession && vadRecorder === recorder) {
                    val reason = when {
                        recognitionFailed.get() -> LifecycleDiagnosticReason.BIRD_RECOGNITION_FAILED
                        silentCapture.get() -> LifecycleDiagnosticReason.BIRD_NO_AUDIO
                        else -> LifecycleDiagnosticReason.BIRD_NO_TEXT
                    }
                    LifecycleJournal.record(this@LiteAccessibilityService, reason)
                }
                runRecordingCompletion(
                    complete = { deliverySession.finish(hadText, timing) },
                    restoreReady = {
                        if (birdSession === deliverySession) birdSession = null
                        if (vadRecorder === recorder) {
                            vadRecorder = null
                            isVadActive = false
                            if (!cloudHiddenBySetting()) bubbleOverlay?.setProcessing(false)
                            speechGrace.reset()
                            visibilityController.update()
                        }
                    },
                )
                if (countDictation && deliverySession.canCountDictation) {
                    AndroidStatsRecorder.create(this@LiteAccessibilityService)
                        .recordDictation()
                }
            },
            // Accumulate milliseconds so short phrases are not rounded away.
            onSpeechMillis = { millis ->
                speechMillisRemainder += millis
                val whole = speechMillisRemainder / 1000L
                if (whole > 0L) {
                    AndroidStatsRecorder.create(this@LiteAccessibilityService).addSeconds(whole)
                    speechMillisRemainder -= whole * 1000L
                }
            },
            onRecognitionMetric = { speechMillis, processingMillis, success ->
                if (!success) recognitionFailed.set(true)
                timing.recognized()
                AndroidStatsRecorder.create(this@LiteAccessibilityService).recordRecognitionPerformance(
                    speechMillis,
                    processingMillis,
                    success,
                )
            },
            onRecognitionStarted = timing::recognize,
            onSpeechActive = { active ->
                if (isVadActive && vadRecorder === recorder) speechGrace.onSpeechActive(active)
            },
        )
        if (!recorder.isActive) {
            birdSession?.discard()
            birdSession = null
            if (!cloudHiddenBySetting()) {
                bubbleOverlay?.setRecording(false, uiMode)
                bubbleOverlay?.setProcessing(false)
                bubbleOverlay?.setKeepScreenOnOverride(false)
            }
            Haptics.reject(this)
            AppLog.log(this, "Service: VAD start rejected; overlay restored to idle")
            return
        }
        vadRecorder = recorder
        isVadActive = true
        scope.launch {
            recorder.firstAcceptedPcm?.await() ?: return@launch
            if (!isVadActive || vadRecorder !== recorder) return@launch
            Haptics.longPress(this@LiteAccessibilityService)
            if (!cloudHiddenBySetting()) bubbleOverlay?.setRecording(true, uiMode)
            Log.i(TAG, "VAD recording started")
        }
        scheduleAutoStop()
    }

    private fun startBirdHandsFree(): (() -> Boolean)? {
        if (isVadActive || ApiOnlyPrefs.isEnabled(this) || !visibilityController.canUseVolumeKey()) return null
        startVadRecording(BubbleOverlayController.RecordingUiMode.CONFIRM, fromVolumeKey = true)
        val session = birdSession?.takeIf { isVadActive } ?: return null
        return stop@{
            if (!isVadActive || birdSession !== session) return@stop false
            stopVadRecording()
            true
        }
    }

    private fun stopVadRecording(silent: Boolean = false) {
        if (!isVadActive) return
        birdSession?.sealTarget()
        dictationTiming?.release()
        isVadActive = false
        // Graceful stop flushes the buffered tail, including the last word.
        vadRecorder?.stop()
        recordingLimit.cancel()
        speechGrace.reset()
        if (!silent) Haptics.doubleTap(this)
        if (!cloudHiddenBySetting()) {
            if (birdSession?.deferred == true) {
                // Keep the processing indicator alive while the recorded tail finishes.
                bubbleOverlay?.finishRecordingAndStartProcessing()
            } else {
                bubbleOverlay?.setRecording(false)
                bubbleOverlay?.setKeepScreenOnOverride(false)
            }
        }
        Log.i(TAG, "VAD recording stopped")
    }

    private fun cancelVadRecording() {
        if (!isVadActive) return
        isVadActive = false
        birdSession?.discard()
        birdSession = null
        vadRecorder?.cancel()
        vadRecorder = null
        recordingLimit.cancel()
        speechGrace.reset()
        if (!cloudHiddenBySetting()) {
            bubbleOverlay?.setRecording(false, recordingUiMode)
            bubbleOverlay?.setProcessing(false)
            bubbleOverlay?.setKeepScreenOnOverride(false)
        }
        Haptics.reject(this)
        AppLog.log(this, "Service: contextual recording cancelled")
        visibilityController.update()
    }

    private fun scheduleAutoStop() {
        recordingLimit.arm(
            officialReady = false,
            streaming = birdSession?.deferred != true,
            selfHosted = false,
            keepScreenOn = Prefs.isKeepScreenOnEnabled(this),
            fallbackMinutes = Prefs.getAutoStopMinutes(this),
        )
    }

    override fun onInterrupt() = AppLifecycleDiagnostics.onInterrupted(this)
    private val bubbleCallbacks = bubbleRecordingCallbacks(
        onTap = {
            if (isVadActive) {
                stopVadRecording()
            } else if (
                RecordingModePrefs.read(this@LiteAccessibilityService) ==
                RecordingModePrefs.REPEAT_TAP
            ) {
                startVadRecording(uiMode = BubbleOverlayController.RecordingUiMode.CONFIRM)
            } else {
                startVadRecording()
            }
        },
        onHoldStart = { fromVolumeKey ->
            startVadRecording(BubbleOverlayController.RecordingUiMode.HOLD, fromVolumeKey)
        },
        onHoldStop = { silent -> if (silent) cancelVadRecording() else stopVadRecording() },
        onConfirm = { if (isVadActive) stopVadRecording() },
        onCancel = ::cancelVadRecording,
        isVadActive = { isVadActive },
        onPointerDown = { if (!isVadActive && vadRecorder == null) pendingMicrophone.prepare() },
        onPointerCancel = { pendingMicrophone.discard(scope) },
    )

    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        // Wallpaper colour changes arrive here on API 31+. Rebuild the bubble
        // with a fresh DC-wrapped context so the new accent takes effect
        // without the user having to toggle the service.
        bubbleOverlay?.rebuild(initiallyVisible = visibilityController.isImeVisible)
    }

    /**
     * Called from Settings after the user moves the transparency slider — the
     * existing BubbleView picks up the new alpha immediately; no rebuild.
     */
    fun applyBubbleAlphaFromPrefs() {
        bubbleOverlay?.applyAlpha()
    }

    internal fun showRecordingWarningForTest() = bubbleOverlay?.showNotice(R.string.recording_limit_warning)

    /**
     * Called from Settings after the user moves the size slider. Size changes
     * affect onMeasure() output, so we rebuild the bubble (same path as the
     * wallpaper-colour reaction) instead of trying to re-layout in place.
     */
    fun applyBubbleSizeFromPrefs() {
        bubbleOverlay?.applySize(initiallyVisible = visibilityController.isImeVisible)
    }

    /**
     * True when the bubble is currently painted on screen.
     */
    fun isBubbleVisible(): Boolean = bubbleOverlay?.isVisible() == true

    fun refreshDictationSurface() = visibilityController.update()

    fun isAlwaysShowEnabled(): Boolean = visibilityController.isAlwaysShowEnabled()

    fun toggleAlwaysShow() = visibilityController.toggleAlwaysShow()

    fun applyBubbleSideFromPrefs() { bubbleOverlay?.applySide() }

    fun applyBubbleEdgeMarginFromPrefs() { bubbleOverlay?.applyEdgeMargin() }

    fun applyBubbleThemeFromPrefs() =
        bubbleOverlay?.rebuild(initiallyVisible = visibilityController.isImeVisible)

    override fun onDestroy() {
        pendingMicrophone.discard(scope)
        instance = null
        AppLifecycleDiagnostics.onStopped(this)
        // Service destruction must never flush or insert a half-finished
        // phrase. It also has to release the process-wide recognition lease
        // before another Binder client can start.
        isVadActive = false
        volumeKey.reset()
        birdSession?.discard()
        vadRecorder?.cancel()
        vadRecorder = null
        recordingLimit.cancel()
        scope.cancel()
        try { unregisterReceiver(screenOffReceiver) } catch (_: Exception) {}
        try { unregisterReceiver(userPresentReceiver) } catch (_: Exception) {}
        visibilityController.destroy()
        speechGrace.reset()
        bubbleOverlay?.destroy()
        bubbleOverlay = null; super.onDestroy()
    }
}
