// SPDX-License-Identifier: GPL-3.0-only
// Sample client for Govorun's offline Recognition API (protocol version 2).
//
// Copy docs/recognition-api/aidl/*.aidl into your project (package must stay
// com.govorun.api.v1) and keep RecognitionApi.kt constants in sync — or bind
// defensively with plain integers. The full contract: docs/recognition-api/README.md.
//
// This file is a reference implementation: it binds, authorizes, checks the
// engine, recognizes a ready PCM file with word timestamps and progress, and
// streams a live 16 kHz mono 16-bit PCM source phrase by phrase.

package com.example.govorun.client

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.IBinder
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.util.Log
import com.govorun.api.v1.IContinuousRecognitionCallback
import com.govorun.api.v1.IRecognitionCallback
import com.govorun.api.v1.IRecognitionProgressCallback
import com.govorun.api.v1.IRecognitionService
import java.io.File
import java.util.UUID
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/** Copy from Govorun's RecognitionApi.kt; kept inline here so the sample has no upstream dependency. */
object GovorunRecognition {
    const val SERVICE_ACTION = "com.govorun.api.RECOGNITION_SERVICE"
    const val PROTOCOL_VERSION = 2

    const val AUTHORIZATION_REQUIRED = 0
    const val AUTHORIZATION_GRANTED = 1

    const val CAPABILITY_LONG_FORM_FILES = 1 shl 2
    const val CAPABILITY_WORD_TIMESTAMPS = 1 shl 3
    const val CAPABILITY_SHARED_ENGINE = 1 shl 4
    const val CAPABILITY_ENGINE_STATUS = 1 shl 8
    const val CAPABILITY_RECOGNITION_PROGRESS = 1 shl 9

    const val CONTINUOUS_PROFILE_DEFAULT = 0
    const val CONTINUOUS_PROFILE_TASK_FLOW = 1
    const val CONTINUOUS_PROFILE_FILE = 2

    const val ENGINE_STATUS_UNAVAILABLE = 0
    const val ENGINE_STATUS_LOADING = 1
    const val ENGINE_STATUS_READY = 2

    const val ERROR_UNAUTHORIZED = 1
    const val ERROR_BUSY = 2
    const val ERROR_MODEL_UNAVAILABLE = 3
    const val ERROR_INVALID_AUDIO = 4
    const val ERROR_RECOGNITION_FAILED = 5
    const val ERROR_UNSUPPORTED_VERSION = 6
    const val ERROR_CANCELED = 7
    const val ERROR_LIMIT_EXCEEDED = 8
    const val ERROR_PREEMPTED = 9

    const val SAMPLE_RATE_HZ = 16_000
    const val CHANNEL_COUNT = 1
    const val BITS_PER_SAMPLE = 16

    const val CONTINUOUS_FLAG_WORD_TIMESTAMPS = 1 shl 16
}

/**
 * One connection per consuming process is enough: Govorun multiplexes sessions.
 * All callbacks arrive on Binder threads — hop to your own dispatcher for UI work.
 */
class GovorunRecognitionClient(private val context: Context) : ServiceConnection {

    private var service: IRecognitionService? = null
    private var protocolVersion = 0
    private var capabilities = 0
    private val pendingSessions = LinkedBlockingQueue<SessionEvent>()

    private data class SessionEvent(val sessionId: String, val text: String?, val errorCode: Int?)

    /** Call once; rebinds automatically after Govorun updates in the background. */
    fun connect(onReady: (GovorunRecognitionClient.() -> Unit)? = null) {
        // Debug builds answer under com.govorun.lite.debug; try both if you test against one.
        val intent = Intent(GovorunRecognition.SERVICE_ACTION).setPackage("com.govorun.lite")
        if (service != null) { onReady?.invoke(this); return }
        context.bindService(intent, this, Context.BIND_AUTO_CREATE)
    }

    override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
        service = IRecognitionService.Stub.asInterface(binder)
        protocolVersion = runCatching { service?.protocolVersion ?: 0 }.getOrDefault(0)
        capabilities = runCatching { service?.capabilities ?: 0 }.getOrDefault(0)
        onServiceReady?.invoke()
    }

    override fun onServiceDisconnected(name: ComponentName?) {
        service = null // Govorun was updated or killed; reconnect on the next call.
    }

    private var onServiceReady: (() -> Unit)? = null

    fun disconnect() {
        service = null
        runCatching { context.unbindService(this) }
    }

    private fun service(): IRecognitionService = requireNotNull(service) { "Govorun service is not bound" }

    private fun has(capability: Int) = capabilities and capability != 0

    /** True when the person already granted recognition to this app. */
    fun isAuthorized(): Boolean =
        runCatching {
            service().getAuthorizationStatus(context.packageName) == GovorunRecognition.AUTHORIZATION_GRANTED
        }.getOrDefault(false)

    /**
     * Opens Govorun's consent dialog. The PendingIntent is one-shot and immutable:
     * launch it with an ActivityResult flow and re-check isAuthorized() afterwards.
     */
    fun requestAuthorization() {
        // Launch the returned PendingIntent (one-shot, immutable) with
        // activity.launchIntentSenderRequest(...) and re-check isAuthorized() on the result.
        service().createAuthorizationRequest(context.packageName)
    }

    /** Cheap probe that never initializes the engine; requires CAPABILITY_ENGINE_STATUS. */
    fun engineStatus(): Int =
        if (has(GovorunRecognition.CAPABILITY_ENGINE_STATUS)) {
            runCatching { service().engineStatus }.getOrDefault(GovorunRecognition.ENGINE_STATUS_LOADING)
        } else {
            GovorunRecognition.ENGINE_STATUS_READY // protocol 1 fallback: just try
        }

    /**
     * Recognizes a ready PCM file (16 kHz mono 16 bit) and blocks until the final
     * result or error. Word timestamps require CAPABILITY_WORD_TIMESTAMPS; progress
     * requires CAPABILITY_RECOGNITION_PROGRESS and Govorun protocol >= 2.
     */
    fun recognizeFile(pcm: File, withWordTimestamps: Boolean = true): String {
        val sessionId = UUID.randomUUID().toString()
        ParcelFileDescriptor.open(pcm, ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
            val service = service()
            val timed = withWordTimestamps && has(GovorunRecognition.CAPABILITY_WORD_TIMESTAMPS)
            val useProgress = protocolVersion >= GovorunRecognition.PROTOCOL_VERSION &&
                has(GovorunRecognition.CAPABILITY_RECOGNITION_PROGRESS)
            val callback = object : IRecognitionCallback.Stub() {
                override fun onFinalResult(id: String?, text: String?) {
                    pendingSessions += SessionEvent(id ?: sessionId, text, null)
                }

                override fun onError(id: String?, code: Int, message: String?) {
                    Log.w("GovorunClient", "$id failed: $code $message")
                    pendingSessions += SessionEvent(id ?: sessionId, null, code)
                }

                override fun onFinalResultTimed(
                    id: String?, text: String?, starts: LongArray?, ends: LongArray?, words: Array<out String>?,
                ) {
                    // Word times are millisecond offsets from the start of the file.
                    Log.d("GovorunClient", "$id timed words: ${words?.size}")
                    pendingSessions += SessionEvent(id ?: sessionId, text, null)
                }
            }
            if (useProgress) {
                val progress = object : IRecognitionProgressCallback.Stub() {
                    override fun onProgress(id: String?, processedMs: Long, totalMs: Long) {
                        Log.d("GovorunClient", "$id fed ${processedMs}/${totalMs} ms")
                    }
                }
                if (timed) service.recognizeTimedWithProgress(
                    context.packageName, sessionId, fd, GovorunRecognition.SAMPLE_RATE_HZ,
                    GovorunRecognition.CHANNEL_COUNT, GovorunRecognition.BITS_PER_SAMPLE, callback, progress,
                ) else service.recognizeWithProgress(
                    context.packageName, sessionId, fd, GovorunRecognition.SAMPLE_RATE_HZ,
                    GovorunRecognition.CHANNEL_COUNT, GovorunRecognition.BITS_PER_SAMPLE, callback, progress,
                )
            } else if (timed) {
                service.recognizeTimed(
                    context.packageName, sessionId, fd, GovorunRecognition.SAMPLE_RATE_HZ,
                    GovorunRecognition.CHANNEL_COUNT, GovorunRecognition.BITS_PER_SAMPLE, callback,
                )
            } else {
                service.recognize(
                    context.packageName, sessionId, fd, GovorunRecognition.SAMPLE_RATE_HZ,
                    GovorunRecognition.CHANNEL_COUNT, GovorunRecognition.BITS_PER_SAMPLE, callback,
                )
            }
            // A demo wait; production code should keep its own completion signal instead.
            while (true) {
                val event = pendingSessions.poll(5, TimeUnit.SECONDS) ?: continue
                if (event.sessionId != sessionId) continue
                event.text?.let { return it }
                throw GovorunException(event.errorCode ?: GovorunRecognition.ERROR_RECOGNITION_FAILED)
            }
        }
    }

    /**
     * Live streaming: feed PCM chunks through [write], finished phrases come back
     * through [onPhrase]. Govorun's own dictation preempts the stream unless the
     * service advertises CAPABILITY_DICTATION_SIGNAL and the flag is requested;
     * see the contract for CONTINUOUS_FLAG_DICTATION_SIGNAL.
     */
    fun openStream(onPhrase: (sequence: Long, text: String) -> Unit): StreamWriter {
        val sessionId = UUID.randomUUID().toString()
        val service = service()
        val pipe = ParcelFileDescriptor.createPipe()
        val startedAt = SystemClock.elapsedRealtime()
        service.recognizeContinuous(
            context.packageName, sessionId,
            ParcelFileDescriptor.AutoCloseInputStream(pipe.readEnd),
            GovorunRecognition.SAMPLE_RATE_HZ, GovorunRecognition.CHANNEL_COUNT,
            GovorunRecognition.BITS_PER_SAMPLE,
            object : IContinuousRecognitionCallback.Stub() {
                override fun onReady(id: String?) = Unit

                override fun onSpeechStateChanged(id: String?, active: Boolean) = Unit

                override fun onFinalResult(id: String?, sequence: Long, text: String?) {
                    if (text != null) onPhrase(sequence, text)
                }

                override fun onStopped(id: String?) = Unit

                override fun onError(id: String?, code: Int, message: String?) {
                    Log.w("GovorunClient", "stream $id failed after ${SystemClock.elapsedRealtime() - startedAt} ms: $code $message")
                }

                override fun onFinalResultTimed(
                    id: String?, sequence: Long, text: String?, starts: LongArray?, ends: LongArray?, words: Array<out String>?,
                ) = Unit

                override fun onPrimaryDictation(id: String?, active: Boolean, elapsedRealtimeMs: Long) = Unit
            },
        )
        return StreamWriter(sessionId, pipe.writeEnd, onStopped = { service.cancel(context.packageName, sessionId) })
    }

    /** Minimal PCM feeder; replace with your microphone pipeline. */
    class StreamWriter(
        private val sessionId: String,
        private val writeEnd: ParcelFileDescriptor,
        private val onStopped: () -> Unit,
    ) {
        fun write(pcm: ByteArray) = writeEnd.write(pcm)

        /** Ends the stream: closing the descriptor is itself the end-of-stream signal. */
        fun finish() {
            runCatching { writeEnd.close() }
        }

        fun cancel() {
            onStopped()
            runCatching { writeEnd.close() }
        }

        val id: String get() = sessionId
    }
}

class GovorunException(val code: Int) : RuntimeException("Govorun recognition error $code")

/* Usage sketch:

val client = GovorunRecognitionClient(context).apply { connect() }
if (!client.isAuthorized()) { client.requestAuthorization(); return }
when (client.engineStatus()) {
    GovorunRecognition.ENGINE_STATUS_READY -> {}
    GovorunRecognition.ENGINE_STATUS_LOADING -> retryInASecond()
    else -> waitingForFirstGovorunLaunch()
}
val text = client.recognizeFile(File(cacheDir, "clip.pcm"))
*/
