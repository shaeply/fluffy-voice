package app.fluffy.voice.settings

import android.content.Context
import app.fluffy.voice.settings.SettingsController
import app.fluffy.voice.settings.SettingsEffect
import app.fluffy.voice.settings.SettingsRuntime
import app.fluffy.voice.service.LiteAccessibilityService

/** Composition root for the settings feature. It retains no activity or service. */
internal object AndroidSettingsModule {
    fun create(context: Context) = SettingsController(
        preferences = AndroidSettingsPreferences(context),
        runtime = SettingsRuntime { effects ->
            LiteAccessibilityService.instance?.run {
                if (SettingsEffect.THEME in effects) applyBubbleThemeFromPrefs()
                if (SettingsEffect.SIZE in effects) applyBubbleSizeFromPrefs()
                if (SettingsEffect.ALPHA in effects) applyBubbleAlphaFromPrefs()
                if (SettingsEffect.SIDE in effects) applyBubbleSideFromPrefs()
                if (SettingsEffect.EDGE_MARGIN in effects) applyBubbleEdgeMarginFromPrefs()
            }
        },
    )
}
