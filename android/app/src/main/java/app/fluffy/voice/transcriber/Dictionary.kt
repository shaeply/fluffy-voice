package app.fluffy.voice.transcriber

import android.content.Context
import android.util.Log
import app.fluffy.voice.shared.SharedDictionary
import app.fluffy.voice.util.DictionaryRegexPrefs
import app.fluffy.voice.util.Prefs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** User replacement rules. All decisions execute in the shared core. */
object Dictionary {
    suspend fun applyReplacements(context: Context, text: String): String = try {
        val enabled = Prefs.isDictionaryEnabled(context)
        val raw = Prefs.getDictionary(context)
        if (enabled && raw.isNotBlank() && text.isNotBlank()) {
            withContext(Dispatchers.Default) {
                val regexEnabled = DictionaryRegexPrefs.read(context)
                if (Prefs.dictationPhonetics(context)) {
                    SharedDictionary.applySpoken(context.assets, raw, text, regexEnabled)
                } else {
                    SharedDictionary.apply(text, raw, true, regexEnabled)
                }
            }
        } else text
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        Log.w("Dictionary", "Shared dictionary unavailable; preserving recognized text")
        text
    }

    internal fun applyRules(text: String, raw: String): String = SharedDictionary.apply(text, raw, true)
}
