package com.govorun.lite.ui.home

import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Regular
import com.product.ui.ProductTokens

@Composable
internal fun HomeNoticeCard(
    title: String,
    text: String,
    action: String?,
    onAction: () -> Unit,
    icon: ImageVector,
    onClose: () -> Unit,
) {
    com.product.ui.SettingsMessageCard(icon, title, trailing = {
        IconButton(onClick = onClose) {
            Icon(PhosphorIcons.Regular.X, "Закрыть «$title»", Modifier.size(ProductTokens.Size.TopBarActionIcon))
        }
    }) {
        if (text.isNotBlank()) Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (action != null) TextButton(onClick = onAction) { Text(action) }
    }
}
