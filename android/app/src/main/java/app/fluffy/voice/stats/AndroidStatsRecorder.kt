package app.fluffy.voice.stats

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Application composition: notify only after the shared journal has been persisted.
 * Statistics never stop a dictation: a count the base cannot keep is lost, the text is not.
 */
internal class AndroidStatsRecorder private constructor(context: Context) {
    private val app = context.applicationContext
    private var speechRemainderMs = 0L
    fun addWords(count: Int) = record { StatsStore.addWords(app, count) }
    fun addSeconds(seconds: Long) = record { StatsStore.addSeconds(app, seconds) }
    suspend fun recordDictation() = withContext<Unit>(Dispatchers.IO) {
        try { StatsStore.recordDictation(app) } catch (_: RuntimeException) { }
    }
    @Synchronized
    fun addSpeechMillis(millis: Long) {
        speechRemainderMs += millis
        val seconds = speechRemainderMs / 1000L
        if (seconds > 0) {
            addSeconds(seconds)
            speechRemainderMs %= 1000L
        }
    }

    fun recordRecognitionPerformance(speechMillis: Long, processingMillis: Long, success: Boolean) =
        record { StatsStore.recordRecognitionPerformance(app, speechMillis, processingMillis, success) }
    private fun record(write: () -> String) {
        val date = try { write() } catch (_: RuntimeException) { return }
    }
    companion object { fun create(context: Context) = AndroidStatsRecorder(context) }
}
