package com.govorun.lite.keyboard

import android.Manifest
import android.content.pm.PackageManager
import android.content.Context
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.view.inputmethod.EditorInfo
import com.govorun.lite.R
import com.govorun.lite.BuildConfig
import com.govorun.lite.model.GigaAmModel
import com.govorun.lite.service.InputFieldFilter
import com.govorun.lite.service.LastDictation
import com.govorun.lite.service.RecordingLimitController
import com.govorun.lite.service.RecordingSpeechGrace
import com.govorun.lite.service.StreamingVoiceMarker
import com.govorun.lite.service.shouldKeepDictationScreenOn
import com.govorun.lite.shared.SharedDictationDelivery
import com.govorun.lite.stats.AndroidStatsRecorder
import com.govorun.lite.stats.StatsStore
import com.govorun.lite.transcriber.Dictionary
import com.govorun.lite.transcriber.OfflineTranscriber
import com.govorun.lite.transcriber.PendingMicrophoneCapture
import com.govorun.lite.transcriber.RecognitionSessionCoordinator
import com.govorun.lite.transcriber.VadRecorder
import com.govorun.lite.util.Prefs
import com.govorun.lite.util.RecordingModePrefs
import com.govorun.lite.util.VoiceMarkerPrefs
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import ru.govorun.keyboard.DictationInsertionKind
import ru.govorun.keyboard.DictationTrigger
import ru.govorun.keyboard.KeyboardDictationHaptic
import ru.govorun.keyboard.VoicePhase

/** Adapts the same capture, recognition and text processing used by the bird to an IME editor. */
internal class KeyboardDictationSession(
    private val context: Context,
    private val stats: AndroidStatsRecorder,
    private val render: (VoicePhase, String, Boolean) -> Unit,
    private val insert: suspend (Long, String, DictationInsertionKind, String?) -> Boolean,
    private val speech: (Boolean) -> Unit = {},
    private val haptic: (KeyboardDictationHaptic) -> Unit,
    private val notice: (String) -> Unit,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val pending = PendingMicrophoneCapture(context, scope)
    private val limit = RecordingLimitController(
        context, stopRecording = { stop() }, showNotice = { notice(context.getString(it)) },
        warningFeedback = { haptic(KeyboardDictationHaptic.CONFIRM) },
    )
    private var preparedEditor: Long? = null
    private var current: KeyboardDictationCapture? = null
    private var status = "Готово"
    private var speechActive = false
    private val speechGrace = RecordingSpeechGrace {
        speechActive = it
        updateScreen()
    }

    private var phase = VoicePhase.READY
        private set
    private val active get() = current != null
    private val capturing get() = phase == VoicePhase.LISTENING

    fun prepare(editor: Long, target: EditorInfo) {
        if (active || preparedEditor != null || cancelledRecording.get() != null) return
        if (unavailable(target) != null) return
        preparedEditor = editor
        pending.prepare()
    }

    fun discardPreparation() {
        preparedEditor = null
        pending.discard(scope)
    }

    fun start(editor: Long, target: EditorInfo, source: ParcelFileDescriptor?,
              trigger: DictationTrigger) {
        if (active) {
            source?.close()
            return
        }
        val reader = keyboardRecordedAudio
        val failure = unavailable(target)
        if (failure != null || (source != null && (!BuildConfig.DEBUG || reader == null))) {
            source?.close()
            discardPreparation()
            show(VoicePhase.ERROR, failure ?: "Не удалось распознать звук")
            return
        }
        val privateField = target.imeOptions and EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING != 0 ||
            ru.govorun.keyboard.isKeyboardLookup(target)
        val mode = when {
            trigger != DictationTrigger.TAP -> DictationInputMode.HOLD
            source != null || RecordingModePrefs.read(context) == RecordingModePrefs.REPEAT_TAP ->
                DictationInputMode.CONFIRM
            else -> DictationInputMode.AUTO
        }
        val session = KeyboardDictationCapture(editor, mode, privateField,
            StreamingVoiceMarker(VoiceMarkerPrefs.deliveryMarker(context)))
        current = session
        if (source != null && reader != null) {
            discardPreparation()
            recognizeAudio(session, source, reader)
            return
        }

        show(VoicePhase.CONNECTING, "Готовлю запись…")
        val startup = scope.launch(start = CoroutineStart.LAZY) {
            // Cancellation stops the microphone immediately, but the old worker still owns the engine
            // until its cleanup finishes. A new tap can arrive during that interval.
            cancelledRecording.get()?.join()
            if (current === session) startMicrophone(session)
        }
        session.startup = startup
        startup.start()
    }

    private fun startMicrophone(session: KeyboardDictationCapture) {
        val prepared = if (preparedEditor == session.editor) pending.take() else null
        discardPreparation()
        val recorder = VadRecorder(context)
        var modelPreparationFailed = false
        recorder.start(
            scope = scope,
            preparedCapture = prepared,
            transcriberProvider = {
                // The recorder already buffers PCM while the model files are being installed.
                if (!GigaAmModel.isInstalled(context)) {
                    try {
                        GigaAmModel.ensureInstalled(context)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (error: Exception) {
                        modelPreparationFailed = true
                        throw error
                    }
                }
                OfflineTranscriber.getInstance(context) { millis, cached ->
                    session.timing?.model(millis, cached)
                }
            },
            minSilenceSeconds = Prefs.getPauseLengthSeconds(context, atEnd = true),
            onSegment = { text -> if (current === session) accept(session, text) },
            onDone = { hadText ->
                if (current === session) {
                    if (modelPreparationFailed) {
                        haptic(KeyboardDictationHaptic.REJECT)
                        finish(session, VoicePhase.ERROR, "Не удалось подготовить распознавание")
                    } else if (phase == VoicePhase.CONNECTING && !hadText) microphoneFailed(session)
                    else session.processing = scope.launch { complete(session, hadText) }
                }
            },
            onSpeechMillis = stats::addSpeechMillis,
            onSpeechActive = { active ->
                if (current === session && capturing) { speechGrace.onSpeechActive(active); speech(active) }
            },
            onRecognitionMetric = { speech, elapsed, success ->
                if (session.streaming && success) session.streamingRecognitionMillis += elapsed
                session.timing?.recognized()
                stats.recordRecognitionPerformance(speech, elapsed, success)
            },
            onRecognitionStarted = { session.timing?.recognize() },
            onRecordingDuration = { millis ->
                session.timing?.release()
                session.timing?.audio(millis)
            },
        )
        if (!recorder.isActive) {
            microphoneFailed(session)
            return
        }
        session.recorder = recorder
        val firstPcm = recorder.firstAcceptedPcm
        session.startup = scope.launch {
            val started = try {
                firstPcm != null && withTimeoutOrNull(MICROPHONE_READY_TIMEOUT_MS) {
                    firstPcm.await()
                    true
                } == true
            } catch (_: CancellationException) {
                ensureActive()
                false
            }
            if (current !== session || phase != VoicePhase.CONNECTING) return@launch
            if (started) signalRecordingStarted(session) else microphoneFailed(session)
        }
    }

    private fun microphoneFailed(session: KeyboardDictationCapture) {
        trackCancelledRecording(session.recorder?.cancel())
        haptic(KeyboardDictationHaptic.REJECT)
        finish(session, VoicePhase.ERROR, context.getString(R.string.notice_recording_start_failed))
    }

    private fun signalRecordingStarted(session: KeyboardDictationCapture) {
        haptic(KeyboardDictationHaptic.START)
        show(VoicePhase.LISTENING, "Слушаю…")
        limit.arm(
            officialReady = false,
            streaming = session.streaming,
            selfHosted = false,
            keepScreenOn = Prefs.isKeepScreenOnEnabled(context),
            fallbackMinutes = Prefs.getAutoStopMinutes(context),
        )
    }

    fun stop() {
        discardPreparation()
        val session = current ?: return
        if (!capturing && phase != VoicePhase.CONNECTING) {
            if (phase == VoicePhase.PROCESSING) updateScreen()
            return
        }
        val recorder = session.recorder
        if (recorder == null) {
            finish(session, VoicePhase.READY, "Отменено")
            return
        }
        session.startup?.cancel()
        limit.cancel()
        session.timing?.release()
        recorder.stop()
        haptic(KeyboardDictationHaptic.CONFIRM)
        show(VoicePhase.PROCESSING, "Обрабатываю…")
        speechGrace.reset()
    }

    fun cancel() {
        discardPreparation()
        val session = current ?: return
        finish(session, VoicePhase.READY, "Отменено")
        trackCancelledRecording(session.recorder?.cancel())
        session.processing?.cancel()
        session.streamingDelivery?.cancel()
    }

    fun close() {
        cancel()
        scope.cancel()
    }

    private fun unavailable(target: EditorInfo?): String? = when {
        target?.packageName.isNullOrEmpty() || InputFieldFilter.isPasswordField(target) ->
            "Голос недоступен для этого поля"
        context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED ->
            "Разрешите микрофон в настройках Говоруна"
        else -> null
    }

    private fun accept(session: KeyboardDictationCapture, text: String) {
        val fragment = session.transcript.accept(text) ?: return
        queueDelivery(session) { stream(session, session.marker.accept(fragment)) }
    }

    private fun queueDelivery(session: KeyboardDictationCapture, action: suspend () -> Unit) {
        val previous = session.streamingDelivery
        session.streamingDelivery = scope.launch {
            previous?.join()
            if (current === session) action()
        }
    }

    private suspend fun complete(session: KeyboardDictationCapture, hadText: Boolean) {
        if (current !== session) return
        limit.cancel()
        show(VoicePhase.PROCESSING, "Обрабатываю…")
        try {
            session.streamingDelivery?.join()
            if (!hadText || current !== session) return
            val finalText = session.transcript.complete()
            if (session.streaming) {
                finalText?.let { stream(session, session.marker.accept(it)) }
                stream(session, session.marker.flush(true))
                val suffixKind = if (session.insertedStreamingText) DictationInsertionKind.SUFFIX
                else DictationInsertionKind.UNTRACKED
                stream(session, session.marker.suffix(true), suffixKind)
            } else if (finalText != null) {
                deliverParagraph(session, finalText)
            }
        } finally {
            val status = if (hadText) "Готово" else "Речь не распознана"
            finish(session, VoicePhase.READY, status)
        }
    }

    private suspend fun deliverParagraph(session: KeyboardDictationCapture, text: String) {
        val original = Dictionary.applyReplacements(context, text)
        if (original.isEmpty()) return
        session.timing?.process(original.length)
        val plan = SharedDictationDelivery.prepare(original, original,
            VoiceMarkerPrefs.deliveryMarker(context), fallback = false, hasOutcomePass = false, latencyKnown = false)
        session.timing?.result(plan.text.length)
        if (!plan.insert) return
        val inserted = deliver(session, plan.text)
        if (inserted && !session.privateField) LastDictation.remember(context, plan.text)
    }

    private suspend fun stream(session: KeyboardDictationCapture, text: String?, kind: DictationInsertionKind = DictationInsertionKind.FRAGMENT) {
        if (text == null) return
        val value = Dictionary.applyReplacements(context, text)
        if (value.isEmpty()) return
        deliver(session, value, kind)
    }

    private suspend fun deliver(session: KeyboardDictationCapture, text: String, kind: DictationInsertionKind = DictationInsertionKind.FINAL, original: String? = null): Boolean {
        if (text.isEmpty() || current !== session) return false
        val insertionStarted = if (session.streaming && session.timing != null) SystemClock.elapsedRealtimeNanos() else null
        val inserted = insert(session.editor, text, kind, original)
        if (inserted && session.streaming && !session.privateField) {
            if (session.insertedText.isNotEmpty() && !session.insertedText.last().isWhitespace() && !text.startsWith('\n')) session.insertedText.append(' ')
            session.insertedText.append(text)
            LastDictation.remember(context, session.insertedText.toString())
        }
        if (inserted && kind == DictationInsertionKind.FRAGMENT) session.insertedStreamingText = true
        if (insertionStarted != null) {
            session.streamingInsertionNanos += SystemClock.elapsedRealtimeNanos() - insertionStarted
            session.streamingInsertionFailed = session.streamingInsertionFailed || !inserted
        } else session.timing?.insertionFinished()
        if (inserted) stats.addWords(StatsStore.countWords(text))
        return inserted
    }

    private fun recognizeAudio(session: KeyboardDictationCapture, source: ParcelFileDescriptor, reader: KeyboardRecordedAudio) {
        show(VoicePhase.PROCESSING, "Обрабатываю…")
        session.processing = scope.launch {
            val lease = RecognitionSessionCoordinator.process.acquirePrimary()
            if (lease == null) {
                source.close()
                finish(session, VoicePhase.ERROR, "Распознавание уже занято")
                return@launch
            }
            try {
                session.timing?.release()
                val text = withContext(Dispatchers.IO) {
                    reader.recognize(context, session, source)
                }
                if (current === session) {
                    accept(session, text)
                    complete(session, text.isNotBlank())
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                finish(session, VoicePhase.ERROR, "Не удалось распознать звук")
            } finally {
                runCatching { source.close() }
                RecognitionSessionCoordinator.process.release(lease)
            }
        }
    }

    private fun finish(session: KeyboardDictationCapture, next: VoicePhase, message: String) {
        if (current !== session) return
        current = null
        session.startup?.cancel()
        limit.cancel()
        session.transcript.discard()
        show(next, message)
        speechGrace.reset()
    }

    private fun show(next: VoicePhase, message: String) {
        phase = next
        status = message
        updateScreen()
    }

    private fun updateScreen() {
        val keep = shouldKeepDictationScreenOn(
            context,
            recording = capturing,
            processing = phase == VoicePhase.PROCESSING && current?.streaming == false,
            speechActive = speechActive,
        )
        render(phase, status, keep)
    }

    private companion object {
        const val MICROPHONE_READY_TIMEOUT_MS = 15_000L
        // Rebinding the IME creates a new session while the previous recorder may
        // still own the process-wide recognition engine during cancellation.
        val cancelledRecording = AtomicReference<Job?>()

        fun trackCancelledRecording(job: Job?) {
            if (job == null || job.isCompleted) return
            cancelledRecording.set(job)
            job.invokeOnCompletion { cancelledRecording.compareAndSet(job, null) }
        }
    }
}
