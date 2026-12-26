// SPDX-License-Identifier: GPL-3.0-only
package ru.govorun.keyboard.ui

import android.view.*
import android.view.View.VISIBLE
import android.widget.*
import ru.govorun.keyboard.KeyboardHeader

internal fun KeyboardHeader.resetTools() {
    panelMenu.dismiss()
    commandBar.reset()
}

internal fun KeyboardHeader.disposeTools() {
    timer.removeCallbacks(clearNotice)
    noticeMessage = null
    commandBar.close()
}

internal fun KeyboardHeader.showNotice(message: String) {
    noticeMessage = message
    updateVoiceControls()
    timer.removeCallbacks(clearNotice)
    timer.postDelayed(clearNotice, noticeWindow.timeoutMillis())
}


internal fun KeyboardHeader.birdX(widthUnits: Float): Float = widthUnits - birdSlot - compactEdge

internal fun KeyboardHeader.compactTop() = if (compactPanel.active) 0 else ((parent as? View)?.paddingBottom ?: 0) / 2

internal fun KeyboardHeader.compactRowTop() = compactTop() + if (inlineAutofill.visibility == VISIBLE) rowHeight else 0
