package com.govorun.lite.keyboard

import com.govorun.lite.service.DictationTiming
import com.govorun.lite.service.StreamingVoiceMarker
import com.govorun.lite.service.TranscriptDeliverySession
import com.govorun.lite.transcriber.VadRecorder
import kotlinx.coroutines.Job

/** How the dictated text reaches the editor: live fragments or a confirmed insert. */
internal enum class DictationInputMode { AUTO, CONFIRM, HOLD }

internal class KeyboardDictationCapture(
    val editor: Long,
    val mode: DictationInputMode,
    val privateField: Boolean,
    val marker: StreamingVoiceMarker,
) {
    val streaming = mode == DictationInputMode.AUTO
    val transcript = TranscriptDeliverySession(deferred = !streaming)
    val timing = if (privateField) null else DictationTiming()
    var streamingRecognitionMillis = 0L
    var streamingInsertionNanos = 0L
    var streamingInsertionFailed = false
    var insertedStreamingText = false
    val insertedText = StringBuilder()
    var recorder: VadRecorder? = null
    var startup: Job? = null
    var processing: Job? = null
    var streamingDelivery: Job? = null
}
