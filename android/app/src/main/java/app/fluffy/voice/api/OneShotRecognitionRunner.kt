package app.fluffy.voice.api

import android.content.Context
import android.os.ParcelFileDescriptor
import app.fluffy.voice.transcriber.OfflineTranscriber
import app.fluffy.voice.transcriber.PhraseQueue
import app.fluffy.voice.transcriber.RecognitionSessionCoordinator
import app.fluffy.voice.transcriber.TimedWord
import app.fluffy.voice.transcriber.TimedTranscript
import app.fluffy.voice.util.Prefs
import kotlinx.coroutines.withTimeout

/** Selects an in-memory or segmenting path without exposing model limits to clients. */
internal class OneShotRecognitionRunner(
    private val context: Context,
    private val descriptor: ParcelFileDescriptor,
    /** Cumulative audio fed to the engine, in milliseconds; null when nobody asked. */
    private val onProgress: ((Long) -> Unit)? = null,
    /** Interim hypothesis per finalized long-form segment; null when nobody asked. */
    private val onPartial: ((String) -> Unit)? = null,
) {
    suspend fun run(): String = runTimed(withWords = false).text

    suspend fun runTimed(withWords: Boolean = true): TimedTranscript {
        val declaredSize = descriptor.statSize
        if (PcmAudioValidator.sizeError(declaredSize) != null) throw InvalidPcmException()
        return if (declaredSize <= RecognitionApi.IN_MEMORY_AUDIO_BYTES) {
            recognizeInMemory(withWords)
        } else {
            recognizeLongForm(withWords)
        }
    }

    private suspend fun recognizeInMemory(withWords: Boolean): TimedTranscript {
        val pcm = PcmAudioReader.read(descriptor)
        // The clip is already fully fed; the one engine pass is not interruptible.
        onProgress?.invoke(pcm.size * 1_000L / RecognitionApi.SAMPLE_RATE_HZ / 2)
        // A clip of one phrase is usually push-to-talk: the person waits for it right now.
        return RecognitionSessionCoordinator.phrases.decode(PhraseQueue.Kind.LIVE) {
            OfflineTranscriber.withModelSession {
                val transcriber = OfflineTranscriber.getInstance(context)
                withTimeout(RecognitionApi.MAX_INFERENCE_MILLIS) {
                    if (withWords) {
                        transcriber.transcribeTimed(pcm, RecognitionApi.SAMPLE_RATE_HZ, 2, 1)
                    } else {
                        TimedTranscript(transcriber.transcribe(pcm, RecognitionApi.SAMPLE_RATE_HZ, 2, 1), emptyList())
                    }
                }
            }
        }.let { TimedTranscript(it.text.trim(), it.words) }
    }

    private suspend fun recognizeLongForm(withWords: Boolean): TimedTranscript {
        val transcript = LongFormTranscriptAccumulator()
        val timedSink: (Long, String, List<TimedWord>) -> Unit = { _, text, words ->
            transcript.appendTimed(text, words)
        }
        ContinuousRecognitionPipeline(
            context = context,
            descriptor = descriptor,
            minimumSilenceSeconds = Prefs.getPauseLengthSeconds(context),
            onReady = {},
            onSpeechState = {},
            onResult = { _, text -> if (!withWords) transcript.append(text); onPartial?.invoke(text) },
            onTimedResult = timedSink.takeIf { withWords },
            prepared = true,
            onReadProgress = onProgress,
        ).run()
        return TimedTranscript(transcript.result(), transcript.words())
    }
}
