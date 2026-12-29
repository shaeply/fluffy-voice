package app.fluffy.voice.ui.onboarding

import android.os.Build
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import com.product.ui.SettingsMessageCard
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import app.fluffy.voice.R

@Composable
internal fun DictationSurfaceStep(state: OnboardingState) = OnboardingPage {
    val nextSetup = state.nextSurfaceSetup
    OnboardingHero("Плавающая кнопка", null)
    SettingsMessageCard(
        ImageVector.vectorResource(R.drawable.ic_bird_24),
        nextSetup?.title ?: "Способ ввода подключён",
    ) {
        nextSetup?.detail?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
        if (nextSetup == SurfaceSetup.ACCESSIBILITY && Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            Text(stringResource(R.string.onb_surface_bird_android12_note), style = MaterialTheme.typography.bodyMedium)
        }
    }
}
