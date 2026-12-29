package app.fluffy.voice.transcriber

import android.content.Context
import app.fluffy.voice.shared.SharedDictionary
import app.fluffy.voice.util.Prefs
import org.json.JSONObject

/** Value-only adapters for the common dictionary editor. */
internal object DictionaryRuleEditor {
    fun addTerm(raw: String, input: String): String {
        val result = SharedDictionary.evaluate(JSONObject().put("kind", "addEntry")
            .put("raw", raw).put("input", input).put("termSection", "Термины"))
        require(!result.has("reason")) { result.getString("reason") }
        return result.getString("raw")
    }

    fun saveIfCurrent(context: Context, expected: String, updated: String): Boolean {
        if (Prefs.getDictionary(context) != expected) return false
        if (updated != expected) store(context, expected, updated)
        return true
    }

    private fun store(context: Context, before: String, value: String) {
        SharedDictionary.validate(before, value)
        Prefs.setDictionary(context, value)
    }

    fun upsertTextMapping(raw: String, recognized: String, replacement: String): String =
        SharedDictionary.evaluate(JSONObject().put("kind", "textMapping").put("raw", raw)
            .put("recognized", recognized).put("replacement", replacement)).getString("raw")
}
