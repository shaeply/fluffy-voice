package app.fluffy.voice.api

object RecognitionApi {
    const val SERVICE_ACTION = "com.govorun.api.RECOGNITION_SERVICE"
    // 1: the original surface. 2: adds getEngineStatus and the *WithProgress
    // one-shot methods. 3: adds the diagnostic surface (getServiceInfo, warmupModel,
    // runIpcPing, runSelfBenchmark), auth callbacks, recognizeAudio with a
    // Bundle, byte progress and onCompleted telemetry. Methods of earlier
    // versions are unchanged; clients check getProtocolVersion() before new calls.
    const val PROTOCOL_VERSION = 3

    const val AUTHORIZATION_REQUIRED = 0
    const val AUTHORIZATION_GRANTED = 1

    const val CONTINUOUS_PROFILE_DEFAULT = 0
    const val CONTINUOUS_PROFILE_TASK_FLOW = 1
    // A complete recording: quiet boundaries split passes, without treating VAD misses as silence.
    const val CONTINUOUS_PROFILE_FILE = 2
    const val CAPABILITY_FILE_AUDIO_COVERAGE = 1 shl 6
    // Optional whole-block speech filtering for sparse files; full coverage remains the default.
    const val CAPABILITY_FILE_SPEECH_FILTER = 1 shl 7
    /** getEngineStatus() distinguishes a missing model from a still-cold engine. */
    const val CAPABILITY_ENGINE_STATUS = 1 shl 8
    /** recognizeWithProgress / recognizeTimedWithProgress report audio fed to the engine. */
    const val CAPABILITY_RECOGNITION_PROGRESS = 1 shl 9
    const val CAPABILITY_CONTINUOUS_PROFILES = 1
    const val CAPABILITY_PRIMARY_APP_PREEMPTION = 1 shl 1
    const val CAPABILITY_LONG_FORM_FILES = 1 shl 2
    const val CAPABILITY_WORD_TIMESTAMPS = 1 shl 3
    // Several external sessions may be open at once and share the engine phrase by phrase:
    // live streams first, then files (PhraseQueue). Without it a second session gets ERROR_BUSY.
    const val CAPABILITY_SHARED_ENGINE = 1 shl 4
    // A stream that opts in is told when Fluffy's own dictation starts and ends instead of being preempted.
    const val CAPABILITY_DICTATION_SIGNAL = 1 shl 5

    // --- Protocol 3 additions (all additive: new methods, new callbacks, new bits) ---

    /** getServiceInfo() returns a diagnostic Bundle describing this build and its limits. */
    const val CAPABILITY_SERVICE_INFO = 1 shl 10
    /** runIpcPing / runSelfBenchmark expose the real speed and the IPC surface. */
    const val CAPABILITY_NATIVE_BENCHMARK = 1 shl 11
    /** warmupModel() loads the model ahead of the first recognition. */
    const val CAPABILITY_WARMUP = 1 shl 12
    /** createAuthorizationRequestWithCallback(pkg, callback) delivers the grant/deny outcome directly. */
    const val CAPABILITY_AUTH_CALLBACK = 1 shl 13
    /** recognizeAudio / recognizeAudioTimed take audio parameters and a mimeType in a Bundle. */
    const val CAPABILITY_AUDIO_OPTIONS = 1 shl 14
    /** onPartialResult delivers interim hypotheses for long-form files and live streams. */
    const val CAPABILITY_PARTIAL_RESULTS = 1 shl 15

    const val CAPABILITIES =
        CAPABILITY_CONTINUOUS_PROFILES or
            CAPABILITY_PRIMARY_APP_PREEMPTION or
            CAPABILITY_LONG_FORM_FILES or
            CAPABILITY_WORD_TIMESTAMPS or
            CAPABILITY_SHARED_ENGINE or
            CAPABILITY_DICTATION_SIGNAL or CAPABILITY_FILE_AUDIO_COVERAGE or CAPABILITY_FILE_SPEECH_FILTER or
            CAPABILITY_ENGINE_STATUS or CAPABILITY_RECOGNITION_PROGRESS or
            CAPABILITY_SERVICE_INFO or CAPABILITY_NATIVE_BENCHMARK or CAPABILITY_WARMUP or
            CAPABILITY_AUTH_CALLBACK or CAPABILITY_AUDIO_OPTIONS or CAPABILITY_PARTIAL_RESULTS
    // Values of getEngineStatus(). The model files are bundled, so UNAVAILABLE
    // means the first-launch extraction has not finished (or failed) yet.
    const val ENGINE_STATUS_UNAVAILABLE = 0
    const val ENGINE_STATUS_LOADING = 1
    const val ENGINE_STATUS_READY = 2
    // OR-ed into the profile of recognizeContinuousWithProfile to receive onFinalResultTimed.
    const val CONTINUOUS_FLAG_WORD_TIMESTAMPS = 1 shl 16
    const val CONTINUOUS_FLAG_DICTATION_SIGNAL = 1 shl 17
    const val CONTINUOUS_FLAG_FILE_SPEECH_FILTER = 1 shl 18
    const val CONTINUOUS_PROFILE_MASK = 0xFFFF
    // Keeps a one-shot timed result (three parallel arrays) below the Binder transaction cap.
    const val MAX_TIMED_RESULT_WORDS = 10_000
    const val TASK_FLOW_MIN_SILENCE_SECONDS = 0.5f

    const val ERROR_UNAUTHORIZED = 1
    const val ERROR_BUSY = 2
    const val ERROR_MODEL_UNAVAILABLE = 3
    const val ERROR_INVALID_AUDIO = 4
    const val ERROR_RECOGNITION_FAILED = 5
    const val ERROR_UNSUPPORTED_VERSION = 6
    const val ERROR_CANCELED = 7
    const val ERROR_LIMIT_EXCEEDED = 8
    const val ERROR_PREEMPTED = 9
    /** The audio contained no recognizable speech; distinct from a failed recognition. */
    const val ERROR_NO_SPEECH = 10
    /** The requested compressed format could not be decoded (codec missing or corrupt input). */
    const val ERROR_UNSUPPORTED_FORMAT = 11

    const val SAMPLE_RATE_HZ = 16_000
    const val CHANNEL_COUNT = 1
    const val BITS_PER_SAMPLE = 16
    // The longest audio decoded in one model pass. ONNX Runtime keeps the peak working memory of
    // its largest pass for the life of the process: one 110 s request grew the native heap from
    // 0.62 to 1.14 GB (emulator, 20 Oct 2026). Equal to the VAD segment cap, so every client
    // request, however long, stays within the memory of ordinary dictation.
    const val MAX_PASS_SECONDS = 30
    // An implementation threshold, not a public duration limit. Larger finite
    // files transparently use the segmenting long-form pipeline.
    const val IN_MEMORY_AUDIO_SECONDS = MAX_PASS_SECONDS
    const val IN_MEMORY_AUDIO_BYTES =
        SAMPLE_RATE_HZ * CHANNEL_COUNT * (BITS_PER_SAMPLE / 8) * IN_MEMORY_AUDIO_SECONDS
    // Keeps the final oneway Binder callback safely below its transaction cap.
    const val MAX_FINAL_RESULT_CHARS = 400_000
    const val MAX_INFERENCE_MILLIS = 45_000L
    const val SCOPE_LOCAL_RECOGNITION = 1
    // The volume key on the lock screen: Fluffy, the only app with accessibility, hands a held volume-down to the one app the
    // person allowed it, which records while it is held. Granted only in Fluffy, never with recognition.
    const val SCOPE_VOLUME_KEY = 1 shl 2
    /** The activity an app offers for the lock-screen volume key; it must require [volumeKeyPermission]. */
    const val VOLUME_KEY_RECORD_ACTION = "com.govorun.api.VOLUME_KEY_RECORD"
    const val VOLUME_KEY_START = "start"
    const val VOLUME_KEY_STOP = "stop"
    const val EXTRA_VOLUME_KEY_EVENT = "com.govorun.api.extra.VOLUME_KEY_EVENT"

    // --- recognizeAudio options Bundle keys ---
    const val OPTION_SAMPLE_RATE_HZ = "sampleRateHz"
    const val OPTION_CHANNEL_COUNT = "channelCount"
    const val OPTION_BITS_PER_SAMPLE = "bitsPerSample"
    const val OPTION_MIME_TYPE = "mimeType"
    const val OPTION_VAD_FILTER = "vadFilter"
    const val OPTION_TIMESTAMPS = "timestamps"
    /** Requested language ("ru", "en", "auto"); validated against getServiceInfo(). */
    const val OPTION_LANGUAGE = "language"

    // --- Telemetry extras (onCompleted and benchmark results) ---
    const val EXTRA_AUDIO_MS = "audioMs"
    const val EXTRA_INFERENCE_MS = "inferenceMs"
    const val EXTRA_QUEUE_WAIT_MS = "queueWaitMs"
    const val EXTRA_MODEL_WARM = "modelWarm"
    const val EXTRA_LANGUAGE = "language"
    const val EXTRA_BACKEND = "backend"
    const val EXTRA_MODEL_NAME = "modelName"
    const val EXTRA_SPEED = "speedMultiplier"
    const val EXTRA_RTF = "rtf"
    /** recognizeAudio: time spent decoding a compressed container (0 for raw PCM). */
    const val EXTRA_DECODE_MS = "decodeMs"
    /** recognizeAudio with vadFilter: speech duration that reached the model. */
    const val EXTRA_VAD_SPEECH_MS = "vadSpeechMs"

    // --- Deep links into Fluffy screens ---
    const val ACTION_OPEN_BENCHMARK = "com.govorun.action.OPEN_BENCHMARK"
    const val ACTION_OPEN_CLIENT_ACCESS = "com.govorun.action.OPEN_CLIENT_ACCESS"
    const val ACTION_OPEN_MODEL_SETTINGS = "com.govorun.action.OPEN_MODEL_SETTINGS"
    const val ACTION_OPEN_DIAGNOSTICS = "com.govorun.action.OPEN_DIAGNOSTICS"
    const val EXTRA_AUTO_START = "autoStart"
    const val EXTRA_CALLER_PACKAGE = "callerPackage"
    const val EXTRA_PACKAGE_NAME = "packageName"
    /** setResult extra of OPEN_BENCHMARK: the raw numbers, for plugins that persist them. */
    const val EXTRA_BENCHMARK_RESULTS = "benchmarkResults"
    /** getServiceInfo() key: the list of deep-link actions this build answers. */
    const val KEY_SUPPORTED_INTENT_ACTIONS = "supportedIntentActions"

    /** Fluffy's own signature permission: only Fluffy can open an app's volume-key activity. */
    fun volumeKeyPermission(packageName: String) = "$packageName.permission.VOLUME_KEY"
}
