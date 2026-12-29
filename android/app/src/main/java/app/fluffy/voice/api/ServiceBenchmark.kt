package app.fluffy.voice.api

import android.content.Context
import android.os.Bundle
import android.os.IBinder
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import com.govorun.api.v1.IBenchmarkCallback
import com.govorun.api.v1.IRecognitionService
import app.fluffy.voice.transcriber.GigaAmRecognizer
import app.fluffy.voice.transcriber.OfflineTranscriber
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The service-side self-benchmark behind runSelfBenchmark: measures the real
 * model speed (cold load, warm inference, long-form) and the IPC surface
 * (binder ping round-trip, pipe throughput), and reports progress and a
 * results Bundle. Runs under the diagnostic lease so it never fights live
 * dictation.
 */
internal object ServiceBenchmark {

    private const val PIPE_TEST_BYTES = 8 shl 20 // 8 MiB
    private const val PING_ITERATIONS = 20

    suspend fun run(
        context: Context,
        sessionId: String,
        binder: IBinder?,
        bindElapsedMs: Long,
        callback: IBenchmarkCallback,
    ): Bundle = withContext(Dispatchers.IO) {
        val results = Bundle()
        var transcriber: GigaAmRecognizer? = null
        try {
            progress(callback, sessionId, "fixtures")
            val pcm = PcmFixtures.load(context, PcmFixtures.SHORT_ASSET)
            val pcmLong = PcmFixtures.load(context, PcmFixtures.LONG_ASSET)
            results.putLong(RecognitionApi.EXTRA_AUDIO_MS, PcmFixtures.SHORT_DURATION_MS)

            progress(callback, sessionId, "model")
            val startedCold = SystemClock.elapsedRealtime()
            val recognizer = OfflineTranscriber.createDiagnostic(context)
            transcriber = recognizer
            results.putLong("modelLoadMs", SystemClock.elapsedRealtime() - startedCold)
            results.putBoolean(RecognitionApi.EXTRA_MODEL_WARM, false)
            results.putString(RecognitionApi.EXTRA_BACKEND, "cpu")
            results.putString(RecognitionApi.EXTRA_MODEL_NAME, "gigaam-v4")
            results.putString("modelQuantization", "int8-encoder")

            progress(callback, sessionId, "ipc")
            results.putLong("binderPingRttMs", measurePing(binder))
            results.putLong("bindWarmMs", bindElapsedMs)
            val pipe = measurePipe()
            results.putLong("pipeTransferMs", pipe.first)
            results.putDouble("pipeThroughputMbps", pipe.second)

            progress(callback, sessionId, "cold")
            val startedColdPass = SystemClock.elapsedRealtime()
            check(recognizer.decode(pcm.toSamples(), withWords = false).text.isNotBlank())
            results.putLong("coldInferenceMs", SystemClock.elapsedRealtime() - startedColdPass)

            progress(callback, sessionId, "warm")
            val startedWarm = SystemClock.elapsedRealtime()
            check(recognizer.decode(pcm.toSamples(), withWords = false).text.isNotBlank())
            val warmMs = SystemClock.elapsedRealtime() - startedWarm
            results.putLong(RecognitionApi.EXTRA_INFERENCE_MS, warmMs)
            results.putBoolean(RecognitionApi.EXTRA_MODEL_WARM, true)
            val rtf = warmMs.toDouble() / PcmFixtures.SHORT_DURATION_MS
            results.putDouble(RecognitionApi.EXTRA_RTF, rtf)
            results.putDouble(
                RecognitionApi.EXTRA_SPEED,
                (PcmFixtures.SHORT_DURATION_MS / warmMs.toDouble()).coerceAtLeast(0.0),
            )

            progress(callback, sessionId, "long")
            val startedLong = SystemClock.elapsedRealtime()
            var recognizedSpeech = false
            java.io.ByteArrayInputStream(pcmLong).use { input ->
                FilePcmPasses.read(input) { segment, _ ->
                    if (recognizer.decode(segment.toSamples(), withWords = false).text.isNotBlank()) {
                        recognizedSpeech = true
                    }
                }
            }
            check(recognizedSpeech)
            results.putLong("longInferenceMs", SystemClock.elapsedRealtime() - startedLong)

            results.putString("status", "ok")
            callback.onBenchmarkComplete(sessionId, results)
            return@withContext results
        } catch (_: CancellationException) {
            // Cancelled via cancelBenchmark: the caller reports ERROR_CANCELED itself.
            return@withContext results
        } catch (error: Throwable) {
            results.putString("status", "error")
            results.putInt("errorCode", RecognitionApi.ERROR_RECOGNITION_FAILED)
            results.putString("errorMessage", error.message ?: error.javaClass.simpleName)
            callback.onBenchmarkComplete(sessionId, results)
            return@withContext results
        } finally {
            transcriber?.close()
        }
    }

    /** 16-bit little-endian PCM to normalized samples, mirroring OfflineTranscriber.decode. */
    private fun ByteArray.toSamples(): FloatArray {
        val buf = ByteBuffer.wrap(this).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
        return FloatArray(buf.remaining()) { buf.get().toFloat() / 32768f }
    }

    /** Average binder ping RTT over PING_ITERATIONS calls through the real proxy. */
    private fun measurePing(binder: IBinder?): Long {
        binder ?: return 0L
        val proxy = IRecognitionService.Stub.asInterface(binder)
        val pings = LongArray(PING_ITERATIONS)
        for (i in pings.indices) {
            val start = SystemClock.elapsedRealtime()
            proxy.ping()
            pings[i] = SystemClock.elapsedRealtime() - start
        }
        return pings.average().toLong()
    }

    /** In-process pipe throughput: the kernel pipe both sides of a recognize call use. */
    private fun measurePipe(): Pair<Long, Double> {
        val (reader, writer) = ParcelFileDescriptor.createPipe()
        try {
            val payload = ByteArray(PIPE_TEST_BYTES)
            // A fixed pattern keeps the test from being pure memset on modern CPUs.
            for (i in payload.indices) payload[i] = (i % 251).toByte()
            val start = SystemClock.elapsedRealtime()
            FileOutputStream(writer.fileDescriptor).use { it.write(payload) }
            val readBack = ByteArray(PIPE_TEST_BYTES)
            var offset = 0
            while (offset < readBack.size) {
                offset += FileInputStream(reader.fileDescriptor).use { it.read(readBack, offset, readBack.size - offset) }
            }
            val written = PIPE_TEST_BYTES
            val elapsed = SystemClock.elapsedRealtime() - start
            val seconds = elapsed / 1000.0
            val mbps = if (seconds > 0) written.toDouble() * 8 / 1_000_000 / seconds else 0.0
            return elapsed to mbps
        } finally {
            runCatching { writer.close() }
            runCatching { reader.close() }
        }
    }

    private fun progress(callback: IBenchmarkCallback, sessionId: String, stage: String) {
        val info = Bundle()
        info.putString("stage", stage)
        runCatching { callback.onBenchmarkProgress(sessionId, info) }
    }
}
