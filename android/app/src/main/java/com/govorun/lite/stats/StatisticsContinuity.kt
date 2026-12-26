package com.govorun.lite.stats

import android.content.Context
import android.content.SharedPreferences
import com.govorun.lite.storage.GovorunPreferences
import org.json.JSONArray
import org.json.JSONObject

/** Read-only values from the preceding v3 store; all merge decisions stay in Rust. */
internal object StatisticsContinuity {
    fun read(context: Context, today: String): JSONObject = read(
        GovorunPreferences.of(context.applicationContext, "govorun_lite_prefs"), today)

    internal fun read(local: SharedPreferences, today: String): JSONObject {
        val dates = local.getStringSet("stats_history_dates", emptySet()).orEmpty()
        val firstVersionDate = local.getString("stats_today_date", null)
            ?.takeIf { runCatching { java.time.LocalDate.parse(it) }.isSuccess }
        val buckets = listOf("lt025", "025to05", "05to1", "1to2", "gte2")
        val days = JSONArray(dates.sorted().map { date -> JSONObject()
            .put("date", date).put("revision", 1)
            .put("words", local.getLong("stats_words_day_$date", 0))
            .put("speechSeconds", local.getLong("stats_seconds_day_$date", 0))
            .put("recognitions", local.getLong("stats_recognitions_day_$date", 0))
            .put("recognitionErrors", local.getLong("stats_recognition_errors_day_$date", 0))
            .put("recognitionRtfBuckets", JSONArray(buckets.map { local.getLong("stats_recognition_rtf_${it}_day_$date", 0) })) })
        if (firstVersionDate != null && firstVersionDate !in dates) {
            days.put(JSONObject().put("date", firstVersionDate).put("revision", 1)
                .put("words", local.getLong("stats_words_today", 0))
                .put("speechSeconds", 0).put("recognitions", 0)
                .put("recognitionErrors", 0).put("recognitionRtfBuckets", JSONArray(List(5) { 0 })))
        }
        val total = JSONObject().put("words", local.getLong("stats_words_total", 0))
            .put("speechSeconds", local.getLong("stats_seconds_total", 0))
            .put("recognitions", local.getLong("stats_recognitions_total", 0))
        return JSONObject().put("today", today).put("total", total).put("days", days)
            .put("account", JSONObject.NULL)
    }
}
