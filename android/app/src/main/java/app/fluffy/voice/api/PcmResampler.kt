package app.fluffy.voice.api

/**
 * Pure-JVM PCM conversion for recognizeAudio: arbitrary sample rate and channel
 * count in, Fluffy's fixed 16 kHz mono 16-bit LE out.
 *
 * Quality notes: upsampling uses linear interpolation; downsampling mixes an
 * integer group of samples per output sample, which suppresses the worst aliasing
 * for the common exact ratios (48k→16k, 32k→16k, 22k→16k) without shipping a
 * polyphase filter bank. Stereo is mixed to mono by averaging. This is a
 * convenience path for client-supplied raw audio, not a studio-grade converter.
 */
internal object PcmResampler {

    /**
     * @return the 16 kHz mono 16-bit LE PCM, or null when the input cannot be
     *     interpreted (non-16-bit depth, empty input).
     */
    fun convert(
        pcm: ByteArray,
        inputSampleRateHz: Int,
        inputChannels: Int,
        inputBitsPerSample: Int,
    ): ByteArray? {
        if (inputBitsPerSample != RecognitionApi.BITS_PER_SAMPLE) return null
        if (inputSampleRateHz <= 0 || inputChannels <= 0) return null
        val frames = pcm.size / (inputChannels * 2)
        if (frames == 0) return ByteArray(0)

        val src = ShortArray(pcm.size / 2)
        java.nio.ByteBuffer.wrap(pcm).order(java.nio.ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(src)

        val ratio = inputSampleRateHz.toDouble() / RecognitionApi.SAMPLE_RATE_HZ
        val outFrames = (frames * ratio).toInt().coerceAtLeast(1)
        val out = ShortArray(outFrames)

        if (ratio >= 1.0) {
            // Upsampling (or 1:1): linear interpolation between source frames.
            val inv = 1.0 / ratio
            for (i in 0 until outFrames) {
                val pos = i * inv
                val i0 = pos.toInt().coerceAtMost(frames - 1)
                val i1 = (i0 + 1).coerceAtMost(frames - 1)
                val frac = pos - i0
                val a = mixChannels(src, i0, inputChannels)
                val b = mixChannels(src, i1, inputChannels)
                out[i] = (a + (b - a) * frac).toInt().toShort()
            }
        } else {
            // Downsampling: average a contiguous group of source frames per output
            // frame. Exact integer ratios (48k→16k = 3:1, 32k→16k = 2:1) get a
            // clean box filter; other ratios average the span that maps to each
            // output frame.
            val group = (1.0 / ratio).toInt().coerceAtLeast(1)
            for (i in 0 until outFrames) {
                val start = (i * group).coerceAtMost(frames - 1)
                val endExclusive = ((start + group).coerceAtMost(frames))
                var sum = 0
                var count = 0
                for (j in start until endExclusive) {
                    sum += mixChannels(src, j, inputChannels)
                    count++
                }
                out[i] = if (count > 0) (sum / count).toShort() else 0
            }
        }

        val result = ByteArray(out.size * 2)
        java.nio.ByteBuffer.wrap(result).order(java.nio.ByteOrder.LITTLE_ENDIAN).asShortBuffer().put(out)
        return result
    }

    /** Average one frame's channels into a single mono sample. */
    private fun mixChannels(src: ShortArray, frame: Int, channels: Int): Int {
        if (channels == 1) return src[frame].toInt()
        var sum = 0
        for (c in 0 until channels) {
            sum += src[frame * channels + c].toInt()
        }
        return sum / channels
    }
}
