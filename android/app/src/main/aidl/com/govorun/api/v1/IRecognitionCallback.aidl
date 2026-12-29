package com.govorun.api.v1;

import android.os.Bundle;

oneway interface IRecognitionCallback {
    void onFinalResult(String sessionId, String text);
    void onError(String sessionId, int code, String safeMessage);

    /** Result of recognizeTimed: text and word times in milliseconds from the start of the audio. */
    void onFinalResultTimed(
        String sessionId,
        String text,
        in long[] wordStartsMs,
        in long[] wordEndsMs,
        in String[] words
    );

    /**
     * Interim hypothesis: the text of each chunk a long-form file was cut
     * into, delivered before the full text arrives in onFinalResult. Clips
     * that fit a single engine pass may never send it. Only delivered to
     * clients that requested CAPABILITY_PARTIAL_RESULTS.
     */
    void onPartialResult(String sessionId, String text, boolean isFinalSegment);

    /**
     * Terminal completion with telemetry: the same final text as onFinalResult,
     * plus a Bundle of performance numbers (audioMs, inferenceMs, queueWaitMs,
     * modelWarm). Sent after onFinalResult; clients that only need the text can
     * ignore it.
     */
    void onCompleted(String sessionId, String text, in Bundle extras);
}
