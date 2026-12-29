package app.fluffy.voice.ui.design

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import app.fluffy.voice.util.UiAppearance
import app.fluffy.voice.util.UiAppearancePrefs
import app.fluffy.voice.model.settings.UiThemeMode
import com.product.ui.ProductTheme
import com.product.ui.ProductTokens

@Composable
fun FluffyTheme(
    content: @Composable () -> Unit,
) {
    val appearance by UiAppearancePrefs.appearance
    FluffyTheme(appearance, content)
}

@Composable
internal fun FluffyTheme(appearance: UiAppearance, content: @Composable () -> Unit) {
    val amoled = appearance.themeMode == UiThemeMode.AMOLED
    val darkTheme = when (appearance.themeMode) {
        UiThemeMode.LIGHT -> false
        UiThemeMode.DARK, UiThemeMode.AMOLED -> true
        UiThemeMode.SYSTEM -> isSystemInDarkTheme()
    }
    FluffyTheme(darkTheme, appearance.dynamicColor && !amoled, amoled, content)
}

/** Explicit appearance for isolated previews; the normal entry point uses saved preferences. */
@Composable
internal fun FluffyTheme(darkTheme: Boolean, dynamicColor: Boolean, amoled: Boolean = false, content: @Composable () -> Unit) {
    ProductTheme(darkTheme = darkTheme, dynamicColor = dynamicColor, amoled = amoled, content = content)
}

object FluffySpacing {
    val xSmall = ProductTokens.Spacing.Xxs
    val small = ProductTokens.Spacing.Sm
    val medium = ProductTokens.Spacing.Md
    val large = ProductTokens.Spacing.Lg
    val xLarge = ProductTokens.Spacing.Section
    val xxLarge = ProductTokens.Spacing.Screen
}
