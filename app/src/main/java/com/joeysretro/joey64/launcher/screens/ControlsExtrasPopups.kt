package com.joeysretro.joey64.launcher.screens

import android.view.KeyEvent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.unit.dp
import androidx.compose.ui.res.stringResource
import com.joeysretro.joey64.R
import com.joeysretro.joey64.launcher.text.Words
import com.joeysretro.joey64.launcher.text.rememberWords
import com.joeysretro.joey64.controls.ControlsEditor
import com.joeysretro.joey64.controls.Hotkeys
import com.joeysretro.joey64.controls.InputNames
import com.joeysretro.joey64.controls.LATCHABLE
import com.joeysretro.joey64.controls.Macro
import com.joeysretro.joey64.controls.MacroStep
import com.joeysretro.joey64.controls.N64Button
import com.joeysretro.joey64.controls.Profile
import com.joeysretro.joey64.controls.StickDir
import com.joeysretro.joey64.controls.TURBO_BUTTONS
import com.joeysretro.joey64.controls.TURBO_SPEEDS
import com.joeysretro.joey64.controls.fullLabel
import com.joeysretro.joey64.launcher.components.ButtonRow
import com.joeysretro.joey64.launcher.components.ControllerTextField
import com.joeysretro.joey64.launcher.components.DescriptionLine
import com.joeysretro.joey64.launcher.components.Hint
import com.joeysretro.joey64.launcher.components.JoeyButton
import com.joeysretro.joey64.launcher.components.JoeyDialog
import com.joeysretro.joey64.launcher.components.JoeyRow
import com.joeysretro.joey64.launcher.components.PopupDivider
import com.joeysretro.joey64.launcher.components.PopupNote
import com.joeysretro.joey64.launcher.components.PopupTitle
import com.joeysretro.joey64.launcher.components.PopupWarnNote
import com.joeysretro.joey64.launcher.components.SectionLabel
import com.joeysretro.joey64.launcher.components.initialFocus
import com.joeysretro.joey64.launcher.controls.CaptureInput
import com.joeysretro.joey64.launcher.theme.JoeyTheme

/*
 * Controls extras' popups (mockup, 2026-11-08; scratchpad
 * build_ctlextras.py / ctlextras_mock.png): Tap to hold (screen 2), Macros (4-6) and Profiles (7-9).
 * Each is opened from the Controls page and keeps its own steps; B steps back.
 */

/** Left / Right on a row: [onStep] with -1 or 1, on the down edge. */
private fun Modifier.sideways(enabled: Boolean = true, onStep: (Int) -> Unit) = onPreviewKeyEvent { e ->
    val n = e.nativeKeyEvent
    val step = when (n.keyCode) { KeyEvent.KEYCODE_DPAD_LEFT -> -1; KeyEvent.KEYCODE_DPAD_RIGHT -> 1; else -> 0 }
    if (step == 0 || !enabled) return@onPreviewKeyEvent false
    if (n.action == KeyEvent.ACTION_DOWN) onStep(step)
    true
}

/** The Macros popup's button name: "R3", "Hotkey + Y", Not set. */
internal fun macroKeyLabel(words: Words, m: Macro, xbox: Boolean = builtInXbox()): String {
    val k = m.key ?: return InputNames.notSet(words)
    return if (m.withHotkey) words.get(R.string.macro_key_with_hotkey, hotkeyKey(words, k, xbox)) else hotkeyKey(words, k, xbox)
}

// ---- Tap to hold (screen 2) ----

@Composable
internal fun TapToHoldPopup(player: Int, latch: Set<N64Button>, onSet: (Set<N64Button>) -> Unit, onDismiss: () -> Unit) {
    var focused by remember { mutableStateOf(LATCHABLE.firstOrNull { it in latch } ?: N64Button.A) }
    val words = rememberWords()
    JoeyDialog(onDismiss = onDismiss, hints = listOf(Hint("A", stringResource(R.string.hint_tick)), Hint("B", stringResource(R.string.hint_close))), width = 560.dp) {
        Column {
            PopupTitle(stringResource(R.string.extras_tap_title, player + 1), stringResource(R.string.extras_tap_subtitle))
            Row {
                for (col in listOf(LATCHABLE.take(5), LATCHABLE.drop(5))) Column(Modifier.weight(1f)) {
                    for (b in col) {
                        val on = b in latch
                        JoeyRow(b.fullLabel(words), Modifier.initialFocus(b == focused), leading = { _ -> TickBox(on) }, sideways = true,
                            onFocused = { if (it) focused = b }) { onSet(if (on) latch - b else latch + b) }
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
            val n = focused.fullLabel(words)
            DescriptionLine(n, stringResource(R.string.extras_tap_help, n))
        }
    }
}

// ---- Turbo (mockup 2026-11-08, scratchpad build_turbo.py, screen 2) ----

@Composable
internal fun TurboPopup(player: Int, turbo: Set<N64Button>, speed: Int, latch: Set<N64Button>,
                        onSet: (Set<N64Button>, Int) -> Unit, onDismiss: () -> Unit) {
    // null: the Speed row.
    var focused by remember { mutableStateOf<N64Button?>(TURBO_BUTTONS.firstOrNull { it in turbo && it !in latch } ?: TURBO_BUTTONS.firstOrNull { it !in latch }) }
    val words = rememberWords()
    JoeyDialog(onDismiss = onDismiss, hints = listOf(Hint("A", stringResource(R.string.hint_tick)), Hint("◀▶", stringResource(R.string.hint_change)),
        Hint("B", stringResource(R.string.hint_close))), width = 560.dp) {
        Column {
            PopupTitle(stringResource(R.string.turbo_title, player + 1), stringResource(R.string.turbo_subtitle))
            Row {
                for (col in listOf(TURBO_BUTTONS.take(5), TURBO_BUTTONS.drop(5))) Column(Modifier.weight(1f)) {
                    for (b in col) {
                        val held = b in latch
                        val on = b in turbo && !held
                        JoeyRow(b.fullLabel(words), Modifier.initialFocus(b == focused), value = if (held) stringResource(R.string.turbo_tap_to_hold_value) else null,
                            enabled = !held, leading = { _ -> Box(Modifier.alpha(if (held) 0.35f else 1f)) { TickBox(on) } }, sideways = true,
                            onFocused = { if (it) focused = b }) { if (!held) onSet(if (on) turbo - b else turbo + b, speed) }
                    }
                }
            }
            PopupDivider()
            val step: (Int) -> Unit = { by ->
                val i = (TURBO_SPEEDS.indexOf(speed).takeIf { it >= 0 } ?: TURBO_SPEEDS.indexOf(com.joeysretro.joey64.controls.DEFAULT_TURBO_SPEED)) + by
                onSet(turbo, TURBO_SPEEDS[i.coerceIn(0, TURBO_SPEEDS.lastIndex)])
            }
            // Every button on Tap to hold: nothing above can take the focus, so the popup starts here (code audit 4, D-L2).
            JoeyRow(stringResource(R.string.turbo_speed), Modifier.initialFocus(focused == null).sideways(onStep = step), detail = stringResource(R.string.turbo_speed_detail),
                value = stringResource(R.string.turbo_speed_value, speed), sideways = true,
                onFocused = { if (it) focused = null }) { }
            Spacer(Modifier.height(6.dp))
            val f = focused
            if (f == null) DescriptionLine(stringResource(R.string.turbo_speed), stringResource(R.string.turbo_speed_help))
            else {
                val n = f.fullLabel(words)
                DescriptionLine(n, stringResource(R.string.turbo_button_help, n, speed))
            }
        }
    }
}

// ---- Macros (screens 4-6) ----

private sealed interface MacroPage {
    data class List(val focus: Int = 0) : MacroPage
    data class Remove(val index: Int) : MacroPage
    data class Edit(val index: Int, val row: String = "name") : MacroPage
    data class Name(val index: Int) : MacroPage
    data class Button(val index: Int) : MacroPage
    data class Held(val index: Int) : MacroPage
    data class Step(val index: Int, val step: Int) : MacroPage
}

/** Player [player]'s macros: the list, a macro, a step. [onSet] saves the player's macros as they change. */
@Composable
internal fun MacrosPopup(player: Int, macros: List<Macro>, hotkeys: Hotkeys, onSet: (List<Macro>) -> Unit, onDismiss: () -> Unit,
                         xbox: Boolean = builtInXbox()) {
    var page by remember { mutableStateOf<MacroPage>(MacroPage.List()) }
    val words = rememberWords()
    fun setMacro(i: Int, m: Macro) = onSet(macros.toMutableList().also { it[i] = m })
    when (val p = page) {
        is MacroPage.List -> MacroList(player, macros, xbox, p.focus, onDismiss,
            onEdit = { i -> page = MacroPage.Edit(i) },
            onAdd = {
                onSet(macros + Macro(Macro.newName(words, macros)))
                page = MacroPage.Edit(macros.size)
            },
            onRemove = { i -> page = MacroPage.Remove(i) })
        is MacroPage.Remove -> {
            val m = macros.getOrNull(p.index) ?: run { page = MacroPage.List(); return }
            ResetTabPopup(stringResource(R.string.macro_remove_title, m.name), stringResource(R.string.macro_remove_text, macroKeyLabel(words, m, xbox)),
                stringResource(R.string.macro_keep_it), stringResource(R.string.macro_remove), { page = MacroPage.List(p.index) }) {
                onSet(macros.filterIndexed { i, _ -> i != p.index }); page = MacroPage.List((p.index - 1).coerceAtLeast(0))
            }
        }
        is MacroPage.Edit -> {
            val m = macros.getOrNull(p.index) ?: run { page = MacroPage.List(); return }
            MacroEditor(m, hotkeys, xbox, p.row, {
                    // A macro left with nothing set goes (a new one: back on Add a macro, where it was made).
                    if (m.blank) { onSet(macros.filterIndexed { i, _ -> i != p.index }); page = MacroPage.List(if (p.index >= macros.lastIndex) -1 else p.index) }
                    else page = MacroPage.List(p.index) },
                onName = { page = MacroPage.Name(p.index) }, onButton = { page = MacroPage.Button(p.index) },
                onHeld = { page = MacroPage.Held(p.index) },
                onStep = { s -> page = MacroPage.Step(p.index, s) },
                onAddStep = { setMacro(p.index, m.copy(steps = m.steps + MacroStep())); page = MacroPage.Step(p.index, m.steps.size) },
                onSet = { setMacro(p.index, it) })
        }
        is MacroPage.Name -> {
            val m = macros.getOrNull(p.index) ?: run { page = MacroPage.List(); return }
            NameEntryPopup(stringResource(R.string.macro_name), m.name, null, taken = { n -> macros.anyIndexed { i, o -> i != p.index && o.name.equals(n, ignoreCase = true) } },
                onDismiss = { page = MacroPage.Edit(p.index, "name") }) { n -> setMacro(p.index, m.copy(name = n)); page = MacroPage.Edit(p.index, "name") }
        }
        is MacroPage.Button -> {
            val m = macros.getOrNull(p.index) ?: run { page = MacroPage.List(); return }
            MacroButtonPopup(m, hotkeys, xbox) { code, withHotkey ->
                if (code != null) setMacro(p.index, m.copy(key = code, withHotkey = withHotkey))
                page = MacroPage.Edit(p.index, "button")
            }
        }
        is MacroPage.Held -> {
            val m = macros.getOrNull(p.index) ?: run { page = MacroPage.List(); return }
            ChoicePopup(stringResource(R.string.macro_while_held), null, listOf(
                Choice(stringResource(R.string.macro_once), stringResource(R.string.macro_once_detail), !m.repeat),
                Choice(stringResource(R.string.macro_repeat), stringResource(R.string.macro_repeat_detail), m.repeat),
            ), { page = MacroPage.Edit(p.index, "held") }) { i -> setMacro(p.index, m.copy(repeat = i == 1)); page = MacroPage.Edit(p.index, "held") }
        }
        is MacroPage.Step -> {
            val m = macros.getOrNull(p.index)
            val s = m?.steps?.getOrNull(p.step) ?: run { page = MacroPage.Edit(p.index); return }
            StepPopup(p.step, s, { page = MacroPage.Edit(p.index, "s${p.step}") }) { ns ->
                setMacro(p.index, m.copy(steps = m.steps.toMutableList().also { it[p.step] = ns }))
            }
        }
    }
}

private inline fun <T> List<T>.anyIndexed(pred: (Int, T) -> Boolean): Boolean { forEachIndexed { i, t -> if (pred(i, t)) return true }; return false }

@Composable
private fun MacroList(player: Int, macros: List<Macro>, xbox: Boolean, focus: Int, onDismiss: () -> Unit, onEdit: (Int) -> Unit, onAdd: () -> Unit, onRemove: (Int) -> Unit) {
    var focused by remember { mutableIntStateOf(if (macros.isEmpty() || focus < 0) -1 else focus.coerceIn(0, macros.lastIndex)) }
    val words = rememberWords()
    val hClose = Hint("B", stringResource(R.string.hint_close))
    val hEdit = Hint("A", stringResource(R.string.extras_hint_edit))
    val hRemove = Hint("X", stringResource(R.string.hint_remove))
    val hSelect = Hint("A", stringResource(R.string.hint_select))
    JoeyDialog(onDismiss = onDismiss, width = 520.dp,
        hints = if (focused >= 0) listOf(hEdit, hRemove, hClose) else listOf(hSelect, hClose),
        onPadButton = { code -> if (code == KeyEvent.KEYCODE_BUTTON_X && focused >= 0) onRemove(focused) }) {
        Column(Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState())) {
            PopupTitle(stringResource(R.string.macro_list_title, player + 1), stringResource(R.string.macro_list_subtitle))
            macros.forEachIndexed { i, m ->
                JoeyRow(m.name, Modifier.initialFocus(i == focused), detail = m.summary(words), value = macroKeyLabel(words, m, xbox), sideways = true,
                    onFocused = { if (it) focused = i }) { onEdit(i) }
            }
            if (macros.size < Macro.MAX) JoeyRow(stringResource(R.string.macro_add), Modifier.initialFocus(focused < 0), value = "›", sideways = true,
                onFocused = { if (it) focused = -1 }, onClick = onAdd)
            else PopupNote(stringResource(R.string.macro_max, Macro.MAX))
        }
    }
}

@Composable
private fun MacroEditor(m: Macro, hotkeys: Hotkeys, xbox: Boolean, startRow: String, onDismiss: () -> Unit, onName: () -> Unit, onButton: () -> Unit,
                        onHeld: () -> Unit, onStep: (Int) -> Unit, onAddStep: () -> Unit, onSet: (Macro) -> Unit) {
    var row by remember { mutableStateOf(startRow) }
    val c = JoeyTheme.colors
    val words = rememberWords()
    val stepRow = row.startsWith("s") && row.drop(1).toIntOrNull() != null
    val stepIdx = if (stepRow) row.drop(1).toInt() else -1
    fun time(i: Int, d: Int) {
        val s = m.steps.getOrNull(i) ?: return
        onSet(m.copy(steps = m.steps.toMutableList().also { it[i] = s.copy(frames = (s.frames + d).coerceIn(MacroStep.MIN_FRAMES, MacroStep.MAX_FRAMES)) }))
    }
    JoeyDialog(onDismiss = onDismiss, width = 520.dp,
        hints = if (stepRow) listOf(Hint("A", stringResource(R.string.extras_hint_edit)), Hint("◀▶", stringResource(R.string.hint_change)),
                Hint("X", stringResource(R.string.hint_remove)), Hint("B", stringResource(R.string.hint_close)))
            else listOf(Hint("A", stringResource(R.string.extras_hint_edit)), Hint("B", stringResource(R.string.hint_close))),
        onPadButton = { code ->
            if (code == KeyEvent.KEYCODE_BUTTON_X && stepIdx in m.steps.indices) {
                onSet(m.copy(steps = m.steps.filterIndexed { i, _ -> i != stepIdx }))
                if (stepIdx > m.steps.lastIndex - 1) row = if (m.steps.size > 1) "s${m.steps.size - 2}" else "add"
            }
        }) {
        Column(Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState())) {
            PopupTitle(m.name)
            JoeyRow(stringResource(R.string.macro_name), Modifier.initialFocus(startRow == "name"), value = m.name + "  ›", sideways = true,
                onFocused = { if (it) row = "name" }, onClick = onName)
            JoeyRow(stringResource(R.string.macro_row_button), Modifier.initialFocus(startRow == "button"), detail = stringResource(R.string.macro_row_button_detail),
                value = macroKeyLabel(words, m, xbox) + "  ›",
                sideways = true, onFocused = { if (it) row = "button" }, onClick = onButton)
            JoeyRow(stringResource(R.string.macro_while_held), Modifier.initialFocus(startRow == "held"),
                value = stringResource(if (m.repeat) R.string.macro_repeat else R.string.macro_once) + "  ›", sideways = true,
                onFocused = { if (it) row = "held" }, onClick = onHeld)
            macroClash(words, m, hotkeys, xbox)?.let { PopupWarnNote(it) }
            SectionLabel(stringResource(R.string.macro_section_steps))
            m.steps.forEachIndexed { i, s ->
                val on = row == "s$i"
                JoeyRow(s.label(words), Modifier.initialFocus(startRow == "s$i").sideways { d -> time(i, d) },
                    value = "◀ ${s.framesLabel(words)} ▶", sideways = true,
                    leading = { _ -> Text("${i + 1}", style = JoeyTheme.type.small, color = c.textDim, modifier = Modifier.width(22.dp)) },
                    onFocused = { if (it) row = "s$i" }) { onStep(i) }
            }
            JoeyRow(stringResource(R.string.macro_add_step), Modifier.initialFocus(startRow == "add" || (startRow.startsWith("s") && m.steps.isEmpty())), value = "›", sideways = true,
                onFocused = { if (it) row = "add" }, onClick = onAddStep)
        }
    }
}

/** A macro's button that a hotkey already has (the hotkey wins), or the hotkey button itself. */
private fun macroClash(words: Words, m: Macro, h: Hotkeys, xbox: Boolean): String? {
    val k = m.key ?: return null
    if (!m.withHotkey && k == h.button) return words.get(R.string.macro_clash_hotkey_button, hotkeyKey(words, k, xbox))
    val a = h.actionFor(k, alone = !m.withHotkey) ?: return null
    return words.get(R.string.macro_clash_hotkey, macroKeyLabel(words, m, xbox), words.get(a.label))
}

/** Screen 5's Button: press the one to use, or the hotkey button and then a button. 5 s, as the remap popup. */
@Composable
private fun MacroButtonPopup(m: Macro, h: Hotkeys, xbox: Boolean, onResult: (Int?, Boolean) -> Unit) {
    var done by remember { mutableStateOf(false) }
    var withHotkey by remember { mutableStateOf(false) }
    fun finish(code: Int?, hk: Boolean) { if (!done) { done = true; onResult(code, hk) } }
    val now = m.key
    val words = rememberWords()
    JoeyDialog(onDismiss = { finish(null, false) }, hints = listOf(Hint("", stringResource(R.string.macro_hint_any_button))), dismissible = false, width = 400.dp) {
        CaptureInput(active = !done, keysOnly = true) { input, _ ->
            val code = (input as? com.joeysretro.joey64.controls.PadInput.Key)?.code ?: return@CaptureInput
            if (!withHotkey && code == h.button) withHotkey = true else finish(code, withHotkey)
        }
        Column(Modifier.padding(horizontal = 8.dp)) {
            PressBody(stringResource(R.string.macro_row_button), if (withHotkey) stringResource(R.string.macro_press_with_hotkey, hotkeyKey(words, h.button, xbox))
                else stringResource(R.string.macro_press, hotkeyKey(words, h.button, xbox)), "")
            // A new bar once the hotkey button is pressed.
            if (withHotkey) Box(Modifier.padding(horizontal = 10.dp)) { TimeBar { finish(null, false) } }
            else Box(Modifier.padding(horizontal = 10.dp)) { TimeBar { finish(null, false) } }
            PopupNote(if (now == null) stringResource(R.string.macro_stays_not_set) else stringResource(R.string.macro_keeps, macroKeyLabel(words, m, xbox)))
        }
    }
}

/** Screen 6: what's held in a step (N64 buttons and stick directions; none is a wait), and its time. */
@Composable
private fun StepPopup(index: Int, s: MacroStep, onDismiss: () -> Unit, onSet: (MacroStep) -> Unit) {
    var row by remember { mutableStateOf("A") }
    val cols = listOf(
        listOf(N64Button.A, N64Button.B, N64Button.Z, N64Button.Start, N64Button.L),
        listOf(N64Button.R, N64Button.CUp, N64Button.CDown, N64Button.CLeft, N64Button.CRight),
    )
    fun frames(d: Int) = onSet(s.copy(frames = (s.frames + d).coerceIn(MacroStep.MIN_FRAMES, MacroStep.MAX_FRAMES)))
    val words = rememberWords()
    val hClose = Hint("B", stringResource(R.string.hint_close))
    JoeyDialog(onDismiss = onDismiss, width = 680.dp,
        hints = if (row == "time") listOf(Hint("◀▶", stringResource(R.string.hint_change)), hClose) else listOf(Hint("A", stringResource(R.string.hint_tick)), hClose)) {
        Column {
            PopupTitle(stringResource(R.string.macro_step_title, index + 1))
            Row {
                for (col in cols) Column(Modifier.weight(1f)) {
                    for (b in col) {
                        val on = b in s.buttons
                        JoeyRow(b.fullLabel(words), Modifier.initialFocus(b == N64Button.A), leading = { _ -> TickBox(on) }, sideways = true,
                            onFocused = { if (it) row = b.name }) { onSet(s.copy(buttons = if (on) s.buttons - b else s.buttons + b)) }
                    }
                }
                Column(Modifier.weight(1f)) {
                    for (d in StickDir.entries) {
                        val on = d in s.stick
                        JoeyRow(stringResource(d.label), leading = { _ -> TickBox(on) }, sideways = true,
                            onFocused = { if (it) row = d.name }) { onSet(s.copy(stick = if (on) s.stick - d else s.stick + d)) }
                    }
                }
            }
            JoeyRow(stringResource(R.string.macro_time), Modifier.sideways { frames(it) }, detail = s.msLabel(words), value = "◀ ${s.framesLabel(words)} ▶", sideways = true,
                onFocused = { if (it) row = "time" })
            Spacer(Modifier.height(4.dp))
            DescriptionLine(stringResource(R.string.macro_step_title, index + 1), stringResource(R.string.macro_step_help))
        }
    }
}

// ---- a name ----

/** A name field with the keyboard up (as New collection); [taken] says when another has it. */
@Composable
internal fun NameEntryPopup(title: String, initial: String, note: String?, taken: (String) -> Boolean, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var name by remember { mutableStateOf(initial) }
    var clash by remember { mutableStateOf<String?>(null) }
    val c = JoeyTheme.colors
    fun save() {
        val n = name.trim()
        if (n.isEmpty() || n == initial) { onDismiss(); return }
        if (taken(n)) clash = n else onSave(n)
    }
    JoeyDialog(onDismiss = onDismiss, hints = listOf(Hint("A", stringResource(R.string.hint_type)), Hint("B", stringResource(R.string.hint_close))), width = 460.dp, atTop = true) {
        Column {
            PopupTitle(title)
            ControllerTextField(name, { name = it; clash = null }, stringResource(R.string.extras_name), Modifier.initialFocus().padding(horizontal = 4.dp),
                startTyping = true, onSubmit = ::save, name = true, doneWord = R.string.hint_save)
            val line = clash?.let { stringResource(R.string.extras_name_taken, it) } ?: note
            if (line != null) Text(line, style = JoeyTheme.type.small, color = if (clash != null) c.error else c.textDim,
                modifier = Modifier.padding(start = JoeyTheme.spacing.rowPadH, top = 6.dp))
        }
    }
}

// ---- Profiles (screens 7-9) ----

private sealed interface ProfilePage {
    data object List : ProfilePage
    data object Save : ProfilePage
    data class Replace(val name: String) : ProfilePage
    data class Load(val name: String) : ProfilePage
    data class Options(val name: String) : ProfilePage
    data class Rename(val name: String) : ProfilePage
    data class Delete(val name: String) : ProfilePage
}

/**
 * Profiles: Save Player N as a profile, then each saved one (A loads it, asking first; Start: Rename,
 * Delete). [gameTitle] is the game in the chip (loading changes that game only), null on All games.
 */
@Composable
internal fun ProfilesPopup(player: Int, deviceName: String, gameTitle: String?, editor: ControlsEditor, version: Int,
                           onChanged: () -> Unit, onLoaded: (String) -> Unit, onDismiss: () -> Unit) {
    @Suppress("UNUSED_EXPRESSION") version
    var page by remember { mutableStateOf<ProfilePage>(ProfilePage.List) }
    var listVersion by remember { mutableIntStateOf(0) }
    val profiles = remember(listVersion) { editor.profiles() }
    val who = stringResource(R.string.extras_player, player + 1)
    fun saveAs(name: String) {
        editor.saveProfile(player, name, deviceName, System.currentTimeMillis())
        listVersion++; onChanged(); page = ProfilePage.List
    }
    when (val p = page) {
        ProfilePage.List -> ProfileList(who, profiles, onDismiss, onSave = { page = ProfilePage.Save },
            onLoad = { page = ProfilePage.Load(it) }, onOptions = { page = ProfilePage.Options(it) })
        ProfilePage.Save -> SaveProfilePopup(who, deviceName, { page = ProfilePage.List }) { n ->
            val same = profiles.firstOrNull { it.name.equals(n, ignoreCase = true) }
            if (same != null) page = ProfilePage.Replace(n) else saveAs(n)
        }
        is ProfilePage.Replace -> ResetTabPopup(stringResource(R.string.extras_profile_replace_title, p.name), stringResource(R.string.extras_profile_replace_text, p.name, who),
            stringResource(R.string.extras_keep_it), stringResource(R.string.extras_profile_replace),
            { page = ProfilePage.Save }) { saveAs(p.name) }
        is ProfilePage.Load -> {
            val prof = profiles.firstOrNull { it.name == p.name } ?: run { page = ProfilePage.List; return }
            LoadProfilePopup(prof.name, who, gameTitle, { page = ProfilePage.List }) {
                editor.loadProfile(player, prof); onChanged(); onLoaded(prof.name)
            }
        }
        is ProfilePage.Options -> ChoicePopup(p.name, null, listOf(Choice(stringResource(R.string.extras_profile_rename), null, false),
            Choice(stringResource(R.string.extras_profile_delete), null, false)), { page = ProfilePage.List }) { i ->
            page = if (i == 0) ProfilePage.Rename(p.name) else ProfilePage.Delete(p.name)
        }
        is ProfilePage.Rename -> NameEntryPopup(stringResource(R.string.extras_profile_rename_title, p.name), p.name, null,
            taken = { n -> profiles.any { it.name != p.name && it.name.equals(n, ignoreCase = true) } },
            onDismiss = { page = ProfilePage.List }) { n -> editor.renameProfile(p.name, n); listVersion++; page = ProfilePage.List }
        is ProfilePage.Delete -> ResetTabPopup(stringResource(R.string.extras_profile_delete_title, p.name), stringResource(R.string.extras_profile_delete_text),
            stringResource(R.string.extras_keep_it), stringResource(R.string.extras_profile_delete),
            { page = ProfilePage.List }) { editor.removeProfile(p.name); listVersion++; page = ProfilePage.List }
    }
}

private val SAVED_DAY = java.time.format.DateTimeFormatter.ofPattern("MMM d", java.util.Locale.ENGLISH)
private val SAVED_DAY_YEAR = java.time.format.DateTimeFormatter.ofPattern("MMM d, yyyy", java.util.Locale.ENGLISH)

/** "8BitDo pad · saved Nov 6" (the year too when it isn't this one). */
internal fun profileLine(words: Words, p: Profile, now: Long = System.currentTimeMillis(), zone: java.time.ZoneId = java.time.ZoneId.systemDefault()): String {
    val d = java.time.Instant.ofEpochMilli(p.savedAt).atZone(zone)
    val sameYear = d.year == java.time.Instant.ofEpochMilli(now).atZone(zone).year
    return listOfNotNull(p.deviceName.ifBlank { null }, words.get(R.string.extras_profile_saved, d.format(if (sameYear) SAVED_DAY else SAVED_DAY_YEAR))).joinToString(" · ")
}

@Composable
private fun ProfileList(who: String, profiles: List<Profile>, onDismiss: () -> Unit, onSave: () -> Unit, onLoad: (String) -> Unit, onOptions: (String) -> Unit) {
    var focused by remember { mutableStateOf<String?>(null) }
    val words = rememberWords()
    val hSelect = Hint("A", stringResource(R.string.hint_select))
    val hClose = Hint("B", stringResource(R.string.hint_close))
    JoeyDialog(onDismiss = onDismiss, width = 520.dp,
        hints = if (focused != null) listOf(hSelect, Hint("Start", stringResource(R.string.hint_options)), hClose) else listOf(hSelect, hClose),
        onOptions = { focused?.let(onOptions) }) {
        Column(Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState())) {
            PopupTitle(stringResource(R.string.extras_profiles_title))
            JoeyRow(stringResource(R.string.extras_profile_save_as, who), Modifier.initialFocus(), value = "›", sideways = true,
                onFocused = { if (it) focused = null }, onClick = onSave)
            if (profiles.isNotEmpty()) PopupDivider()
            for (p in profiles) JoeyRow(p.name, detail = profileLine(words, p), value = stringResource(R.string.extras_profile_load), sideways = true,
                onFocused = { if (it) focused = p.name }) { onLoad(p.name) }
        }
    }
}

@Composable
private fun SaveProfilePopup(who: String, deviceName: String, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var name by remember { mutableStateOf(deviceName) }
    fun save() { val n = name.trim(); if (n.isNotEmpty()) onSave(n) }
    JoeyDialog(onDismiss = onDismiss, hints = listOf(Hint("A", stringResource(R.string.hint_select)), Hint("B", stringResource(R.string.hint_cancel))), width = 460.dp, atTop = true) {
        Column {
            PopupTitle(stringResource(R.string.extras_profile_save_as, who), stringResource(R.string.extras_profile_save_subtitle))
            ControllerTextField(name, { name = it }, stringResource(R.string.extras_name), Modifier.initialFocus().padding(horizontal = 4.dp), startTyping = true, onSubmit = ::save, name = true, doneWord = R.string.hint_save)
            ButtonRow(Modifier.padding(horizontal = 10.dp).padding(top = 12.dp, bottom = 2.dp)) {
                JoeyButton(stringResource(R.string.extras_cancel), primary = false, onClick = onDismiss)
                JoeyButton(stringResource(R.string.extras_save), primary = true, onClick = ::save)
            }
        }
    }
}

@Composable
private fun LoadProfilePopup(name: String, who: String, gameTitle: String?, onDismiss: () -> Unit, onLoad: () -> Unit) {
    JoeyDialog(onDismiss = onDismiss, hints = listOf(Hint("A", stringResource(R.string.hint_select)), Hint("B", stringResource(R.string.hint_cancel))), width = 470.dp) {
        Column {
            PopupTitle(stringResource(R.string.extras_profile_load_title, name, who))
            PopupNote(stringResource(R.string.extras_profile_load_note, who, gameTitle ?: stringResource(R.string.extras_global)))
            ButtonRow(Modifier.padding(horizontal = 10.dp).padding(top = 12.dp, bottom = 2.dp)) {
                JoeyButton(stringResource(R.string.extras_cancel), primary = false, onClick = onDismiss)
                JoeyButton(stringResource(R.string.extras_profile_load), primary = true, modifier = Modifier.initialFocus(), onClick = onLoad)
            }
        }
    }
}

