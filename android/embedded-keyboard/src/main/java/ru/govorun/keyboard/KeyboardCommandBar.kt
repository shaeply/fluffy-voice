// SPDX-License-Identifier: GPL-3.0-only
package ru.govorun.keyboard

import android.content.Context
import android.content.SharedPreferences
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import com.product.ui.ProductTokens
import kotlin.math.roundToInt

class KeyboardToolActions internal constructor(
    internal val clipboardAvailable: () -> Boolean = { false },
    internal val clipboard: () -> Unit = {},
    internal val canAddDictationTerm: () -> Boolean = { false },
    internal val addDictationTerm: () -> Unit = {},
)

internal enum class KeyboardCommand(val label: Int, val icon: Int) {
    CLIPBOARD(R.string.keyboard_clipboard, R.drawable.ic_keyboard_clipboard),
    COMPACT(R.string.keyboard_compact_panel, R.drawable.ic_keyboard),
    SETTINGS(R.string.keyboard_command_settings, R.drawable.ic_keyboard_settings),
    DICTATION_DICTIONARY(R.string.keyboard_add_dictation_term, com.product.ui.R.drawable.ic_dict_tile);

    companion object {
        const val ORDER = "keyboard_command_order"
    }
}

internal enum class KeyboardCommandPosition(val label: Int, val gravity: Int) {
    START(R.string.keyboard_command_align_start, Gravity.START),
    CENTER(R.string.keyboard_command_align_center, Gravity.CENTER_HORIZONTAL),
    END(R.string.keyboard_command_align_end, Gravity.END),
}

internal data class KeyboardCommandLayout(
    val order: List<String>,
    val hidden: Set<String>,
    val position: KeyboardCommandPosition,
) {
    val commands get() = order.mapNotNull { key -> KeyboardCommand.entries.firstOrNull { it.name == key } }
    val visible get() = commands.filterNot { it.name in hidden }

    fun show(command: KeyboardCommand) =
        copy(order = (order - command.name) + command.name, hidden = hidden - command.name)
    fun hide(command: KeyboardCommand) = copy(hidden = hidden + command.name)

    fun items(): List<KeyboardCommand> {
        val active = visible
        val byKey = active.associateBy(KeyboardCommand::name)
        return (order.mapNotNull(byKey::get) + active).distinct()
    }

    fun move(active: List<KeyboardCommand>, from: Int, to: Int): KeyboardCommandLayout {
        if (from !in active.indices || to !in active.indices || from == to) return this
        val reordered = active.map(KeyboardCommand::name).toMutableList()
        reordered.add(to, reordered.removeAt(from))
        return copy(order = reordered + order.filterNot(reordered::contains))
    }

    fun write(editor: SharedPreferences.Editor) =
        editor.putString(KeyboardCommand.ORDER, order.joinToString(","))
            .putStringSet(HIDDEN, hidden).putString(POSITION, position.name)

    companion object {
        private const val HIDDEN = "keyboard_commands_hidden"
        private const val POSITION = "keyboard_commands_position"
        private val keys = listOf(KeyboardCommand.ORDER, HIDDEN, POSITION)
        fun isPreference(key: String?) = key in keys
        fun defaults() = KeyboardCommandLayout(KeyboardCommand.entries.map(KeyboardCommand::name),
            setOf(KeyboardCommand.DICTATION_DICTIONARY.name), KeyboardCommandPosition.CENTER)

        fun reset(editor: SharedPreferences.Editor) {
            keys.forEach { editor.remove(it) }
        }

        fun read(prefs: SharedPreferences): KeyboardCommandLayout {
            val saved = prefs.getString(KeyboardCommand.ORDER, null)
            val position = prefs.getString(POSITION, null)
            val keys = saved?.split(',').orEmpty().filter(String::isNotEmpty)
                .filterNot { it == "EDIT" || it.startsWith("style:") }
            return KeyboardCommandLayout(
                (keys + defaults().order).distinct(),
                readHidden(prefs, saved),
                KeyboardCommandPosition.entries.firstOrNull { it.name == position } ?: KeyboardCommandPosition.CENTER,
            )
        }

        private fun readHidden(prefs: SharedPreferences, savedOrder: String?): Set<String> {
            val savedKeys = savedOrder?.split(',').orEmpty()
            val command = KeyboardCommand.DICTATION_DICTIONARY.name
            val storedHidden = prefs.getStringSet(HIDDEN, null).orEmpty()
            val hidden = if (command in savedKeys) storedHidden else storedHidden + command
            return hidden - "EDIT"
        }
    }
}

internal class KeyboardCommandBar(
    context: Context,
    private val actions: KeyboardToolActions,
    settings: () -> Unit,
    toggleMode: () -> Unit,
    openModes: (View) -> Boolean,
    private val onModeChanged: () -> Unit,
) : FrameLayout(context) {
    private var manuallyOpen = false
    val open get() = manuallyOpen
    private var palette = Appearance.palette(context)
    private val dp = resources.displayMetrics.density

    private val commandRow = LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL }
    private val commandStrip = HorizontalScrollView(context).apply {
        isFillViewport = true
        isHorizontalScrollBarEnabled = false
        overScrollMode = OVER_SCROLL_NEVER
        addView(commandRow, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.MATCH_PARENT))
    }
    private val clipboardButton = KeyboardIcons.headerButton(context, KeyboardCommand.CLIPBOARD.icon,
        context.getString(R.string.keyboard_clipboard), actions.clipboard)
    private val collapseButton = KeyboardIcons.headerButton(context, KeyboardCommand.COMPACT.icon,
        context.getString(R.string.keyboard_fold_action)) {}.apply {
        setOnClickListener { toggleMode() }
        setOnLongClickListener(openModes)
    }
    private val settingsButton = KeyboardIcons.headerButton(context, KeyboardCommand.SETTINGS.icon,
        context.getString(R.string.keyboard_command_settings), settings)
    private val dictionaryButton = KeyboardIcons.headerButton(context, KeyboardCommand.DICTATION_DICTIONARY.icon,
        context.getString(R.string.keyboard_add_dictation_term), actions.addDictationTerm).apply { tooltipText = contentDescription }
    private val buttons = mapOf(
        KeyboardCommand.CLIPBOARD to clipboardButton,
        KeyboardCommand.COMPACT to collapseButton,
        KeyboardCommand.SETTINGS to settingsButton,
        KeyboardCommand.DICTATION_DICTIONARY to dictionaryButton,
    )
    private var commandLayout: KeyboardCommandLayout? = null
    private val prefs = Appearance.prefs(context)
    val hasCommands get() = KeyboardCommandLayout.read(prefs).visible.isNotEmpty()
    private var tinted = false

    init {
        addView(commandStrip, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        buttons.values.forEach { it.background = null }
        refreshOrder()
        visibility = GONE
    }

    /** The history action occupies one side. Balance the other side while all commands still fit. */
    fun viewportWidth(availableDp: Float, actionDp: Float): Float {
        if (commandLayout?.position != KeyboardCommandPosition.CENTER) return availableDp
        val freeDp = (availableDp - commandRow.minimumWidth / dp).coerceAtLeast(0f)
        return availableDp - minOf(actionDp, freeDp)
    }

    fun toggle() {
        if (open) {
            reset()
        } else {
            manuallyOpen = true
            onModeChanged()
        }
    }

    fun reset() {
        val wasOpen = open
        manuallyOpen = false
        if (wasOpen) onModeChanged()
    }

    fun close() = reset()

    fun update(available: Boolean, p: Palette) {
        val clipboardAllowed = available && actions.clipboardAvailable()
        if (!open) return
        val retint = !tinted || p != palette
        if (retint) {
            palette = p
            tinted = true
            buttons.values.forEach { KeyboardIcons.tintHeaderButton(it, p.muted) }
        }
        refreshOrder()
        clipboardButton.isEnabled = clipboardAllowed
        clipboardButton.alpha = if (clipboardAllowed) 1f else .38f
        val dictionaryAllowed = available && actions.canAddDictationTerm()
        dictionaryButton.isEnabled = dictionaryAllowed
        dictionaryButton.alpha = if (dictionaryAllowed) 1f else .38f
    }

    private fun refreshOrder() {
        val layout = KeyboardCommandLayout.read(prefs)
        if (layout == commandLayout && !tinted) return
        commandLayout = layout
        val active = layout.items()
        val slot = (ProductTokens.Size.TouchTarget.value * dp).roundToInt()
        commandRow.minimumWidth = slot * active.size
        commandRow.gravity = Gravity.CENTER_VERTICAL or layout.position.gravity
        commandRow.removeAllViews()
        for (command in active) {
            commandRow.addView(buttons.getValue(command), LinearLayout.LayoutParams(slot, LayoutParams.MATCH_PARENT))
        }
        commandStrip.scrollTo(0, 0)
    }
}
