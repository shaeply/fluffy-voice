package com.govorun.api.v1;

import android.os.Bundle;

oneway interface IContinuousRecognitionCallback {
    void onReady(String sessionId);
    void onSpeechStateChanged(String sessionId, boolean active);
    void onFinalResult(String sessionId, long sequence, String text);
    void onStopped(String sessionId);
    void onError(String sessionId, int code, String safeMessage);

    /**
     * Same segment as onFinalResult, with word times in milliseconds from the start of the
     * stream. Delivered in addition to onFinalResult, only to clients that opted in with
     * CONTINUOUS_FLAG_WORD_TIMESTAMPS (capability CAPABILITY_WORD_TIMESTAMPS).
     */
    void onFinalResultTimed(
        String sessionId,
        long sequence,
        String text,
        in long[] wordStartsMs,
        in long[] wordEndsMs,
        in String[] words
    );

    /**
     * Govorun's microphone is busy with its own dictation (the bird): active = true when the bird
     * started capturing, false when the capture ended (stop, cancel, hidden bubble). Only the fact
     * and the time: elapsedRealtimeMs is SystemClock.elapsedRealtime() at the start and at the end of
     * the capture. While it lasts Govorun skips this stream's audio, so the dictation is never
     * recognized into it; the stream stays open. Word times in the stream are positions in the
     * audio the client sent and never restart. Delivered only to clients that opted in with
     * CONTINUOUS_FLAG_DICTATION_SIGNAL (capability CAPABILITY_DICTATION_SIGNAL); other clients are
     * preempted with ERROR_PREEMPTED as before.
     */
    void onPrimaryDictation(String sessionId, boolean active, long elapsedRealtimeMs);

    /**
     * Interim hypothesis: the transcript of every segment finalized so far
     * (including the one just finalized), so a client can render a growing
     * result while the stream continues. The offline engine emits no
     * per-token draft; this is the closest interim state. Only delivered to
     * clients that requested CAPABILITY_PARTIAL_RESULTS.
     */
    void onPartialResult(String sessionId, long sequence, String text, boolean isFinalSegment);

    /**
     * Terminal completion: the same fully stitched text as the last
     * onFinalResult, plus a Bundle of telemetry (audioMs, inferenceMs,
     * queueWaitMs, modelWarm). Sent when the stream ends; clients that only
     * need the text can ignore it.
     */
    void onCompleted(String sessionId, String text, in Bundle extras);
}
