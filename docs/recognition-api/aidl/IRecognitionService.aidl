package com.govorun.api.v1;

import android.app.PendingIntent;
import android.os.ParcelFileDescriptor;
import com.govorun.api.v1.IContinuousRecognitionCallback;
import com.govorun.api.v1.IRecognitionCallback;
import com.govorun.api.v1.IRecognitionProgressCallback;

interface IRecognitionService {
    int getProtocolVersion();

    /**
     * Protocol version 2: adds getEngineStatus and the *WithProgress one-shot
     * methods. Everything from version 1 is unchanged.
     * Requires CAPABILITY_ENGINE_STATUS / CAPABILITY_RECOGNITION_PROGRESS.
     */
    int getEngineStatus();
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

    /**
     * Like recognize, but the result arrives through IRecognitionCallback.onFinalResultTimed.
     * Requires CAPABILITY_WORD_TIMESTAMPS.
     */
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
}
