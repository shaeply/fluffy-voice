package app.fluffy.voice.ui

import android.content.res.AssetManager

internal data class LicenseDocument(val title: String, val group: String, val read: () -> String)

internal class LicenseCatalog(private val assets: AssetManager) {
    private fun readAsset(path: String): String = assets.open(path).bufferedReader().use { it.readText() }

    fun documents(): List<LicenseDocument> {
        cached?.let { return it }
        return buildList {
        val project = "Fluffy"
        add(LicenseDocument("Fluffy · MIT", project) { readAsset("licenses/fluffy/LICENSE-MIT") })
        val bundled = readAsset("third_party_licenses.txt")
        val appendixStart = sharedNotice.find(bundled)?.range?.first ?: bundled.length
        // The tail locked for all targets and build tools (Windows/macOS/Wasm
        // dependencies) is not shipped in the Android build, so it stays out of the catalog.
        val extraStart = Regex("^${Regex.escape(extraHeading)}$", RegexOption.MULTILINE)
            .find(bundled)?.range?.first ?: bundled.length
        val main = bundled.substring(0, minOf(appendixStart, extraStart))
        val shared = sharedNotice.findAll(bundled, appendixStart).associate { it.groupValues[1] to it.groups[2]!!.range }
        val starts = noticeHeading.findAll(main).toList()
        starts.forEachIndexed { i, start ->
            val heading = start.groups[1] ?: requireNotNull(start.groups[2])
            val title = heading.value.trim()
            val end = starts.getOrNull(i + 1)?.range?.first ?: main.length
            val group = when {
                title.endsWith("(cargo)") || title == coreHeading || title == extraHeading -> "Библиотеки Rust"
                listOf("GigaAM", "Silero", "sherpa-onnx", "ONNX").any(title::startsWith) -> "Распознавание речи"
                else -> "Библиотеки Android и интерфейс"
            }
            val label = if (title == extraHeading) "Дополнительные зависимости Rust" else title.removeSuffix(" (cargo)")
            add(LicenseDocument(label, group) {
                val text = main.substring(heading.range.first, end).trim()
                val references = noticeReference.findAll(text).mapNotNull { shared[it.groupValues[1]] }.toList()
                if (references.isEmpty()) text else buildString {
                    append(text)
                    references.forEach { append("\n\n").append(bundled.substring(it).trim()) }
                }
            })
        }
        if (appendixStart < bundled.length) add(LicenseDocument("Общие тексты лицензий Rust", "Библиотеки Rust") {
            bundled.substring(appendixStart)
        })
        for ((title, path) in phoneticNotices) {
            val group = when {
                path.contains("/govorun-terms/") -> "Фонетический словарь"
                else -> "Библиотеки Android и интерфейс"
            }
            add(LicenseDocument(title, group) { readAsset(path) })
        }
    }.also { cached = it }
}

    private companion object {
        @Volatile private var cached: List<LicenseDocument>? = null
        const val coreHeading = "Общее бизнес-ядро Rust (Android JNI)"
        const val extraHeading = "Additional locked Rust components (all targets and build tools):"
        val noticeHeading = Regex("""(?m)^([^\r\n]+ \(cargo\)|${Regex.escape(coreHeading)}|${Regex.escape(extraHeading)})\r?$|^={80}\r?\n([^\r\n]+)$""")
        val sharedNotice = Regex("""(?ms)^===== BEGIN LICENSE ([a-f0-9]{64}) =====\r?\n(.*?)^===== END LICENSE \1 =====""")
        val noticeReference = Regex("""(?m)^Notice: text-([a-f0-9]{64})\r?$""")
    }

    private val phoneticNotices = listOf(
        "Фонетические замены · авторы" to "licenses/govorun-terms/NOTICE",
        "Фонетические замены · MIT" to "licenses/govorun-terms/LICENSE-MIT",
        "Apache Commons Codec · Apache 2.0" to "licenses/govorun-terms/LICENSE-APACHE",
        "Русский лексикон · источники" to "licenses/swipe-ru/NOTICE.txt",
        "Русский лексикон · CC BY-SA 3.0" to "licenses/swipe-ru/CC-BY-SA-3.0.html",
        "Словарь Лебедева" to "licenses/swipe-ru/README_ru_RU.txt",
        "Русский лексикон · происхождение" to "licenses/swipe-ru/provenance.json",
    )
}
