package app.fluffy.voice.api

import android.graphics.drawable.Drawable
import android.os.Bundle
import android.widget.ImageView
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.fluffy.voice.diagnostics.AppLifecycleDiagnostics
import app.fluffy.voice.R
import app.fluffy.voice.ui.design.FluffyTheme
import app.fluffy.voice.ui.settings.VolumeKeyRecoveryRow
import app.fluffy.voice.util.AccessibilityHelper
import com.product.ui.ProductDivider
import com.product.ui.ProductScaffold
import com.product.ui.ProductTokens
import com.product.ui.SettingsInfoRow
import com.product.ui.SettingsSection
import com.product.ui.SettingsSwitchRow
import com.product.ui.productScreenPadding

class AuthorizedAppsActivity : ComponentActivity() {
    private var apps by mutableStateOf<List<ApprovedApp>>(emptyList())
    private var serviceEnabled by mutableStateOf(false)
    private val highlightPackage: String? = intent?.getStringExtra(RecognitionApi.EXTRA_PACKAGE_NAME)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            FluffyTheme {
                val serviceConnected by AppLifecycleDiagnostics.serviceConnected.collectAsStateWithLifecycle()
                AuthorizedAppsScreen(
                    apps = apps,
                    serviceEnabled = serviceEnabled,
                    serviceConnected = serviceConnected,
                    highlightPackage = highlightPackage,
                    onOpenAccessibility = { AccessibilityHelper.openAccessibilitySettings(this) },
                    onBack = ::finish,
                    onRevoke = ::revoke,
                    onVolumeKey = ::setVolumeKey,
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    private fun refresh() {
        serviceEnabled = AccessibilityHelper.isLiteServiceEnabled(this)
        val resolver = CallerIdentityResolver(this)
        val store = RecognitionAuthorizationStore(this)
        apps = store.approvedPackages().map { packageName ->
            val identity = resolver.resolveInstalled(packageName)
            ApprovedApp(
                label = identity?.label ?: packageName,
                packageName = packageName,
                icon = runCatching {
                    packageManager.getApplicationIcon(packageName)
                }.getOrNull(),
                recognition = store.scopes(packageName) and RecognitionApi.SCOPE_LOCAL_RECOGNITION != 0,
                echo = false,
                volumeKey = store.scopes(packageName) and RecognitionApi.SCOPE_VOLUME_KEY != 0,
            )
        }
    }

    private fun setVolumeKey(packageName: String, enabled: Boolean) {
        RecognitionApiControl.setVolumeKey(this, packageName, enabled)
        refresh()
    }

    private fun revoke(packageName: String) {
        RecognitionApiControl.revoke(this, packageName)
        refresh()
    }
}

private data class ApprovedApp(
    val label: String,
    val packageName: String,
    val icon: Drawable?,
    val recognition: Boolean = true,
    /** Fluffy Эхо: the one app that may record by the volume key on the lock screen. */
    val echo: Boolean = false,
    val volumeKey: Boolean = false,
)

@Composable
private fun AuthorizedAppsScreen(
    apps: List<ApprovedApp>,
    serviceEnabled: Boolean,
    serviceConnected: Boolean,
    highlightPackage: String?,
    onOpenAccessibility: () -> Unit,
    onBack: () -> Unit,
    onRevoke: (String) -> Unit,
    onVolumeKey: (String, Boolean) -> Unit,
) {
    ProductScaffold(
        title = "API для приложений",
        onBack = onBack,
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(innerPadding),
            contentPadding = productScreenPadding(),
            verticalArrangement = Arrangement.spacedBy(ProductTokens.Spacing.Md),
        ) {
            item {
                SettingsSection("Для разработчиков") {
                    SettingsInfoRow(
                        title = "Recognition API v3",
                        summary = "Стороннее приложение передаёт Fluffy голос по Binder и получает распознанный текст. Распознавание выполняется на устройстве (GigaAM), аудио не сохраняется и никуда не отправляется. Текст вашей обычной диктовки в API не попадает.",
                    )
                    ProductDivider()
                    SettingsInfoRow(
                        title = "Только локальное распознавание",
                        summary = "Распознавание выполняется только на этом устройстве, интернет и аккаунт не нужны. Если Fluffy записывает вашу диктовку, она всегда имеет приоритет над запросом приложения.",
                    )
                }
            }
            item {
                SettingsSection("Разрешённые приложения") {
                    if (apps.isEmpty()) {
                        SettingsInfoRow(
                            title = "Доступ пока никому не предоставлен",
                            summary = "Приложения появятся здесь после того, как вы подтвердите их запрос в Fluffy.",
                        )
                    } else {
                        apps.forEachIndexed { index, app ->
                            if (index > 0) ProductDivider()
                            ApprovedAppRow(app, highlight = app.packageName == highlightPackage) {
                                onRevoke(app.packageName)
                            }
                            if (app.echo) {
                                val keyUnavailable = app.volumeKey && !(serviceEnabled && serviceConnected)
                                SettingsSwitchRow(
                                    title = "Запись кнопкой «−» на заблокированном экране",
                                    summary = if (keyUnavailable) "Удержание сейчас недоступно"
                                        else "Удерживайте «−», чтобы записать заметку в Эхо. Отпустите, чтобы сохранить.",
                                    checked = app.volumeKey,
                                    onCheckedChange = { onVolumeKey(app.packageName, it) },
                                )
                                if (keyUnavailable) VolumeKeyRecoveryRow(serviceEnabled, onOpenAccessibility)
                            }
                        }
                    }
                }
            }
            item {
                SettingsSection("Безопасность") {
                    SettingsInfoRow(
                        title = "Вы подтверждаете каждое приложение",
                        summary = "Fluffy связывает разрешение с пакетом и подписью приложения. Доступ можно отозвать здесь в любой момент.",
                    )
                }
            }
        }
    }
}

@Composable
private fun ApprovedAppRow(
    app: ApprovedApp,
    highlight: Boolean = false,
    onRevoke: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = ProductTokens.Size.Row)
            .then(
                if (highlight) {
                    Modifier.background(MaterialTheme.colorScheme.secondaryContainer)
                } else {
                    Modifier
                }
            )
            .padding(
                horizontal = ProductTokens.Spacing.Section,
                vertical = ProductTokens.Spacing.Md,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AndroidView(
            factory = { ImageView(it) },
            update = { it.setImageDrawable(app.icon) },
            modifier = Modifier.size(32.dp),
        )
        Spacer(Modifier.width(ProductTokens.Spacing.Lg))
        Column(modifier = Modifier.weight(1f)) {
            Text(app.label, style = MaterialTheme.typography.bodyMedium)
            Text(
                app.packageName,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (app.recognition) Text(
                "Локальное распознавание",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        TextButton(onClick = onRevoke) {
            Text("Отозвать")
        }
    }
}
