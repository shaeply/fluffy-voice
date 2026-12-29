package app.fluffy.voice.ui

internal object AppBuildIdentity {
    fun settingsValue(versionName: String): String = versionName.removeSuffix("-debug")
}
