package app.fluffy.voice.util

import android.content.Context
import app.fluffy.voice.storage.FluffyPreferences
import java.util.Locale
import kotlin.math.roundToLong

/** The last completed on-device check, kept so the result survives leaving the screen. */
internal data class SavedBenchmarkResult(
    val factor: Double,
    val coldMs: Long,
    val warmMs: Long,
    val longMs: Long,
    val loadMs: Long,
    val method: String,
    val provider: String,
    val device: String,
    val system: String,
    val appVersion: String,
    val shareText: String,
    val summaryText: String,
    val createdAtMs: Long,
)

internal object BenchmarkResultStore {
    private const val KEY_FACTOR_BITS = "benchmark_factor_bits"
    private const val KEY_COLD_MS = "benchmark_cold_ms"
    private const val KEY_WARM_MS = "benchmark_warm_ms"
    private const val KEY_LONG_MS = "benchmark_long_ms"
    private const val KEY_LOAD_MS = "benchmark_load_ms"
    private const val KEY_METHOD = "benchmark_method"
    private const val KEY_PROVIDER = "benchmark_provider"
    private const val KEY_DEVICE = "benchmark_device"
    private const val KEY_SYSTEM = "benchmark_system"
    private const val KEY_APP_VERSION = "benchmark_app_version"
    private const val KEY_SHARE_TEXT = "benchmark_share_text"
    private const val KEY_SUMMARY_TEXT = "benchmark_summary_text"
    private const val KEY_CREATED_AT = "benchmark_created_at_ms"

    fun save(
        context: Context,
        factor: Double,
        coldMs: Long,
        warmMs: Long,
        longMs: Long,
        loadMs: Long,
        method: String,
        provider: String,
        device: String,
        system: String,
        appVersion: String,
        shareText: String,
        summaryText: String,
    ) {
        FluffyPreferences.of(context, StorageKeys.PREFS_FILE).edit()
            .putLong(KEY_FACTOR_BITS, factor.toBits())
            .putLong(KEY_COLD_MS, coldMs)
            .putLong(KEY_WARM_MS, warmMs)
            .putLong(KEY_LONG_MS, longMs)
            .putLong(KEY_LOAD_MS, loadMs)
            .putString(KEY_METHOD, method)
            .putString(KEY_PROVIDER, provider)
            .putString(KEY_DEVICE, device)
            .putString(KEY_SYSTEM, system)
            .putString(KEY_APP_VERSION, appVersion)
            .putString(KEY_SHARE_TEXT, shareText)
            .putString(KEY_SUMMARY_TEXT, summaryText)
            .putLong(KEY_CREATED_AT, System.currentTimeMillis())
            .apply()
    }

    fun read(context: Context): SavedBenchmarkResult? {
        val prefs = FluffyPreferences.of(context, StorageKeys.PREFS_FILE)
        val factor = Double.fromBits(prefs.getLong(KEY_FACTOR_BITS, 0L))
        if (!factor.isFinite() || factor <= 0.0) return null
        return SavedBenchmarkResult(
            factor = factor,
            coldMs = prefs.getLong(KEY_COLD_MS, 0L),
            warmMs = prefs.getLong(KEY_WARM_MS, 0L),
            longMs = prefs.getLong(KEY_LONG_MS, 0L),
            loadMs = prefs.getLong(KEY_LOAD_MS, 0L),
            method = prefs.getString(KEY_METHOD, "").orEmpty(),
            provider = prefs.getString(KEY_PROVIDER, "").orEmpty(),
            device = prefs.getString(KEY_DEVICE, "").orEmpty(),
            system = prefs.getString(KEY_SYSTEM, "").orEmpty(),
            appVersion = prefs.getString(KEY_APP_VERSION, "").orEmpty(),
            shareText = prefs.getString(KEY_SHARE_TEXT, "").orEmpty(),
            summaryText = prefs.getString(KEY_SUMMARY_TEXT, "").orEmpty(),
            createdAtMs = prefs.getLong(KEY_CREATED_AT, 0L),
        )
    }

    /** Shared "×17" / "×8.5" rendering so the screen and the settings preview never differ. */
    fun speedLabel(factor: Double): String =
        if (factor >= 10.0) "×${factor.roundToLong()}" else "×%.1f".format(Locale.ROOT, factor)

    fun ratingLabel(factor: Double): String? = when {
        factor >= 20.0 -> "Превосходный результат"
        factor >= 13.0 -> "Отличный результат"
        factor >= 8.0 -> "Хороший результат"
        else -> null
    }

    /** Right-side preview for the settings row, e.g. "×17"; null before the first test. */
    fun lastSpeedLabel(context: Context): String? =
        read(context)?.let { speedLabel(it.factor) }
}
