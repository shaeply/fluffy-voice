package com.govorun.api.v1;

/**
 * Optional one-shot progress reports. Pass it to recognizeWithProgress or
 * recognizeTimedWithProgress; plain recognize and recognizeTimed never call it.
 * Reports are oneway and best-effort: a client may receive none, for example
 * for a clip that fits one engine pass.
 */
oneway interface IRecognitionProgressCallback {
    /**
     * @param sessionId the session the call belongs to.
     * @param processedMs audio handed to the recognizer so far, milliseconds
     *     from the start of the stream; monotonic, never greater than totalMs.
     * @param totalMs the whole audio duration estimated from the descriptor
     *     size; stable for the session. processedMs == totalMs means the whole
     *     recording is fed and only the final inference is left.
     */
    void onProgress(String sessionId, long processedMs, long totalMs);

    /**
     * Byte-level progress for clients that prefer bytes or a progress bar.
     * Delivered alongside ms progress when the session was started with the
     * BYTES option. processedBytes == totalBytes means the whole recording is
     * fed and only the final inference is left.
     */
    void onProgressBytes(String sessionId, long processedBytes, long totalBytes);
}
