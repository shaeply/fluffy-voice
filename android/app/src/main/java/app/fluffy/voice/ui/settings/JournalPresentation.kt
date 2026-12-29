package app.fluffy.voice.ui.settings

import android.content.Context
import app.fluffy.voice.diagnostics.LifecycleDiagnosticReason
import app.fluffy.voice.diagnostics.LifecycleJournal
import app.fluffy.voice.diagnostics.LifecycleJournalEntry
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

internal fun localDiagnosticRows(context: Context) = journalRows(LifecycleJournal.read(context))

internal fun journalText(entries: List<LifecycleJournalEntry>, zone: ZoneId = ZoneId.systemDefault()): String {
    val formatter = DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm:ss").withZone(zone)
    return entries.sortedByDescending { it.timeMillis }.joinToString("\n") { entry ->
        val row = journalRows(listOf(entry), zone).firstOrNull() ?: unavailableDiagnosticRow()
        val message = listOfNotNull(row.title, row.detail).joinToString(". ")
        "${formatter.format(Instant.ofEpochMilli(entry.timeMillis))} · ${row.category} · $message"
    }
}

internal fun journalRows(
    entries: List<LifecycleJournalEntry>,
    zone: ZoneId = ZoneId.systemDefault(),
    today: LocalDate = LocalDate.now(zone),
): List<DiagnosticEventRow> = entries.sortedByDescending { it.timeMillis }.map { entry ->
    val date = Instant.ofEpochMilli(entry.timeMillis).atZone(zone)
    val day = when (date.toLocalDate()) {
        today -> "Сегодня"
        today.minusDays(1) -> "Вчера"
        else -> date.format(DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.forLanguageTag("ru")))
    }
    lifecycleRow(entry.reason, day, date.format(DateTimeFormatter.ofPattern("HH:mm:ss")))
}

private fun unavailableDiagnosticRow() = DiagnosticEventRow(
    day = "Диагностика", time = "", title = "Не удалось прочитать запись журнала",
    detail = null, category = "Журнал", attention = true, success = false,
)

private fun lifecycleRow(reason: LifecycleDiagnosticReason, day: String, time: String): DiagnosticEventRow {
    val checkEvent = reason.name.startsWith("CHECK_")
    val title = when (reason) {
        LifecycleDiagnosticReason.CHECK_COMPLETED,
        LifecycleDiagnosticReason.CHECK_SAMPLES_FAILED,
        LifecycleDiagnosticReason.CHECK_MODEL_FAILED,
        LifecycleDiagnosticReason.CHECK_RECOGNITION_FAILED -> lifecycleDiagnosticSummary(reason)
        LifecycleDiagnosticReason.SERVICE_CONNECTED -> "Облачко подключено"
        LifecycleDiagnosticReason.SERVICE_STOPPED -> "Служба облачка остановлена"
        LifecycleDiagnosticReason.SERVICE_INTERRUPTED -> "Android запросил прерывание службы"
        LifecycleDiagnosticReason.BIRD_NO_TEXT, LifecycleDiagnosticReason.KEYBOARD_NO_TEXT -> "Запись без текста"
        LifecycleDiagnosticReason.BIRD_NO_AUDIO, LifecycleDiagnosticReason.KEYBOARD_NO_AUDIO -> "Запись без звука"
        LifecycleDiagnosticReason.BIRD_RECOGNITION_FAILED,
        LifecycleDiagnosticReason.KEYBOARD_RECOGNITION_FAILED -> "Ошибка распознавания"
        LifecycleDiagnosticReason.BIRD_INSERTION_UNAVAILABLE -> "Не удалось вставить диктовку"
        LifecycleDiagnosticReason.KEYBOARD_RECORDING_START_FAILED -> "Запись не началась"
        LifecycleDiagnosticReason.EXIT_PACKAGE_UPDATED -> "Приложение обновлено"
        LifecycleDiagnosticReason.EXIT_CRASH,
        LifecycleDiagnosticReason.EXIT_NATIVE_CRASH -> "Сбой приложения"
        LifecycleDiagnosticReason.EXIT_HISTORY_UNAVAILABLE -> "История остановок недоступна"
        LifecycleDiagnosticReason.STORAGE_MOVED,
        LifecycleDiagnosticReason.STORAGE_LEGACY_REIMPORTED,
        LifecycleDiagnosticReason.STORAGE_RESTORED_FROM_BACKUP,
        LifecycleDiagnosticReason.STORAGE_DATABASE_REPLACED -> "Перенос локальных данных"
        else -> "Приложение остановлено"
    }
    val detail = when (reason) {
        LifecycleDiagnosticReason.CHECK_COMPLETED,
        LifecycleDiagnosticReason.CHECK_SAMPLES_FAILED,
        LifecycleDiagnosticReason.CHECK_MODEL_FAILED,
        LifecycleDiagnosticReason.CHECK_RECOGNITION_FAILED -> null
        LifecycleDiagnosticReason.SERVICE_CONNECTED,
        LifecycleDiagnosticReason.SERVICE_STOPPED,
        LifecycleDiagnosticReason.SERVICE_INTERRUPTED -> null
        LifecycleDiagnosticReason.EXIT_PACKAGE_UPDATED -> "Android завершил предыдущую версию."
        LifecycleDiagnosticReason.EXIT_LOW_MEMORY -> "Android освободил память, завершив приложение."
        LifecycleDiagnosticReason.EXIT_CRASH -> "Работа завершилась из-за ошибки."
        LifecycleDiagnosticReason.EXIT_NATIVE_CRASH -> "Ошибка в одном из компонентов приложения."
        LifecycleDiagnosticReason.EXIT_ANR -> "Приложение перестало отвечать на запросы Android."
        LifecycleDiagnosticReason.EXIT_SIGNALED,
        LifecycleDiagnosticReason.EXIT_UNKNOWN -> "Android не сообщил точную причину."
        LifecycleDiagnosticReason.EXIT_HISTORY_UNAVAILABLE -> "Android не предоставил сведения о предыдущих остановках."
        LifecycleDiagnosticReason.STORAGE_MOVED,
        LifecycleDiagnosticReason.STORAGE_LEGACY_REIMPORTED,
        LifecycleDiagnosticReason.STORAGE_RESTORED_FROM_BACKUP,
        LifecycleDiagnosticReason.STORAGE_DATABASE_REPLACED -> "Код: ${reason.name.lowercase()}."
        else -> lifecycleDiagnosticSummary(reason)
    }
    val attention = (checkEvent && reason != LifecycleDiagnosticReason.CHECK_COMPLETED) || reason in setOf(
        LifecycleDiagnosticReason.BIRD_RECOGNITION_FAILED, LifecycleDiagnosticReason.BIRD_INSERTION_UNAVAILABLE,
        LifecycleDiagnosticReason.BIRD_NO_AUDIO,
        LifecycleDiagnosticReason.KEYBOARD_RECORDING_START_FAILED, LifecycleDiagnosticReason.KEYBOARD_NO_AUDIO,
        LifecycleDiagnosticReason.KEYBOARD_RECOGNITION_FAILED,
        LifecycleDiagnosticReason.EXIT_LOW_MEMORY, LifecycleDiagnosticReason.EXIT_CRASH,
        LifecycleDiagnosticReason.EXIT_NATIVE_CRASH, LifecycleDiagnosticReason.EXIT_ANR,
        LifecycleDiagnosticReason.EXIT_INITIALIZATION, LifecycleDiagnosticReason.EXIT_RESOURCE_USAGE,
    )
    val serviceEvent = reason.name.startsWith("BIRD_") || reason in setOf(LifecycleDiagnosticReason.SERVICE_CONNECTED,
        LifecycleDiagnosticReason.SERVICE_STOPPED, LifecycleDiagnosticReason.SERVICE_INTERRUPTED)
    return DiagnosticEventRow(day, time, title, detail, attention,
        category = if (checkEvent) "Распознавание" else if (serviceEvent) "Облачко" else "Приложение",
        success = reason == LifecycleDiagnosticReason.SERVICE_CONNECTED || reason == LifecycleDiagnosticReason.CHECK_COMPLETED)
}
