package app.fluffy.voice.api

import app.fluffy.voice.transcriber.RecognitionSessionArbiter

internal interface RecognitionProviderSession {
    val uid: Int
    val packageName: String
    val sessionId: String
    var recognitionLease: RecognitionSessionArbiter.Lease?

    fun cancel(notify: Boolean)
    fun cancelWithError(code: Int, message: String)

    /** Set by a live stream that rides out Fluffy's dictation instead of being preempted. */
    val onPrimaryChange: (() -> Unit)? get() = null

    fun attach(lease: RecognitionSessionArbiter.Lease) {
        recognitionLease = lease
    }

    fun preempt() {
        cancelWithError(
            RecognitionApi.ERROR_PREEMPTED,
            "Fluffy начал собственную запись",
        )
    }
}
