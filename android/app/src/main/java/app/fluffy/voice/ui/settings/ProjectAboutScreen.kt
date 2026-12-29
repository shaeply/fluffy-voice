package app.fluffy.voice.ui.settings

import android.os.SystemClock
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Regular
import com.adamglin.phosphoricons.regular.Code
import com.adamglin.phosphoricons.regular.Copy
import com.adamglin.phosphoricons.regular.GithubLogo
import com.adamglin.phosphoricons.regular.Gavel
import com.adamglin.phosphoricons.regular.Heart
import com.adamglin.phosphoricons.regular.User
import app.fluffy.voice.BuildConfig
import app.fluffy.voice.R
import app.fluffy.voice.model.settings.SettingsChange
import app.fluffy.voice.model.settings.BirdClipboardMode
import app.fluffy.voice.ui.AppBuildIdentity
import app.fluffy.voice.ui.LicenseCatalog
import com.product.ui.ProductDivider
import com.product.ui.ProductSettingsScaffold
import com.product.ui.ProductTokens
import com.product.ui.SettingsInfoRow
import com.product.ui.SettingsLinkRow
import com.product.ui.SettingsSection
import com.product.ui.productSettingsPadding
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun ProjectAboutScreen(
    state: SettingsUiState,
    onBack: () -> Unit,
    onEvent: (SettingsEvent) -> Unit,
) {
    val version = AppBuildIdentity.settingsValue(BuildConfig.VERSION_NAME)
    val context = LocalContext.current
    LaunchedEffect(Unit) { withContext(Dispatchers.IO) { LicenseCatalog(context.applicationContext.assets).documents() } }
    ProductSettingsScaffold(title = stringResource(R.string.about_title), onBack = onBack) { innerPadding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(innerPadding)
                .verticalScroll(rememberScrollState()).padding(productSettingsPadding()),
            verticalArrangement = Arrangement.spacedBy(ProductTokens.Settings.GroupGap),
        ) {
            AboutVersionRow(version)
            SettingsSection("Ссылки") {
                SettingsLinkRow(
                    PhosphorIcons.Regular.GithubLogo,
                    stringResource(R.string.about_action_github_title),
                    stringResource(R.string.about_action_github_sub),
                    onClick = { onEvent(SettingsEvent.OpenSource) },
                )
                ProductDivider()
                SettingsLinkRow(
                    PhosphorIcons.Regular.Gavel,
                    stringResource(R.string.about_action_licenses_title),
                    stringResource(R.string.about_action_licenses_sub),
                    onClick = { onEvent(SettingsEvent.OpenLicenses) },
                )
            }
            SettingsSection("Автор и благодарности") {
                SettingsInfoRow(
                    PhosphorIcons.Regular.User,
                    stringResource(R.string.about_author_title),
                    stringResource(R.string.about_author_body),
                )
                ProductDivider()
                SettingsInfoRow(
                    PhosphorIcons.Regular.Heart,
                    stringResource(R.string.about_thanks_title),
                    stringResource(R.string.about_thanks_body),
                )
                ProductDivider()
                SettingsInfoRow(
                    PhosphorIcons.Regular.Code,
                    "Открытые проекты",
                    "GigaAM v4, Silero VAD и sherpa-onnx.",
                )
            }
        }
    }
}

@Composable
internal fun AboutVersionRow(version: String) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = ProductTokens.Settings.RowInset),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(ProductTokens.Spacing.Screen),
    ) {
        Box(
            Modifier
                .size(72.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(colorResource(R.color.ic_launcher_background)),
            contentAlignment = Alignment.Center,
        ) {
            // The adaptive foreground is drawn for a 108 dp canvas with a 72 dp safe zone, so it is scaled by 1.5.
            Image(painterResource(R.drawable.ic_launcher_foreground), contentDescription = null, modifier = Modifier.requiredSize(108.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.about_app_name), style = MaterialTheme.typography.headlineLarge)
            Text(stringResource(R.string.about_version_fmt, version),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("Голосовой ввод для Android.",
                Modifier.padding(top = ProductTokens.Spacing.Sm),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
