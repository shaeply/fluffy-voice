package app.fluffy.voice.model.settings

enum class UiThemeMode(val id: String) {
    LIGHT("light"),
    DARK("dark"),
    AMOLED("amoled"),
    SYSTEM("system");

    companion object {
        fun fromId(id: String?): UiThemeMode =
            entries.firstOrNull { it.id.equals(id?.trim(), ignoreCase = true) } ?: SYSTEM
    }
}
