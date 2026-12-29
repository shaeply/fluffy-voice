package app.fluffy.voice.api

import android.content.Context
import java.security.MessageDigest

/**
 * The bundled benchmark fixtures, with the same SHA-256 pinning the UI
 * benchmark uses: the numbers only mean anything if the audio is exactly the
 * track the speed was measured on.
 */
internal object PcmFixtures {
    const val SHORT_ASSET = "benchmark.wav"
    const val LONG_ASSET = "benchmark_long.wav"
    const val SHORT_DURATION_MS = 11_290L
    const val LONG_DURATION_MS = 71_250L

    private val hashes = mapOf(
        SHORT_ASSET to "d8aaaa18a5098d7c6de0595ae7ac1e64cacd0d4022af3595213bdaf23be77e69",
        LONG_ASSET to "1868ece0195dfa9fc2394be24865d1133c8452a8292a397db45ba8c3ed9e01e3",
    )

    /** 16 kHz mono 16-bit LE PCM without the WAV header. */
    fun load(context: Context, asset: String): ByteArray =
        context.assets.open(asset).use { input ->
            val bytes = input.readBytes()
            val expected = hashes[asset] ?: error("Unknown fixture $asset")
            val hash = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { byte -> "%02x".format(byte) }
            check(hash == expected) { "Fixture $asset hash mismatch" }
            bytes.copyOfRange(44, bytes.size)
        }
}
