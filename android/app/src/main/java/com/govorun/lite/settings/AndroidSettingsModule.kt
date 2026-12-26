package com.govorun.lite.settings

import android.content.Context
import com.govorun.lite.settings.SettingsController
import com.govorun.lite.settings.SettingsEffect
import com.govorun.lite.settings.SettingsRuntime
import com.govorun.lite.service.LiteAccessibilityService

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
