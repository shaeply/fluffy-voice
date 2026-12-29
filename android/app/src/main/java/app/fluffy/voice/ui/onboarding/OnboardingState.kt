package app.fluffy.voice.ui.onboarding

import app.fluffy.voice.util.RecordingModePrefs

data class OnboardingState(
    val step: OnboardingStep = OnboardingStep.WELCOME,
    val micGranted: Boolean = false,
    val micDenied: Boolean = false,
    val modelReady: Boolean = false,
    val modelError: Boolean = false,
    val recording: Boolean = false,
    val transcript: String = "",
    val accessibilityReady: Boolean = false,
    val batteryReady: Boolean = false,
    val includeMicrophone: Boolean = true,
    val repairing: Boolean = false,
    val birdServiceEnabled: Boolean = false,
    val birdShortcutEnabled: Boolean = false,
    val recordingMode: String = RecordingModePrefs.REPEAT_TAP,
) {
    val permissionOnly: Boolean get() = repairing

    val steps: List<OnboardingStep>
        get() = buildList {
            if (!repairing) add(OnboardingStep.WELCOME)
            if (includeMicrophone) add(OnboardingStep.TRY_IT)
            if (!repairing) {
                add(OnboardingStep.RECORDING_MODE)
                // API-only works without the floating button, so its setup step is skipped.
                if (recordingMode != RecordingModePrefs.API_ONLY) add(OnboardingStep.DICTATION_SURFACE)
                add(OnboardingStep.BATTERY)
            } else {
                add(OnboardingStep.DICTATION_SURFACE)
            }
        }

    val canContinue: Boolean
        get() = when (step) {
            OnboardingStep.WELCOME -> true
            OnboardingStep.TRY_IT -> micGranted
            OnboardingStep.DICTATION_SURFACE -> accessibilityReady
            OnboardingStep.ACCESSIBILITY -> accessibilityReady
            OnboardingStep.BATTERY -> true
            OnboardingStep.RECORDING_MODE -> true
        }

    val showMicrophoneTapCue: Boolean
        get() = step == OnboardingStep.TRY_IT &&
            modelReady &&
            !recording &&
            transcript.isBlank()
}

internal enum class SurfaceSetup(val title: String, val detail: String? = null) {
    ACCESSIBILITY(
        "Включить плавающую кнопку",
        "В спецвозможностях Android включите «Fluffy — голосовой ввод».",
    ),
    RECONNECT_BIRD("Переподключите облачко", "В спецвозможностях Android выключите и снова включите «Fluffy — голосовой ввод»."),
    DISABLE_SHORTCUT("Отключите системную кнопку", "В спецвозможностях Android отключите быстрый вызов Fluffy. Саму службу оставьте включённой.");

    val actionLabel: String get() = when (this) {
        RECONNECT_BIRD, DISABLE_SHORTCUT -> "Открыть настройки"
        else -> "Включить"
    }
}

internal val OnboardingState.nextSurfaceSetup: SurfaceSetup?
    get() = when {
        birdShortcutEnabled -> SurfaceSetup.DISABLE_SHORTCUT
        birdServiceEnabled && !accessibilityReady -> SurfaceSetup.RECONNECT_BIRD
        !accessibilityReady -> SurfaceSetup.ACCESSIBILITY
        else -> null
    }
