package com.govorun.lite.ui.home

import androidx.compose.runtime.Composable
import com.govorun.lite.ui.settings.AboutVersionRow

@Composable
internal fun rememberKeyboardHomeUpdateCard(
    onOpenAbout: () -> Unit,
): (@Composable () -> Unit)? = null

@Composable
internal fun KeyboardAboutVersionRow(version: String) = AboutVersionRow(version)
