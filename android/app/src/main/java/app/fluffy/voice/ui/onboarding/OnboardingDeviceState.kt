package app.fluffy.voice.ui.onboarding

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import android.content.Context
import app.fluffy.voice.util.AccessibilityHelper

internal fun OnboardingState.readInputSetup(context: Context): OnboardingState =
    copy(
        birdServiceEnabled = AccessibilityHelper.isLiteServiceEnabled(context),
        birdShortcutEnabled = AccessibilityHelper.isLiteShortcutEnabled(context),
    )

internal fun Activity.requestBattery() {
    val action = if (isBatteryAllowed()) {
        Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS
    } else {
        Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS
    }
    val intent = Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    if (action == Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS) {
        intent.data = Uri.parse("package:$packageName")
    }
    try {
        startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        startActivity(
            Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }
}

internal fun Context.isBatteryAllowed() =
    (getSystemService(Context.POWER_SERVICE) as? PowerManager)
        ?.isIgnoringBatteryOptimizations(packageName) == true
