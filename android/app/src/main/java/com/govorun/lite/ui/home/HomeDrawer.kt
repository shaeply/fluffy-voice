package com.govorun.lite.ui.home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.selection.toggleable
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import com.product.ui.pageBackdrop
import com.product.ui.ProductAlertDialog
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DrawerValue
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.material3.Icon
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Regular
import com.adamglin.phosphoricons.regular.Gear
import com.adamglin.phosphoricons.regular.SquaresFour
import com.adamglin.phosphoricons.regular.Star
import kotlinx.coroutines.launch

@Composable
internal fun HomeDrawerLayout(
    onEvent: (HomeEvent) -> Unit,
    content: @Composable (openDrawer: () -> Unit) -> Unit,
) {
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    androidx.activity.compose.BackHandler(drawerState.isOpen) { scope.launch { drawerState.close() } }
    val navigate: (HomeEvent) -> Unit = { event ->
        scope.launch {
            drawerState.close()
            onEvent(event)
        }
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            ModalDrawerSheet(
                drawerContainerColor = MaterialTheme.colorScheme.pageBackdrop,
                modifier = Modifier.width(300.dp).fillMaxHeight(),
            ) {
                Column(Modifier.fillMaxHeight()) {
                    Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                        DrawerHeader()
                        DrawerItem(PhosphorIcons.Regular.Star, "Оставить отзыв") { navigate(HomeEvent.OpenReview) }
                    }
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp),
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = .45f),
                    )
                    DrawerItem(PhosphorIcons.Regular.Gear, "Настройки") { navigate(HomeEvent.OpenSettings) }
                    Spacer(Modifier.height(16.dp))
                }
            }
        },
    ) {
        content { scope.launch { drawerState.open() } }
    }
}

@Composable
private fun DrawerHeader() {
    Text(
        "Говорун", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Normal,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 24.dp, end = 20.dp, top = 16.dp, bottom = 16.dp).semantics { heading() },
    )
}

@Composable
private fun DrawerItem(
    icon: ImageVector,
    title: String,
    trailing: (@Composable () -> Unit)? = null,
    checked: Boolean? = null,
    notice: String? = null,
    onClick: () -> Unit,
) {
    val interaction = if (checked == null) null else remember { MutableInteractionSource() }
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp)
            .clip(CircleShape)
            .semantics { if (notice != null) stateDescription = notice }
            .then(if (checked == null) Modifier.clickable(onClick = onClick)
                else Modifier.toggleable(checked, interactionSource = interaction, indication = null,
                    role = androidx.compose.ui.semantics.Role.Switch, onValueChange = { onClick() }))
            .heightIn(min = 48.dp)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
        Text(title, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        if (checked == null) trailing?.invoke()
        else Switch(checked = checked, onCheckedChange = null, interactionSource = interaction)
    }
}
