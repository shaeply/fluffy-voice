// SPDX-License-Identifier: GPL-3.0-only
package ru.govorun.keyboard.ui

import android.view.*
import ru.govorun.keyboard.KeyboardHeader

internal fun KeyboardHeader.togglePanelMode() {
    if (recordingBar.dropAnimating) return
    commandBar.reset()
    compact()
    if (compactMode) setFloatingCollapsed(false)
}

internal fun KeyboardHeader.showPanelModeMenu(anchor: View): Boolean {
    if (recordingBar.dropAnimating) return false
    val current = when {
        !compactMode -> KeyboardPanelMode.FULL
        floatingDock.movable -> KeyboardPanelMode.FLOATING
        else -> KeyboardPanelMode.COMPACT
    }
    return panelMenu.show(anchor, current, beside = floatingVertical && compactMode)
}

internal fun KeyboardHeader.selectPanelMode(mode: KeyboardPanelMode) {
    if (recordingBar.dropAnimating) return
    if (mode == KeyboardPanelMode.FULL) {
        if (compactMode) togglePanelMode()
    } else {
        val movable = mode == KeyboardPanelMode.FLOATING
        if (!movable && floatingDock.movable) floatingDock.rememberNearestBottomSlot()
        if (!compactMode || movable != floatingDock.movable) changeCompactDock(movable)
        if (!compactMode) {
            commandBar.reset()
            compact()
        }
        if (movable) setFloatingCollapsed(false)
    }
}
