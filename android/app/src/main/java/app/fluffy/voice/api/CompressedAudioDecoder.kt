package app.fluffy.voice.api

import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.os.ParcelFileDescriptor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.io.ByteArrayOutputStream

/** Thrown when a compressed mime cannot be decoded on this device; maps to ERROR_UNSUPPORTED_FORMAT. */
internal class UnsupportedFormatException(message: String) : Exception(message)

/**
 * Decodes container audio (Ogg/Opus, MP4/AAC, MP3, WebM/Opus — whatever the
 * platform's extractor + decoders support) into Fluffy's 16 kHz mono 16-bit LE
 * PCM, so clients can hand over voice messages and video audio directly instead
 * of pre-converting to raw PCM themselves.
 *
 * Decode runs on an IO worker under a hard timeout; failures are reported as
 * UnsupportedFormatException so the API can answer ERROR_UNSUPPORTED_FORMAT
 * instead of hanging. The input must be a seekable file (or a pipe the extractor
 * can read): container formats need random access, raw PCM takes the direct path.
 */
internal object CompressedAudioDecoder {

    private const val DECODE_TIMEOUT_MILLIS = 30_000L

    suspend fun decode(
        descriptor: ParcelFileDescriptor,
        mimeType: String,
    ): ByteArray = withContext(Dispatchers.IO) {
        withTimeout(DECODE_TIMEOUT_MILLIS) {
            decodeBlocking(descriptor, mimeType)
        }
    }

    private fun decodeBlocking(
        descriptor: ParcelFileDescriptor,
        mimeType: String,
    ): ByteArray {
        val source = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            source.setDataSource(descriptor.fileDescriptor)
            val format = pickTrack(source, mimeType)
                ?: throw UnsupportedFormatException("Container has no audio track of $mimeType")
            val trackMime = format.getString(MediaFormat.KEY_MIME) ?: throw UnsupportedFormatException("No codec mime")
            codec = MediaCodec.createDecoderByType(trackMime)
            codec.configure(format, null, null, 0)
            codec.start()

            val output = ByteArrayOutputStream(1 shl 20)
            val bufferInfo = MediaCodec.BufferInfo()
            var sawInputEnd = false
            var sawOutputEnd = false

            while (!sawOutputEnd) {
                if (!sawInputEnd) {
                    val inputIndex = codec.dequeueInputBuffer(5_000)
                    if (inputIndex >= 0) {
                        val buffer = codec.getInputBuffer(inputIndex)!!
                        val sampleSize = source.readSampleData(buffer, 0)
                        if (sampleSize < 0) {
                            codec.queueInputBuffer(inputIndex, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            sawInputEnd = true
                        } else {
                            codec.queueInputBuffer(inputIndex, 0, sampleSize, 0, 0)
                            source.advance()
                        }
                    }
                }
                val outputIndex = codec.dequeueOutputBuffer(bufferInfo, 5_000)
                when {
                    outputIndex >= 0 -> {
                        if (bufferInfo.size > 0) {
                            val buffer = codec.getOutputBuffer(outputIndex)!!
                            val fresh = ByteArray(bufferInfo.size)
                            buffer.position(bufferInfo.offset)
                            buffer.get(fresh)
                            output.write(fresh)
                        }
                        val eos = bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
                        codec.releaseOutputBuffer(outputIndex, false)
                        sawOutputEnd = sawInputEnd && eos
                    }
                    outputIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        // Output format arrived; nothing to do, the decoder keeps producing PCM.
                    }
                }
            }
            val raw = output.toByteArray()
            val channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)
            val rate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE).coerceAtLeast(1)
            return PcmResampler.convert(raw, rate, channels, RecognitionApi.BITS_PER_SAMPLE)
                ?: throw UnsupportedFormatException("Decoder produced non-16-bit PCM")
        } catch (error: UnsupportedFormatException) {
            throw error
        } catch (error: Exception) {
            throw UnsupportedFormatException("Cannot decode $mimeType: ${error.message ?: error.javaClass.simpleName}")
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            runCatching { source.release() }
        }
    }

    private fun pickTrack(source: MediaExtractor, requestedMime: String): MediaFormat? {
        for (index in 0 until source.trackCount) {
            val format = source.getTrackFormat(index)
            val mime = format.getString(MediaFormat.KEY_MIME).orEmpty()
            if (mime.startsWith("audio/")) return format
        }
        return null
    }
}
