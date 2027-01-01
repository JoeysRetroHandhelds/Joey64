package com.joeysretro.joey64.launcher.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.ui.platform.LocalView
import com.joeysretro.joey64.launcher.components.PadKeyboard
import com.joeysretro.joey64.launcher.layout.LocalScreenLayout
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.joeysretro.joey64.R
import com.joeysretro.joey64.launcher.components.ControllerTextField
import com.joeysretro.joey64.launcher.components.Hint
import com.joeysretro.joey64.launcher.components.JoeyDialog
import com.joeysretro.joey64.launcher.components.JoeyOption
import com.joeysretro.joey64.launcher.components.JoeyRow
import com.joeysretro.joey64.launcher.components.PopupTitle
import com.joeysretro.joey64.launcher.components.initialFocus
import com.joeysretro.joey64.states.StateLabels

/**
 * A save state's name, pin and delete (save-states mockup 2026-12-26): Start on a state in the pause menu's Save state and Load
 * state, and A on one on the Saves page.
 */

/** The Name and Pin rows. [focusOn]: the row focus comes back to. */
@Composable
fun StateLabelRows(label: StateLabels.Label, focusOn: String?, isNew: Boolean = false, onName: () -> Unit, onPin: (Boolean) -> Unit) {
    val opens = stringResource(R.string.saves_value_opens)
    JoeyRow(stringResource(R.string.state_name), Modifier.initialFocus(focusOn == "name"), value = if (label.name.isEmpty()) opens else "${label.name} $opens",
        isNew = isNew, onClick = onName)
    JoeyRow(stringResource(R.string.state_pin), Modifier.initialFocus(focusOn == "pin"), value = stringResource(if (label.pinned) R.string.common_on else R.string.common_off),
        detail = stringResource(R.string.state_pin_line), isNew = isNew) { onPin(!label.pinned) }
}

/** Name this save state: empty gives it its slot number again. [slot] is what it's called without a name. */
@Composable
fun StateNamePopup(slot: String, initial: String, onDismiss: () -> Unit, onSave: (String) -> Unit) =
    NameBoxPopup(stringResource(R.string.state_name_title), slot, stringResource(R.string.state_name), initial, StateLabels.MAX_NAME, onDismiss, onSave)

/** A name for something that already has one ([sub]): the field, Save and Cancel. What an empty one means is [onSave]'s. */
@Composable
fun NameBoxPopup(title: String, sub: String, label: String, initial: String, max: Int, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var name by remember { mutableStateOf(initial) }
    JoeyDialog(onDismiss = onDismiss, hints = listOf(Hint("A", stringResource(R.string.hint_select)), Hint("B", stringResource(R.string.hint_back))), width = 460.dp, atTop = true) {
        Column {
            @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
            val compact = LocalScreenLayout.current.heightDp < 480f &&
                (PadKeyboard.on(LocalView.current) != null || WindowInsets.isImeVisible)
            if (compact) PopupTitle(title, maxLines = 1) else PopupTitle(title, sub)
            ControllerTextField(name, { name = it.take(max) }, label, Modifier.initialFocus().padding(horizontal = 4.dp), startTyping = true, onSubmit = { onSave(name) }, name = true, doneWord = R.string.hint_save)
            if (compact) {
                Row {
                    JoeyOption(stringResource(R.string.state_name_save), Modifier.weight(1f)) { onSave(name) }
                    JoeyOption(stringResource(R.string.hint_cancel), Modifier.weight(1f)) { onDismiss() }
                }
            } else {
                JoeyOption(stringResource(R.string.state_name_save)) { onSave(name) }
                JoeyOption(stringResource(R.string.hint_cancel)) { onDismiss() }
            }
        }
    }
}

/** "Delete Before Bowser?", with Keep it first. */
@Composable
fun DeleteStatePopup(name: String, onDismiss: () -> Unit, onDelete: () -> Unit) {
    JoeyDialog(onDismiss = onDismiss, hints = listOf(Hint("A", stringResource(R.string.hint_select)), Hint("B", stringResource(R.string.hint_back))), width = 470.dp) {
        Column {
            PopupTitle(stringResource(R.string.saves_page_delete_state_title, name), stringResource(R.string.saves_page_delete_state_sub))
            JoeyOption(stringResource(R.string.saves_page_keep_it), Modifier.initialFocus()) { onDismiss() }
            JoeyOption(stringResource(R.string.saves_page_delete)) { onDelete() }
        }
    }
}

/**
 * Start on a state in the pause menu. [slot]: "Slot 3" or "Auto save state", [date] its date. [auto]: it can't be named or
 * pinned where it is, as the next ones push it out; [keepIn] is the slot a copy of it would go to ("Slot 5"), null: no slot is free.
 */
@Composable
fun StateOptionsPopup(slot: String, date: String, label: StateLabels.Label, auto: Boolean, keepIn: String?, onDismiss: () -> Unit,
                      onLabel: (StateLabels.Label) -> Unit, onKeep: () -> Unit, onDelete: () -> Unit) {
    // Shown at once; what's written comes back with the next [label].
    var now by remember(label) { mutableStateOf(label) }
    var over by remember { mutableStateOf<String?>(null) }
    var last by remember { mutableStateOf(if (auto) "keep" else "name") }
    val first = if (auto && keepIn == null && last == "keep") "delete" else last
    JoeyDialog(onDismiss = onDismiss, hints = listOf(Hint("A", stringResource(if (auto) R.string.hint_select else R.string.hint_change)), Hint("B", stringResource(R.string.hint_back))), width = 470.dp) {
        Column {
            PopupTitle(slot, date)
            if (!auto) StateLabelRows(now, first, onName = { last = "name"; over = "name" }) { last = "pin"; now = now.copy(pinned = it); onLabel(now) }
            else if (keepIn != null) JoeyRow(stringResource(R.string.state_keep_in, keepIn), Modifier.initialFocus(first == "keep"), detail = stringResource(R.string.state_keep_in_line)) { onKeep() }
            JoeyOption(stringResource(R.string.saves_page_delete), Modifier.initialFocus(first == "delete")) { last = "delete"; over = "delete" }
        }
    }
    when (over) {
        "name" -> StateNamePopup(slot, now.name, onDismiss = { over = null }) { typed ->
            over = null
            now = now.copy(name = StateLabels.clean(typed))
            onLabel(now)
        }
        "delete" -> DeleteStatePopup(now.name.ifEmpty { slot }, onDismiss = { over = null }) { over = null; onDelete() }
    }
}
