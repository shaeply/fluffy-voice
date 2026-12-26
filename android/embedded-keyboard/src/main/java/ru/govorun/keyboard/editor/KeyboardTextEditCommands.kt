// SPDX-License-Identifier: GPL-3.0-only
package ru.govorun.keyboard.editor

import android.text.InputType
import ru.govorun.keyboard.KeyboardService
import ru.govorun.keyboard.R

internal fun KeyboardService.canUseClipboard(): Boolean = canUseTextTools() && !surface.compact

internal fun KeyboardService.canUseTextTools(): Boolean =
    visible && surfaceInitialized && !surface.numeric && !surface.emoji &&
        !privateMode && !voice.active && currentInputEditorInfo?.inputType?.and(InputType.TYPE_MASK_CLASS) == InputType.TYPE_CLASS_TEXT

internal fun KeyboardService.pasteClipboard(text: String): Boolean {
    val connection = currentInputConnection ?: return false
    if (!canUseClipboard() || !backspace.release(connection)) return false
    if (!connection.commitText(text, 1)) return false
    afterToolEdit()
    return true
}

internal fun KeyboardService.afterToolEdit() {
    editing.reset()
    clearEditorAction()
    historyLearning.discardPending()
    dictationEditor.forgetInsertion()
    resetCorrectionHistory()
    revision++; spaceTap = null; gestures.expectedSelection.reset(); pendingTypedSuggestions = false
    clearSlate(); refreshCase()
}

internal fun KeyboardService.playKeySound(value: String) {
    if (headerInitialized && header.playedCompactKeyOnContact(value)) return
    if (surfaceInitialized) surface.pressSounds.activate(value) else playKeyboardKeySound(value)
}
