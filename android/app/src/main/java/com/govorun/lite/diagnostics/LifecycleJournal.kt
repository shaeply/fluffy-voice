package com.govorun.lite.diagnostics

import android.content.Context
import com.govorun.lite.storage.GovorunPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

internal data class LifecycleJournalEntry(
    val timeMillis: Long,
    val reason: LifecycleDiagnosticReason,
)

/** Local-only journal of lifecycle events, kept on the device and shown in diagnostics. */
internal object LifecycleJournal {
    private const val PREFERENCES = "govorun_local_diagnostic_journal_v1"
    private const val EVENTS = "events"
    private const val EXIT_CHECKPOINT = "process_exit_checkpoint"
    private val revision = MutableStateFlow(0L)
    val changes = revision.asStateFlow()

    @Synchronized
    fun record(context: Context, reason: LifecycleDiagnosticReason) {
        val prefs = preferences(context)
        val entries = readStored(context) + LifecycleJournalEntry(System.currentTimeMillis(), reason)
        prefs.edit().putString(EVENTS, encode(entries)).apply()
        revision.value++
    }

    @Synchronized
    fun importProcessExits(context: Context, records: List<ProcessExitRecord>) {
        val prefs = preferences(context)
        val exits = unseenProcessExits(records, prefs.getLong(EXIT_CHECKPOINT, 0))
        if (exits.isEmpty()) return
        val entries = readStored(context) + exits.map { LifecycleJournalEntry(it.timeMillis, it.reason) }
        // Persist the journal and deduplication watermark together, including across journal clears.
        prefs.edit().putString(EVENTS, encode(entries.sortedBy { it.timeMillis }))
            .putLong(EXIT_CHECKPOINT, exits.last().timeMillis).apply()
        revision.value++
    }

    @Synchronized
    fun read(context: Context): List<LifecycleJournalEntry> = readStored(context)

    private fun readStored(context: Context) = decode(preferences(context).getString(EVENTS, null))

    @Synchronized
    fun clear(context: Context) {
        val prefs = preferences(context)
        prefs.edit().remove(EVENTS)
            .putLong(EXIT_CHECKPOINT, maxOf(System.currentTimeMillis(), prefs.getLong(EXIT_CHECKPOINT, 0)))
            .apply()
        revision.value++
    }

    private fun encode(entries: List<LifecycleJournalEntry>): String {
        val array = JSONArray()
        entries.forEach { entry ->
            array.put(JSONObject().put("time", entry.timeMillis).put("reason", entry.reason.name))
        }
        return array.toString()
    }

    private fun decode(value: String?): List<LifecycleJournalEntry> {
        val array = runCatching { JSONArray(value ?: "[]") }.getOrDefault(JSONArray())
        val entries = mutableListOf<LifecycleJournalEntry>()
        for (index in 0 until array.length()) {
            val item = array.optJSONObject(index) ?: continue
            val reason = LifecycleDiagnosticReason.entries.firstOrNull { it.name == item.optString("reason") } ?: continue
            entries += LifecycleJournalEntry(item.optLong("time"), reason)
        }
        return entries
    }

    private fun preferences(context: Context) = GovorunPreferences.of(context.applicationContext, PREFERENCES)
}
