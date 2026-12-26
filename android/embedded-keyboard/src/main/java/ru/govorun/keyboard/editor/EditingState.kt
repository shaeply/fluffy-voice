// SPDX-License-Identifier: GPL-3.0-only
package ru.govorun.keyboard.editor

/** Selection state for one field. Offsets are supplied by its InputConnection. */
internal class EditingState {
    var selection: Pair<Int, Int>? = null
        private set

    fun reset() {
        selection = null
    }

    fun observeSelection(start: Int, end: Int): Boolean {
        val next = if (start >= 0 && end >= 0 && start != end) start to end else null
        val changed = selection != next
        selection = next
        return changed
    }

    fun noteKey() {
        selection = null
    }
}
