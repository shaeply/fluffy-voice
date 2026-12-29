package com.govorun.api.v1;

import android.app.PendingIntent;
import android.os.Bundle;
import android.os.ParcelFileDescriptor;
import com.govorun.api.v1.IAuthCallback;
import com.govorun.api.v1.IBenchmarkCallback;
import com.govorun.api.v1.IContinuousRecognitionCallback;
import com.govorun.api.v1.IRecognitionCallback;
import com.govorun.api.v1.IRecognitionProgressCallback;

interface IRecognitionService {
    /**
     * Protocol version 3: v1 surface (methods 1-9), v2 additions (10-12) and
     * v3 additions (13+). Transaction codes follow declaration order, so the
     * v1 methods keep their original codes: v1 clients remain compatible.
     */
    int getProtocolVersion();

    int getAuthorizationStatus(String clientPackage);
    PendingIntent createAuthorizationRequest(String clientPackage);
    void recognize(
        String clientPackage,
        String sessionId,
        in ParcelFileDescriptor pcmAudio,
        int sampleRateHz,
        int channelCount,
        int bitsPerSample,
        IRecognitionCallback callback
    );
    void cancel(String clientPackage, String sessionId);
    boolean supportsContinuousRecognition();
    void recognizeContinuous(
        String clientPackage,
        String sessionId,
        in ParcelFileDescriptor pcmStream,
        int sampleRateHz,
        int channelCount,
        int bitsPerSample,
        IContinuousRecognitionCallback callback
    );
    void recognizeContinuousWithProfile(
        String clientPackage,
        String sessionId,
        in ParcelFileDescriptor pcmStream,
        int sampleRateHz,
        int channelCount,
        int bitsPerSample,
        int profile,
        IContinuousRecognitionCallback callback
    );
    int getCapabilities();

    /** Result of recognizeTimed: text and word times in milliseconds from the start of the audio. */
    void recognizeTimed(
        String clientPackage,
        String sessionId,
        in ParcelFileDescriptor pcmAudio,
        int sampleRateHz,
        int channelCount,
        int bitsPerSample,
        IRecognitionCallback callback
    );

    /**
     * Protocol version 2 additions: getEngineStatus and the *WithProgress
     * one-shot methods. Everything from version 1 is unchanged; these methods
     * are appended after the v1 surface so v1 transaction codes stay intact.
     */
    int getEngineStatus();

    /**
     * Like recognize, with optional progress reports through
     * IRecognitionProgressCallback. Requires CAPABILITY_RECOGNITION_PROGRESS.
     */
    void recognizeWithProgress(
        String clientPackage,
        String sessionId,
        in ParcelFileDescriptor pcmAudio,
        int sampleRateHz,
        int channelCount,
        int bitsPerSample,
        IRecognitionCallback callback,
        IRecognitionProgressCallback progress
    );

    /**
     * Like recognizeTimed, with optional progress reports through
     * IRecognitionProgressCallback. Requires CAPABILITY_RECOGNITION_PROGRESS.
     */
    void recognizeTimedWithProgress(
        String clientPackage,
        String sessionId,
        in ParcelFileDescriptor pcmAudio,
        int sampleRateHz,
        int channelCount,
        int bitsPerSample,
        IRecognitionCallback callback,
        IRecognitionProgressCallback progress
    );

    /**
     * Diagnostic bundle: app/protocol versions, the active model (name,
     * quantization, whether it is resident in RAM), supported and default
     * language, audio limits, and which optional surfaces this build exposes
     * (native benchmark UI, deep links). Requires CAPABILITY_SERVICE_INFO.
     */
    Bundle getServiceInfo();

    /**
     * Loads the model ahead of the first recognition so a later call starts
     * warm. Returns 0 on success (or when already loaded); ERROR_MODEL_UNAVAILABLE
     * if the model files are not ready, ERROR_BUSY while a recognition is running.
     * Asynchronous: the load happens in the background, the call itself returns
     * immediately. Requires CAPABILITY_WARMUP.
     */
    int warmupModel();

    /**
     * Measures the service-side IPC surface: warm bind latency and binder ping
     * RTT over 20 iterations. Returns synchronously (a few milliseconds).
     * Requires CAPABILITY_NATIVE_BENCHMARK.
     */
    Bundle runIpcPing(String clientPackage);

    /**
     * Runs the full self-benchmark (model load, inference on the bundled
     * benchmark fixtures) and reports stage progress plus a results Bundle.
     * The returned Bundle is the immediate acceptance response (sessionId and
     * accepted); the measurements arrive later in IBenchmarkCallback.
     * Only authorized callers are accepted; a second call while one is running
     * gets ERROR_BUSY. Requires CAPABILITY_NATIVE_BENCHMARK.
     */
    Bundle runSelfBenchmark(String clientPackage, IBenchmarkCallback callback);

    /**
     * Like createAuthorizationRequest, but also delivers the grant/deny outcome
     * through the callback once the dialog closes, so the client can resume
     * without a second user tap. The returned PendingIntent is launched by the
     * CLIENT from its UI (background-activity-start safe); Govorun opens the
     * dialog on that launch. Requires CAPABILITY_AUTH_CALLBACK.
     * (AIDL does not support method overloading, so this variant has a distinct
     * name rather than sharing createAuthorizationRequest.)
     */
    PendingIntent createAuthorizationRequestWithCallback(String clientPackage, IAuthCallback callback);

    /**
     * recognize with an options Bundle instead of fixed audio parameters.
     * Keys: sampleRateHz, channelCount, bitsPerSample (PCM metadata),
     * mimeType ("audio/raw" or absent for PCM; compressed mimes are decoded
     * by Govorun), vadFilter (bool), timestamps (bool), language (string).
     * Requires CAPABILITY_AUDIO_OPTIONS.
     */
    void recognizeAudio(
        String clientPackage,
        String sessionId,
        in ParcelFileDescriptor pcmAudio,
        in Bundle options,
        IRecognitionCallback callback
    );

    /** Timed variant of recognizeAudio. Requires CAPABILITY_AUDIO_OPTIONS. */
    void recognizeAudioTimed(
        String clientPackage,
        String sessionId,
        in ParcelFileDescriptor pcmAudio,
        in Bundle options,
        IRecognitionCallback callback
    );

    /** recognizeAudio with progress reports through IRecognitionProgressCallback. */
    void recognizeAudioWithProgress(
        String clientPackage,
        String sessionId,
        in ParcelFileDescriptor pcmAudio,
        in Bundle options,
        IRecognitionCallback callback,
        IRecognitionProgressCallback progress
    );

    /**
     * Cancels a benchmark started by runSelfBenchmark. The results Bundle is
     * delivered through the benchmark callback with status "error" and
     * ERROR_CANCELED. Requires CAPABILITY_NATIVE_BENCHMARK.
     */
    void cancelBenchmark(String clientPackage, String sessionId);

    /** Trivial round-trip call: clients measure their own binder latency with it. */
    int ping();
}
