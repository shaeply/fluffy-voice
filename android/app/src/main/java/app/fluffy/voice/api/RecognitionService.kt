package app.fluffy.voice.api

import app.fluffy.voice.transcriber.TimedTranscript
import app.fluffy.voice.transcriber.TimedWord
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.os.Bundle
import android.os.Binder
import android.os.IBinder
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import com.govorun.api.v1.IAuthCallback
import com.govorun.api.v1.IBenchmarkCallback
import com.govorun.api.v1.IContinuousRecognitionCallback
import com.govorun.api.v1.IRecognitionCallback
import com.govorun.api.v1.IRecognitionProgressCallback
import com.govorun.api.v1.IRecognitionService
import app.fluffy.voice.BuildConfig
import app.fluffy.voice.model.GigaAmModel
import java.io.File
import app.fluffy.voice.transcriber.OfflineTranscriber
import app.fluffy.voice.transcriber.RecognitionSessionArbiter
import app.fluffy.voice.transcriber.RecognitionSessionCoordinator
import app.fluffy.voice.util.Prefs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

class RecognitionService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var identities: CallerIdentityResolver
    private lateinit var authorizations: RecognitionAuthorizationStore
    private val sessionLock = Any()
    private val sessions = mutableListOf<RecognitionProviderSession>()
    /** Time since the process bound the service; the warm end of the IPC surface. */
    @Volatile private var bindElapsedMs = 0L
    /** The IBinder handed to the client, used by the self-benchmark to measure real round-trips. */
    @Volatile private var boundBinder: IBinder? = null
    /** One benchmark at a time: repeated runs would load a 250 MB model for nothing. */
    private val benchmarkRunning = AtomicBoolean(false)
    @Volatile private var benchmarkSessionId: String? = null
    @Volatile private var benchmarkCallback: IBenchmarkCallback? = null
    private var benchmarkJob: Job? = null
    /** Temp PCM files written by recognizeAudio, deleted when their session ends. */
    private val tempFiles = HashMap<String, File>()

    override fun onCreate() {
        super.onCreate()
        RecognitionApiControl.attach(this)
        identities = CallerIdentityResolver(this)
        authorizations = RecognitionAuthorizationStore(this)
    }

    override fun onBind(intent: Intent?): IBinder? {
        val result = binder.takeIf { intent?.action == RecognitionApi.SERVICE_ACTION }
        if (result != null) {
            boundBinder = result
            bindElapsedMs = SystemClock.elapsedRealtime()
        }
        return result
    }

    override fun onDestroy() {
        synchronized(sessionLock) { sessions.toList() }.forEach { it.cancel(notify = false) }
        synchronized(sessionLock) { tempFiles.values.forEach { runCatching { it.delete() } }; tempFiles.clear() }
        AuthorizationCallbackRegistry.clear()
        RecognitionApiControl.detach(this)
        scope.cancel()
        super.onDestroy()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // API v1 is bind-only. Never let an external startService call keep the
        // provider process alive or create a second control surface.
        stopSelf(startId)
        return START_NOT_STICKY
    }

    private val binder =
        object : IRecognitionService.Stub() {
            override fun getProtocolVersion(): Int = RecognitionApi.PROTOCOL_VERSION

            override fun getEngineStatus(): Int =
                OfflineTranscriber.engineStatus(applicationContext)

            override fun getAuthorizationStatus(clientPackage: String?): Int {
                val identity = authenticatedCaller(clientPackage) ?: return RecognitionApi.AUTHORIZATION_REQUIRED
                return if (authorizations.isAuthorized(identity)) {
                    RecognitionApi.AUTHORIZATION_GRANTED
                } else {
                    RecognitionApi.AUTHORIZATION_REQUIRED
                }
            }

            override fun createAuthorizationRequest(clientPackage: String?): PendingIntent {
                val identity = authenticatedCaller(clientPackage)
                    ?: throw SecurityException("Calling package does not match Binder UID")
                val pending = authorizations.createPending(identity)
                val intent =
                    Intent(this@RecognitionService, RecognitionAuthorizationActivity::class.java)
                        .addFlags(
                            Intent.FLAG_ACTIVITY_NEW_TASK or
                                Intent.FLAG_ACTIVITY_NO_HISTORY or
                                Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS,
                        )
                        .putExtra(RecognitionAuthorizationActivity.EXTRA_NONCE, pending.nonce)
                        .setIdentifier("govorun-recognition-auth:${pending.nonce}")
                return PendingIntent.getActivity(
                    this@RecognitionService,
                    0,
                    intent,
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_ONE_SHOT,
                )
            }

            override fun recognize(
                clientPackage: String?,
                sessionId: String?,
                pcmAudio: ParcelFileDescriptor?,
                sampleRateHz: Int,
                channelCount: Int,
                bitsPerSample: Int,
                callback: IRecognitionCallback?,
            ) = startOneShotRecognition(
                clientPackage, sessionId, pcmAudio, sampleRateHz, channelCount, bitsPerSample, callback, timed = false,
            )

            override fun recognizeTimed(
                clientPackage: String?,
                sessionId: String?,
                pcmAudio: ParcelFileDescriptor?,
                sampleRateHz: Int,
                channelCount: Int,
                bitsPerSample: Int,
                callback: IRecognitionCallback?,
            ) = startOneShotRecognition(
                clientPackage, sessionId, pcmAudio, sampleRateHz, channelCount, bitsPerSample, callback, timed = true,
            )

            override fun recognizeWithProgress(
                clientPackage: String?,
                sessionId: String?,
                pcmAudio: ParcelFileDescriptor?,
                sampleRateHz: Int,
                channelCount: Int,
                bitsPerSample: Int,
                callback: IRecognitionCallback?,
                progress: IRecognitionProgressCallback?,
            ) = startOneShotRecognition(
                clientPackage, sessionId, pcmAudio, sampleRateHz, channelCount, bitsPerSample, callback, timed = false,
                progress = progress,
            )

            override fun recognizeTimedWithProgress(
                clientPackage: String?,
                sessionId: String?,
                pcmAudio: ParcelFileDescriptor?,
                sampleRateHz: Int,
                channelCount: Int,
                bitsPerSample: Int,
                callback: IRecognitionCallback?,
                progress: IRecognitionProgressCallback?,
            ) = startOneShotRecognition(
                clientPackage, sessionId, pcmAudio, sampleRateHz, channelCount, bitsPerSample, callback, timed = true,
                progress = progress,
            )

            override fun cancel(clientPackage: String?, sessionId: String?) {
                val identity = authenticatedCaller(clientPackage) ?: return
                synchronized(sessionLock) {
                    sessions.firstOrNull {
                        it.uid == identity.uid &&
                            it.packageName == identity.packageName &&
                            it.sessionId == sessionId
                    }
                }?.cancel(notify = true)
            }

            override fun supportsContinuousRecognition(): Boolean = true
            override fun recognizeContinuous(
                clientPackage: String?,
                sessionId: String?,
                pcmStream: ParcelFileDescriptor?,
                sampleRateHz: Int,
                channelCount: Int,
                bitsPerSample: Int,
                callback: IContinuousRecognitionCallback?,
            ) = recognizeContinuousWithProfile(
                clientPackage, sessionId, pcmStream, sampleRateHz, channelCount, bitsPerSample,
                RecognitionApi.CONTINUOUS_PROFILE_DEFAULT, callback,
            )

            override fun recognizeContinuousWithProfile(
                clientPackage: String?,
                sessionId: String?,
                pcmStream: ParcelFileDescriptor?,
                sampleRateHz: Int,
                channelCount: Int,
                bitsPerSample: Int,
                profile: Int,
                callback: IContinuousRecognitionCallback?,
            ) = startContinuousRecognition(
                clientPackage, sessionId, pcmStream, sampleRateHz, channelCount, bitsPerSample, profile, callback,
            )

            override fun getCapabilities(): Int = RecognitionApi.CAPABILITIES

            override fun ping(): Int = 42

            override fun getServiceInfo(): Bundle {
                val info = Bundle()
                info.putInt("protocolVersion", RecognitionApi.PROTOCOL_VERSION)
                info.putString("appVersion", safeVersionName())
                info.putString(
                    RecognitionApi.EXTRA_MODEL_NAME,
                    if (GigaAmModel.isInstalled(this@RecognitionService)) "gigaam-v4" else "not-ready",
                )
                info.putString("modelQuantization", "int8-encoder")
                info.putBoolean(
                    RecognitionApi.EXTRA_MODEL_WARM,
                    OfflineTranscriber.engineStatus(applicationContext) == RecognitionApi.ENGINE_STATUS_READY,
                )
                info.putString("defaultLanguage", "ru")
                info.putStringArray("supportedLanguages", arrayOf("ru", "en"))
                info.putInt("maxPassSeconds", RecognitionApi.MAX_PASS_SECONDS)
                info.putInt("maxInMemoryAudioSeconds", RecognitionApi.IN_MEMORY_AUDIO_SECONDS)
                info.putLong("maxInferenceMillis", RecognitionApi.MAX_INFERENCE_MILLIS)
                info.putStringArray(
                    RecognitionApi.KEY_SUPPORTED_INTENT_ACTIONS,
                    arrayOf(
                        RecognitionApi.ACTION_OPEN_BENCHMARK,
                        RecognitionApi.ACTION_OPEN_CLIENT_ACCESS,
                        RecognitionApi.ACTION_OPEN_MODEL_SETTINGS,
                        RecognitionApi.ACTION_OPEN_DIAGNOSTICS,
                    ),
                )
                return info
            }

            override fun warmupModel(): Int {
                // No package argument: the caller is identified by its Binder UID.
                if (authorizedIdentityForCaller(null) == null) return RecognitionApi.ERROR_UNAUTHORIZED
                scope.launch {
                    try {
                        OfflineTranscriber.getInstance(applicationContext)
                    } catch (_: Throwable) {
                        // Warmup is best-effort; the error surfaces on the next recognition.
                    }
                }
                return 0
            }

            override fun runIpcPing(clientPackage: String?): Bundle {
                val identity = authenticatedCaller(clientPackage)
                if (identity == null || !authorizations.isAuthorized(identity)) {
                    return errorBundle(RecognitionApi.ERROR_UNAUTHORIZED)
                }
                val result = Bundle()
                result.putLong("bindWarmMs", bindElapsedMs)
                result.putLong("binderPingRttMs", measurePingRtt())
                return result
            }

            override fun runSelfBenchmark(clientPackage: String?, callback: IBenchmarkCallback?): Bundle {
                val identity = authenticatedCaller(clientPackage)
                if (identity == null || !authorizations.isAuthorized(identity)) {
                    return errorBundle(RecognitionApi.ERROR_UNAUTHORIZED)
                }
                if (callback == null) return errorBundle(RecognitionApi.ERROR_INVALID_AUDIO)
                if (!benchmarkRunning.compareAndSet(false, true)) {
                    return errorBundle(RecognitionApi.ERROR_BUSY)
                }
                val lease = RecognitionSessionCoordinator.process.acquireDiagnostic()
                if (lease == null) {
                    benchmarkRunning.set(false)
                    return errorBundle(RecognitionApi.ERROR_BUSY)
                }
                val sessionId = "bench-${SystemClock.elapsedRealtime()}"
                benchmarkSessionId = sessionId
                benchmarkCallback = callback
                benchmarkJob = scope.launch {
                    try {
                        ServiceBenchmark.run(
                            context = applicationContext,
                            sessionId = sessionId,
                            binder = boundBinder,
                            bindElapsedMs = bindElapsedMs,
                            callback = callback,
                        )
                    } finally {
                        RecognitionSessionCoordinator.process.release(lease)
                        benchmarkRunning.set(false)
                        benchmarkSessionId = null
                        benchmarkCallback = null
                        benchmarkJob = null
                    }
                }
                val accepted = Bundle()
                accepted.putString("sessionId", sessionId)
                accepted.putBoolean("accepted", true)
                return accepted
            }

            /** Cancels a running benchmark and reports ERROR_CANCELED through its callback. */
            private fun cancelBenchmarkInternal(sessionId: String) {
                if (benchmarkSessionId != sessionId || !benchmarkRunning.get()) return
                val callback = benchmarkCallback
                benchmarkJob?.cancel()
                benchmarkRunning.set(false)
                benchmarkSessionId = null
                benchmarkCallback = null
                benchmarkJob = null
                if (callback != null) {
                    val results = Bundle()
                    results.putString("status", "error")
                    results.putInt("errorCode", RecognitionApi.ERROR_CANCELED)
                    results.putString("errorMessage", "Бенчмарк отменён")
                    runCatching { callback.onBenchmarkComplete(sessionId, results) }
                }
            }

            override fun createAuthorizationRequestWithCallback(clientPackage: String?, callback: IAuthCallback?): PendingIntent {
                val identity = authenticatedCaller(clientPackage)
                    ?: throw SecurityException("Calling package does not match Binder UID")
                val pending = authorizations.createPending(identity)
                AuthorizationCallbackRegistry.register(pending.nonce, callback)
                val intent =
                    Intent(this@RecognitionService, RecognitionAuthorizationActivity::class.java)
                        .addFlags(
                            Intent.FLAG_ACTIVITY_NEW_TASK or
                                Intent.FLAG_ACTIVITY_NO_HISTORY or
                                Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS,
                        )
                        .putExtra(RecognitionAuthorizationActivity.EXTRA_NONCE, pending.nonce)
                        .setIdentifier("govorun-recognition-auth:${pending.nonce}")
                // The CLIENT launches this PendingIntent from its UI: starting the
                // dialog from Fluffy's background process would hit the Android 14+
                // background-activity-start restriction. The callback still fires
                // when the user answers.
                return PendingIntent.getActivity(
                    this@RecognitionService,
                    0,
                    intent,
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_ONE_SHOT,
                )
            }

            override fun recognizeAudio(
                clientPackage: String?,
                sessionId: String?,
                pcmAudio: ParcelFileDescriptor?,
                options: Bundle?,
                callback: IRecognitionCallback?,
            ) = startAudioWithOptions(
                clientPackage, sessionId, pcmAudio, options, callback, timed = false,
            )

            override fun recognizeAudioTimed(
                clientPackage: String?,
                sessionId: String?,
                pcmAudio: ParcelFileDescriptor?,
                options: Bundle?,
                callback: IRecognitionCallback?,
            ) = startAudioWithOptions(
                clientPackage, sessionId, pcmAudio, options, callback, timed = true,
            )

            override fun recognizeAudioWithProgress(
                clientPackage: String?,
                sessionId: String?,
                pcmAudio: ParcelFileDescriptor?,
                options: Bundle?,
                callback: IRecognitionCallback?,
                progress: IRecognitionProgressCallback?,
            ) = startAudioWithOptions(
                clientPackage, sessionId, pcmAudio, options, callback, timed = false, progress = progress,
            )

            override fun cancelBenchmark(clientPackage: String?, sessionId: String?) {
                val identity = authenticatedCaller(clientPackage) ?: return
                if (!authorizations.isAuthorized(identity)) return
                cancelBenchmarkInternal(sessionId.orEmpty())
            }
        }

    private fun startOneShotRecognition(
        clientPackage: String?,
        sessionId: String?,
        pcmAudio: ParcelFileDescriptor?,
        sampleRateHz: Int,
        channelCount: Int,
        bitsPerSample: Int,
        callback: IRecognitionCallback?,
        timed: Boolean,
        progress: IRecognitionProgressCallback? = null,
        extras: Bundle? = null,
    ) {
        val safeSessionId = sessionId.orEmpty()
        val safeCallback = callback ?: return pcmAudio?.closeQuietly() ?: Unit
        val identity = authenticatedCaller(clientPackage)
        val failure =
            if (identity == null || !authorizations.isAuthorized(identity)) {
                RecognitionApi.ERROR_UNAUTHORIZED to "Доступ не разрешён"
            } else {
                inputFailure(safeSessionId, pcmAudio, sampleRateHz, channelCount, bitsPerSample, "Некорректная аудиозапись")
            }
        if (failure != null) {
            pcmAudio?.closeQuietly()
            return safeCallback.error(safeSessionId, failure.first, failure.second)
        }
        identity!!; pcmAudio!!
        val session =
            ActiveSession(identity.uid, identity.packageName, safeSessionId, pcmAudio, safeCallback, timed, progress, extras)
        if (!registerExternal(session)) {
            pcmAudio.closeQuietly()
            safeCallback.error(safeSessionId, RecognitionApi.ERROR_BUSY, "Распознавание уже занято")
            return
        }
        session.start()
    }

    private fun startContinuousRecognition(
        clientPackage: String?,
        sessionId: String?,
        pcmStream: ParcelFileDescriptor?,
        sampleRateHz: Int,
        channelCount: Int,
        bitsPerSample: Int,
        profile: Int,
        callback: IContinuousRecognitionCallback?,
    ) {
        val safeSessionId = sessionId.orEmpty()
        val safeCallback = callback ?: return pcmStream?.closeQuietly() ?: Unit
        val identity = authenticatedCaller(clientPackage)
        val failure =
            if (identity == null || !authorizations.isAuthorized(identity)) {
                RecognitionApi.ERROR_UNAUTHORIZED to "Доступ не разрешён"
            } else {
                inputFailure(safeSessionId, pcmStream, sampleRateHz, channelCount, bitsPerSample, "Некорректный аудиопоток")
            }
        if (failure != null) {
            pcmStream?.closeQuietly()
            return safeCallback.error(safeSessionId, failure.first, failure.second)
        }
        identity!!; pcmStream!!
        val minimumSilenceSeconds =
            ContinuousRecognitionProfile.minimumSilenceSeconds(
                profile = profile,
                defaultSeconds = Prefs.getPauseLengthSeconds(this@RecognitionService),
            )
        val session =
            ContinuousSession(
                identity.uid, identity.packageName, safeSessionId, pcmStream, minimumSilenceSeconds, safeCallback,
                ContinuousRecognitionProfile.wordTimestampsRequested(profile),
                ContinuousRecognitionProfile.dictationSignalRequested(profile), ContinuousRecognitionProfile.isFile(profile),
                ContinuousRecognitionProfile.fileSpeechFilterRequested(profile),
            )
        if (!registerExternal(session)) {
            pcmStream.closeQuietly()
            safeCallback.error(safeSessionId, RecognitionApi.ERROR_BUSY, "Распознавание уже занято")
            return
        }
        session.start()
    }

    /**
     * recognizeAudio / recognizeAudioTimed: audio parameters and the mime type
     * arrive in a Bundle. Raw PCM is resampled/mixed to 16 kHz mono; compressed
     * mimes are decoded through MediaCodec. The converted PCM then runs the
     * ordinary one-shot path, so validation, limits and telemetry are shared.
     */
    private fun startAudioWithOptions(
        clientPackage: String?,
        sessionId: String?,
        pcmAudio: ParcelFileDescriptor?,
        options: Bundle?,
        callback: IRecognitionCallback?,
        timed: Boolean,
        progress: IRecognitionProgressCallback? = null,
    ) {
        val safeSessionId = sessionId.orEmpty()
        val safeCallback = callback ?: return pcmAudio?.closeQuietly() ?: Unit
        val identity = authenticatedCaller(clientPackage)
        if (identity == null || !authorizations.isAuthorized(identity)) {
            pcmAudio?.closeQuietly()
            return safeCallback.error(safeSessionId, RecognitionApi.ERROR_UNAUTHORIZED, "Доступ не разрешён")
        }
        if (pcmAudio == null) {
            return safeCallback.error(safeSessionId, RecognitionApi.ERROR_INVALID_AUDIO, "Некорректная аудиозапись")
        }
        scope.launch {
            try {
                val mimeType = options?.getString(RecognitionApi.OPTION_MIME_TYPE).orEmpty()
                val vadFilter = options?.getBoolean(RecognitionApi.OPTION_VAD_FILTER) == true
                // timestamps: true makes recognizeAudio behave like recognizeAudioTimed.
                val timedRequested = timed || options?.getBoolean(RecognitionApi.OPTION_TIMESTAMPS) == true
                // Language is validated against the build's supported list; the
                // bundled model recognizes Russian, so an unknown value keeps the default.
                val language = options?.getString(RecognitionApi.OPTION_LANGUAGE).orEmpty()
                val telemetry = Bundle()
                if (language.isNotEmpty()) telemetry.putString(RecognitionApi.EXTRA_LANGUAGE, language)
                var converted = if (mimeType.isEmpty() || mimeType == "audio/raw") {
                    val raw = readAudioBytes(pcmAudio)
                    val rate = options?.getInt(RecognitionApi.OPTION_SAMPLE_RATE_HZ) ?: RecognitionApi.SAMPLE_RATE_HZ
                    val channels = options?.getInt(RecognitionApi.OPTION_CHANNEL_COUNT) ?: RecognitionApi.CHANNEL_COUNT
                    val bits = options?.getInt(RecognitionApi.OPTION_BITS_PER_SAMPLE) ?: RecognitionApi.BITS_PER_SAMPLE
                    PcmResampler.convert(raw, rate, channels, bits)
                        ?: throw InvalidPcmException()
                } else {
                    val decodeStarted = SystemClock.elapsedRealtime()
                    CompressedAudioDecoder.decode(pcmAudio, mimeType)
                        .also { telemetry.putLong(RecognitionApi.EXTRA_DECODE_MS, SystemClock.elapsedRealtime() - decodeStarted) }
                }
                if (vadFilter) {
                    // Silero cuts silence/music out; only admitted passes reach the model.
                    // Word times (timed variant) then refer to the filtered audio.
                    val speechStarted = SystemClock.elapsedRealtime()
                    converted = filterSpeech(converted)
                    telemetry.putLong(
                        RecognitionApi.EXTRA_VAD_SPEECH_MS,
                        converted.size * 1_000L / (RecognitionApi.SAMPLE_RATE_HZ * 2),
                    )
                    telemetry.putLong("vadFilterMs", SystemClock.elapsedRealtime() - speechStarted)
                }
                val file = File.createTempFile("govorun-audio-", ".pcm", cacheDir)
                try {
                    java.io.FileOutputStream(file).use { it.write(converted) }
                    synchronized(sessionLock) { tempFiles[safeSessionId] = file }
                    ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                        startOneShotRecognition(
                            clientPackage, safeSessionId, pfd,
                            RecognitionApi.SAMPLE_RATE_HZ, RecognitionApi.CHANNEL_COUNT,
                            RecognitionApi.BITS_PER_SAMPLE, safeCallback, timed = timedRequested,
                            progress = progress, extras = telemetry,
                        )
                    }
                    // If no session was registered (busy/duplicate), nothing will end to clean up.
                    synchronized(sessionLock) {
                        if (sessions.none { it.sessionId == safeSessionId }) {
                            tempFiles.remove(safeSessionId)?.delete()
                        }
                    }
                } catch (error: Throwable) {
                    synchronized(sessionLock) { tempFiles.remove(safeSessionId)?.delete() }
                    throw error
                }
            } catch (_: InvalidPcmException) {
                safeCallback.error(safeSessionId, RecognitionApi.ERROR_INVALID_AUDIO, "Некорректная аудиозапись")
            } catch (error: UnsupportedFormatException) {
                safeCallback.error(
                    safeSessionId, RecognitionApi.ERROR_UNSUPPORTED_FORMAT,
                    error.message ?: "Не удалось декодировать аудио",
                )
            } catch (_: PcmLimitException) {
                safeCallback.error(safeSessionId, RecognitionApi.ERROR_LIMIT_EXCEEDED, "Файл не удалось обработать безопасно")
            } catch (_: Throwable) {
                safeCallback.error(safeSessionId, RecognitionApi.ERROR_RECOGNITION_FAILED, "Не удалось распознать речь")
            } finally {
                pcmAudio.closeQuietly()
            }
        }
    }

    /** Reads raw audio bytes with a generous cap; conversion then bounds the model input. */
    private fun readAudioBytes(descriptor: ParcelFileDescriptor): ByteArray {
        val cap = RecognitionApi.IN_MEMORY_AUDIO_BYTES * 4
        if (descriptor.statSize > cap) throw PcmLimitException()
        return ParcelFileDescriptor.AutoCloseInputStream(descriptor).use { input ->
            val output = java.io.ByteArrayOutputStream()
            val buffer = ByteArray(16 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                output.write(buffer, 0, read)
                if (output.size() > cap) throw PcmLimitException()
            }
            output.toByteArray()
        }
    }

    /**
     * vadFilter: Silero cuts the PCM into passes and only the ones it hears speech
     * in are kept; the concatenation goes to the model. Returns the filtered PCM,
     * or the input unchanged if the detector cannot start.
     */
    private suspend fun filterSpeech(pcm: ByteArray): ByteArray {
        val kept = java.io.ByteArrayOutputStream()
        FileSpeechPasses.read(
            java.io.ByteArrayInputStream(pcm),
            create = { FileSpeechDetector.create(applicationContext) },
            emit = { pass, _ -> kept.write(pass) },
        )
        return kept.toByteArray()
    }

    private fun errorBundle(code: Int): Bundle {
        val bundle = Bundle()
        bundle.putInt("errorCode", code)
        bundle.putBoolean("accepted", false)
        return bundle
    }

    /** Average binder round-trip over 20 ping calls through the real proxy. */
    private fun measurePingRtt(): Long {
        val binder = boundBinder ?: return 0L
        val proxy = com.govorun.api.v1.IRecognitionService.Stub.asInterface(binder)
        val pings = LongArray(20)
        for (i in pings.indices) {
            val start = SystemClock.elapsedRealtime()
            proxy.ping()
            pings[i] = SystemClock.elapsedRealtime() - start
        }
        return pings.average().toLong()
    }

    private fun safeVersionName(): String =
        runCatching { BuildConfig.VERSION_NAME }.getOrElse { "unknown" }

    /** The first reason the input cannot start a session (code and message), or null. */
    private fun inputFailure(
        sessionId: String,
        descriptor: ParcelFileDescriptor?,
        sampleRateHz: Int,
        channelCount: Int,
        bitsPerSample: Int,
        invalidMessage: String,
    ): Pair<Int, String>? =
        when {
            sessionId.isBlank() || descriptor == null -> RecognitionApi.ERROR_INVALID_AUDIO to invalidMessage
            else -> PcmAudioValidator.metadataError(sampleRateHz, channelCount, bitsPerSample)?.let { it to "Поддерживается PCM 16 кГц, mono, 16 bit" }
                ?: if (GigaAmModel.isInstalled(this)) null else RecognitionApi.ERROR_MODEL_UNAVAILABLE to "Модель ещё не готова"
        }

    private fun registerExternal(session: RecognitionProviderSession): Boolean =
        synchronized(sessionLock) {
            if (sessions.any { it.uid == session.uid && it.sessionId == session.sessionId }) return@synchronized false
            val lease =
                RecognitionSessionCoordinator.process.acquireExternal(session.uid, session.onPrimaryChange, session::preempt)
                    ?: return@synchronized false
            session.attach(lease)
            sessions += session
            true
        }

    private fun authenticatedCaller(clientPackage: String?): CallerIdentity? =
        clientPackage?.let { identities.resolve(Binder.getCallingUid(), it) }

    /** Any package of the calling UID that holds a valid authorization, or null. */
    private fun authorizedIdentityForCaller(clientPackage: String?): CallerIdentity? {
        val uid = Binder.getCallingUid()
        val packages = packageManager.getPackagesForUid(uid) ?: return null
        for (pkg in packages) {
            val identity = identities.resolveInstalled(pkg) ?: continue
            if (identity.uid == uid && authorizations.isAuthorized(identity)) return identity
        }
        return null
    }

    private inner class ActiveSession(
        override val uid: Int,
        override val packageName: String,
        override val sessionId: String,
        private val descriptor: ParcelFileDescriptor,
        private val callback: IRecognitionCallback,
        private val timed: Boolean = false,
        private val progress: IRecognitionProgressCallback? = null,
        /** Extra telemetry (decodeMs, vadSpeechMs, language) from recognizeAudio. */
        private val sessionExtras: Bundle? = null,
    ) : RecognitionProviderSession {
        override var recognitionLease: RecognitionSessionArbiter.Lease? = null
        private val terminal = AtomicBoolean(false)
        private val deathRecipient = IBinder.DeathRecipient { cancel(notify = false) }
        private var job: Job? = null
        @Volatile private var queueStartMs = 0L
        @Volatile private var runStartMs = 0L
        @Volatile private var inferenceMs = 0L
        @Volatile private var modelWarmAtStart = false

        fun start() {
            if (terminal.get()) return
            queueStartMs = SystemClock.elapsedRealtime()
            modelWarmAtStart =
                OfflineTranscriber.engineStatus(applicationContext) == RecognitionApi.ENGINE_STATUS_READY
            val work =
                scope.launch(start = CoroutineStart.LAZY) {
                    try {
                        val runner = OneShotRecognitionRunner(
                            this@RecognitionService, descriptor,
                            onProgress = ::reportProgress, onPartial = ::reportPartial,
                        )
                        runStartMs = SystemClock.elapsedRealtime()
                        val transcript = runner.runTimed(timed)
                        inferenceMs = SystemClock.elapsedRealtime() - runStartMs
                        if (transcript.text.isBlank()) {
                            finishError(RecognitionApi.ERROR_NO_SPEECH, "Речь не распознана")
                        } else {
                            finishResult(transcript)
                        }
                    } catch (_: PcmLimitException) {
                        finishError(RecognitionApi.ERROR_LIMIT_EXCEEDED, "Файл не удалось обработать безопасно")
                    } catch (_: LongFormResultLimitException) {
                        finishError(
                            RecognitionApi.ERROR_LIMIT_EXCEEDED,
                            "Итоговый текст слишком велик; используйте потоковый callback",
                        )
                    } catch (_: InvalidPcmException) {
                        finishError(RecognitionApi.ERROR_INVALID_AUDIO, "Некорректная аудиозапись")
                    } catch (_: CancellationException) {
                        finishError(RecognitionApi.ERROR_CANCELED, "Запрос отменён")
                    } catch (_: Throwable) {
                        finishError(RecognitionApi.ERROR_RECOGNITION_FAILED, "Не удалось распознать речь")
                    }
                }
            job = work
            work.invokeOnCompletion { cleanup() }
            runCatching { callback.asBinder().linkToDeath(deathRecipient, 0) }
                .onFailure {
                    finishError(RecognitionApi.ERROR_CANCELED, "Запрос отменён")
                    work.cancel()
                    return
                }
            work.start()
        }

        override fun cancel(notify: Boolean) {
            job?.cancel()
            descriptor.closeQuietly()
            if (notify) finishError(RecognitionApi.ERROR_CANCELED, "Запрос отменён") else finishSilently()
        }

        override fun cancelWithError(code: Int, message: String) {
            finishError(code, message)
            descriptor.closeQuietly()
            job?.cancel()
        }

        /** Best-effort feeding progress; a dead callback must not fail the recognition. */
        private fun reportProgress(processedMs: Long) {
            val listener = progress ?: return
            val totalMs = descriptor.statSize * 1_000L / RecognitionApi.SAMPLE_RATE_HZ / 2
            val clamped = processedMs.coerceAtMost(totalMs)
            runCatching { listener.onProgress(sessionId, clamped, totalMs) }
            val totalBytes = descriptor.statSize
            if (totalBytes >= 0) {
                runCatching {
                    listener.onProgressBytes(
                        sessionId,
                        clamped * RecognitionApi.SAMPLE_RATE_HZ / 1_000L * 2,
                        totalBytes,
                    )
                }
            }
        }

        /** Best-effort interim hypothesis; clients that do not implement it simply never see it. */
        private fun reportPartial(text: String) {
            runCatching { callback.onPartialResult(sessionId, text, false) }
        }

        private fun finishResult(transcript: TimedTranscript) {
            if (!terminal.compareAndSet(false, true)) return
            releaseActiveSlot()
            if (timed) {
                runCatching {
                    callback.onFinalResultTimed(
                        sessionId,
                        transcript.text,
                        LongArray(transcript.words.size) { transcript.words[it].startMs },
                        LongArray(transcript.words.size) { transcript.words[it].endMs },
                        Array(transcript.words.size) { transcript.words[it].text },
                    )
                }
            } else {
                runCatching { callback.onFinalResult(sessionId, transcript.text) }
            }
            runCatching { callback.onCompleted(sessionId, transcript.text, telemetry()) }
        }

        private fun telemetry(): Bundle {
            val extras = Bundle()
            sessionExtras?.let { extras.putAll(it) }
            val size = descriptor.statSize
            if (size >= 0) {
                extras.putLong(RecognitionApi.EXTRA_AUDIO_MS, size * 1_000L / (RecognitionApi.SAMPLE_RATE_HZ * 2))
            }
            extras.putLong(RecognitionApi.EXTRA_INFERENCE_MS, inferenceMs)
            extras.putLong(RecognitionApi.EXTRA_QUEUE_WAIT_MS, (runStartMs - queueStartMs).coerceAtLeast(0L))
            extras.putBoolean(RecognitionApi.EXTRA_MODEL_WARM, modelWarmAtStart)
            return extras
        }

        private fun releaseActiveSlot() {
            synchronized(sessionLock) { sessions.remove(this) }
            RecognitionSessionCoordinator.process.release(recognitionLease)
            recognitionLease = null
        }

        private fun finishError(code: Int, message: String) {
            if (!terminal.compareAndSet(false, true)) return
            releaseActiveSlot()
            runCatching { callback.onError(sessionId, code, message) }
        }

        private fun finishSilently() {
            if (!terminal.compareAndSet(false, true)) return
            releaseActiveSlot()
        }

            private fun cleanup() {
                descriptor.closeQuietly()
                runCatching { callback.asBinder().unlinkToDeath(deathRecipient, 0) }
                releaseActiveSlot()
                onSessionEnded(this)
            }
        }

        private inner class ContinuousSession(
        override val uid: Int,
        override val packageName: String,
        override val sessionId: String,
        private val descriptor: ParcelFileDescriptor,
        private val minimumSilenceSeconds: Float,
        private val callback: IContinuousRecognitionCallback,
        private val wordTimestamps: Boolean = false,
        dictationSignal: Boolean = false, private val prepared: Boolean = false,
        private val fileSpeechFilter: Boolean = false,
    ) : RecognitionProviderSession {
        override var recognitionLease: RecognitionSessionArbiter.Lease? = null
        private val terminal = AtomicBoolean(false)
        private val deathRecipient = IBinder.DeathRecipient { cancel(notify = false) }
        private var job: Job? = null
        private val hold =
            if (dictationSignal) {
                DictationHold({ active, at -> runCatching { callback.onPrimaryDictation(sessionId, active, at) } })
            } else {
                null
            }
        /** The stitched text of every finalized segment, reported via onCompleted. */
        private val stitched = StringBuilder()
        @Volatile private var pipelineMs = 0L
        // A recording waits between phrases while the bird dictates and goes on from there (stopping it made an hour-long
        // file start anew after every dictation, 29 Oct 2026); a live stream that did not ask to ride it out is stopped.
        private val recordingWait = DictationHold({ _, _ -> })
        @Volatile private var pipeline: ContinuousRecognitionPipeline? = null
        override val onPrimaryChange: () -> Unit = {
            hold?.sync()
            recordingWait.sync()
            if (hold == null && pipeline?.isRecording != true && RecognitionSessionCoordinator.process.primaryActive()) preempt()
        }

        fun start() {
            if (terminal.get()) return
            val work =
                scope.launch(start = CoroutineStart.LAZY) {
                    try {
                        val pipelineStarted = SystemClock.elapsedRealtime()
                        ContinuousRecognitionPipeline(
                            context = this@RecognitionService,
                            descriptor = descriptor,
                            minimumSilenceSeconds = minimumSilenceSeconds,
                            onReady = { runCatching { callback.onReady(sessionId) } },
                            onSpeechState = { active -> runCatching { callback.onSpeechStateChanged(sessionId, active) } },
                            onResult = { sequence, text ->
                                stitched.append(text)
                                runCatching { callback.onFinalResult(sessionId, sequence, text) }
                                // The offline engine emits no per-token draft, so the growing
                                // transcript of finalized segments is the interim hypothesis.
                                runCatching {
                                    callback.onPartialResult(sessionId, sequence, stitched.toString(), false)
                                }
                            },
                            onTimedResult = if (wordTimestamps) ::deliverTimed else null,
                            hold = hold,
                            yieldToDictation = recordingWait, prepared = prepared,
                            fileSpeechFilter = fileSpeechFilter,
                        ).also { pipeline = it }.run()
                        pipelineMs = SystemClock.elapsedRealtime() - pipelineStarted
                        finishStopped()
                    } catch (_: CancellationException) {
                        finishError(RecognitionApi.ERROR_CANCELED, "Запрос отменён")
                    } catch (_: Throwable) {
                        finishError(RecognitionApi.ERROR_RECOGNITION_FAILED, "Не удалось распознать речь")
                    }
                }
            job = work
            work.invokeOnCompletion { cleanup() }
            runCatching { callback.asBinder().linkToDeath(deathRecipient, 0) }
                .onFailure {
                    finishSilently()
                    work.cancel()
                    return
                }
            work.start()
        }

        private fun deliverTimed(
            sequence: Long,
            text: String,
            words: List<TimedWord>,
        ) {
            runCatching {
                callback.onFinalResultTimed(
                    sessionId,
                    sequence,
                    text,
                    LongArray(words.size) { words[it].startMs },
                    LongArray(words.size) { words[it].endMs },
                    Array(words.size) { words[it].text },
                )
            }
        }

        override fun cancel(notify: Boolean) {
            descriptor.closeQuietly()
            job?.cancel()
            if (notify) finishError(RecognitionApi.ERROR_CANCELED, "Запрос отменён") else finishSilently()
        }

        override fun cancelWithError(code: Int, message: String) {
            finishError(code, message)
            descriptor.closeQuietly()
            job?.cancel()
        }

        private fun finishStopped() {
            if (!terminal.compareAndSet(false, true)) return
            releaseActiveSlot()
            runCatching { callback.onStopped(sessionId) }
            runCatching {
                val extras = Bundle()
                val size = descriptor.statSize
                if (size >= 0) {
                    extras.putLong(RecognitionApi.EXTRA_AUDIO_MS, size * 1_000L / (RecognitionApi.SAMPLE_RATE_HZ * 2))
                }
                extras.putLong(RecognitionApi.EXTRA_INFERENCE_MS, pipelineMs)
                extras.putBoolean(
                    RecognitionApi.EXTRA_MODEL_WARM,
                    OfflineTranscriber.engineStatus(applicationContext) == RecognitionApi.ENGINE_STATUS_READY,
                )
                callback.onCompleted(sessionId, stitched.toString(), extras)
            }
        }

        private fun finishError(code: Int, message: String) {
            if (!terminal.compareAndSet(false, true)) return
            releaseActiveSlot()
            runCatching { callback.onError(sessionId, code, message) }
        }

        private fun finishSilently() {
            if (!terminal.compareAndSet(false, true)) return
            releaseActiveSlot()
        }

        private fun releaseActiveSlot() {
            synchronized(sessionLock) { sessions.remove(this) }
            RecognitionSessionCoordinator.process.release(recognitionLease)
            recognitionLease = null
        }

        private fun cleanup() {
            descriptor.closeQuietly()
            runCatching { callback.asBinder().unlinkToDeath(deathRecipient, 0) }
            releaseActiveSlot()
            onSessionEnded(this)
        }
    }

    internal fun cancelPackage(packageName: String) {
        synchronized(sessionLock) { sessions.filter { it.packageName == packageName } }
            .forEach { it.cancel(notify = true) }
    }

    /** Deletes the temp PCM file of a session that has ended (one-shot or continuous). */
    private fun onSessionEnded(session: RecognitionProviderSession) {
        synchronized(sessionLock) {
            tempFiles.remove(session.sessionId)?.delete()
        }
    }

}
