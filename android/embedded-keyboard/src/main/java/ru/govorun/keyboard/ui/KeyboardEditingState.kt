// SPDX-License-Identifier: GPL-3.0-only
package ru.govorun.keyboard.ui

import ru.govorun.keyboard.suggestions.canUseSystemDictionary
import android.view.inputmethod.EditorInfo
import ru.govorun.keyboard.dictation.canRestoreDictation
import ru.govorun.keyboard.dictation.canSwipeWhileFinishing
import ru.govorun.keyboard.editor.*
import ru.govorun.keyboard.*

internal fun KeyboardService.restoreSelectionForTextEdit(info: EditorInfo?) {
    if (privateMode || !isKeyboardToolTextField(info)) return
    // After the panel resizes, some editors restart with the previous caret in EditorInfo.
    val range = currentInputConnection?.let(::editorSelection)
    observeSelectionForTextEdit(range?.first ?: info?.initialSelStart ?: -1, range?.second ?: info?.initialSelEnd ?: -1)
}

internal fun KeyboardService.observeSelectionForTextEdit(start: Int, end: Int): Boolean {
    return editing.observeSelection(start, end)
}

/** Manual input tracking existed for edit offers; the offers are gone, actions stay no-ops. */
internal fun KeyboardService.startManualEdit() {
}

internal fun KeyboardService.noteManualEdit(value: String, connection: android.view.inputmethod.InputConnection) {
    editing.noteKey()
}

internal fun KeyboardService.continueTypingEdit(delta: Int, caret: Int?) {
}

internal fun KeyboardService.scheduleTypedRefresh() {
    if (!pendingTypedSuggestions && !backspace.needsRapidConfirmation) return
    main.removeCallbacks(refreshTyped)
    main.postDelayed(refreshTyped, 60)
}

internal fun KeyboardService.observeTypedParagraph(around: android.view.inputmethod.SurroundingText?) {
}

internal fun KeyboardService.refreshBar() {
    if (!headerInitialized || !surfaceInitialized) return
    val shortBottom = KeyboardGeometry.landscape(resources)
    val compactUndocked = compactDockIsMovable(shortBottom)
    val floating = surface.compact && (compactUndocked || shortBottom)
    if (header.setFloatingDock(floating, compactUndocked, shortBottom)) {
        root.requestApplyInsets()
    }
    val p = Appearance.palette(this)
    val redrawKeys = renderedPalette != p
    renderedPalette = p
    keyboardWindowBackground(root, p, surface.compact, floating)
    val show = Appearance.prefs(this).getBoolean(KeyboardPreferences.SUGGESTIONS, true)
    syncClipboard(p)
    header.setLocalAction(editorAction)
    header.inlineAutofill.show(inlineAutofillSuggestions)
    val recovery = (RecoveryText.text.isNotEmpty() || canRestoreDictation()) && !password
    val canShowDictionaryAction = show && visible && !surface.compact && !surface.numeric && !surface.emoji &&
        canUseSystemDictionary() && !voice.active && !recovery
    val dictionaryWord = suggestions.offer.dictionaryWord?.takeIf { canShowDictionaryAction && it.revision == revision }
    if (canShowDictionaryAction &&
        Appearance.prefs(this).getBoolean(KeyboardPreferences.TYPED_SUGGESTIONS, true) &&
        backspace.supportsWords(currentInputEditorInfo, password)) {
        inlineSpellingLanguage = if (surface.russian) "ru" else "en"
    } else inlineSpellingLanguage = null
    header.render(p, if (show) suggestions.offer.words else emptyList(),
        if (privateMode && status == "Готово") "Приватное поле" else status, voice.phase, password || surface.numeric,
        recovery, surface.compact, suggestions.offer.alternateSpelling, suggestions.offer.recommendation,
        canSwipeWhileFinishing(), suggestions.offer.swipeAlternatives,
        dictionaryWord = dictionaryWord?.text, showAddWord = dictionaryWord?.showDirectly == true)
    voice.updateVolumeAvailability(header.canStartVolumeHold())
    window.window?.let { w ->
        configureKeyboardWindow(w, p.background, header.floating)
    }
    val action = compactEditorAction(currentInputEditorInfo, voice.active)
    val actionChanged = surface.enterAction != action
    surface.enterAction = action
    if (redrawKeys || actionChanged) surface.invalidate()
}
