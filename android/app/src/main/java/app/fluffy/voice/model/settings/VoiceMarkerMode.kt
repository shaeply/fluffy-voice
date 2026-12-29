package app.fluffy.voice.model.settings

enum class VoiceMarkerMode(val storageId: String) {
    OFF("off"),
    MICROPHONE("microphone"),
    TEXT("text");

    companion object {
        fun fromStorageId(value: String?): VoiceMarkerMode =
            valueOf(app.fluffy.voice.shared.SharedLocalModels.scalar("marker", value).uppercase())
    }
}
