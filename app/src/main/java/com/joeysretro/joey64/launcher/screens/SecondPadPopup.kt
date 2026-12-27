package com.joeysretro.joey64.launcher.screens

import android.view.KeyEvent
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.joeysretro.joey64.R
import com.joeysretro.joey64.controls.AutoMap
import com.joeysretro.joey64.controls.InputNames
import com.joeysretro.joey64.controls.N64Button
import com.joeysretro.joey64.controls.PadInput
import com.joeysretro.joey64.controls.PlayerSetup
import com.joeysretro.joey64.controls.SecondPad
import com.joeysretro.joey64.controls.StickSource
import com.joeysretro.joey64.launcher.components.Hint
import com.joeysretro.joey64.launcher.components.JoeyDialog
import com.joeysretro.joey64.launcher.components.JoeyRow
import com.joeysretro.joey64.launcher.components.PopupRows
import com.joeysretro.joey64.launcher.components.PopupTitle
import com.joeysretro.joey64.launcher.components.initialFocus
import com.joeysretro.joey64.launcher.text.Words
import com.joeysretro.joey64.launcher.text.rememberWords

/** Player 1 › Extras › Second N64 controller (two controllers drawing 2026-12-26, screen 2). [row]: where focus is, to come back to. */
internal object SecondRows {
    const val ON = "on"; const val STICK1 = "stick1"; const val STICK2 = "stick2"; const val Z1 = "z1"; const val Z2 = "z2"; const val MORE = "more"; const val C = "c"
}

/** What [k] is called on this controller, or None. */
private fun keyName(words: Words, k: PadInput?, face: AutoMap.FaceCodes?, cn: Map<PadInput, N64Button>?, xbox: Boolean) =
    if (k == null) words.get(R.string.controls_none) else InputNames.of(words, k, face, cn, xbox)

/** The C buttons' own keys in Controls, as names ("X, Y"), or null when a stick had them all. */
internal fun ownCNames(words: Words, setup: PlayerSetup, face: AutoMap.FaceCodes?, cn: Map<PadInput, N64Button>?, xbox: Boolean): String? =
    N64Button.C.flatMap { setup.inputs(it) }.filterIsInstance<PadInput.Key>().distinct().takeIf { it.isNotEmpty() }?.joinToString(", ") { InputNames.of(words, it, face, cn, xbox) }

@Composable
internal fun SecondPadPopup(setup: PlayerSetup, face: AutoMap.FaceCodes?, cn: Map<PadInput, N64Button>?, xbox: Boolean, startRow: String,
                            onDismiss: () -> Unit, onSet: (SecondPad) -> Unit, onOpen: (String) -> Unit) {
    val s = setup.second
    val words = rememberWords()
    var row by remember { mutableStateOf(startRow) }
    val def = SecondPad()
    JoeyDialog(onDismiss = onDismiss, width = 560.dp,
        hints = listOf(Hint("A", stringResource(R.string.hint_change)), Hint("X", stringResource(R.string.touch_editor_reset)), Hint("B", stringResource(R.string.hint_close))),
        onPadButton = { code -> if (code == KeyEvent.KEYCODE_BUTTON_X) when (row) {
            SecondRows.ON -> onSet(def)
            SecondRows.STICK1, SecondRows.STICK2 -> onSet(s.copy(firstOnRight = def.firstOnRight))
            SecondRows.Z1 -> onSet(s.withZ1(def.z1)); SecondRows.Z2 -> onSet(s.withZ2(def.z2))
            SecondRows.MORE -> onSet(s.copy(more = def.more)); SecondRows.C -> onSet(s.copy(c = def.c))
        } }) {
        Column {
            PopupTitle(stringResource(R.string.second_pad), stringResource(R.string.second_pad_sub))
            PopupRows {
                JoeyRow(stringResource(R.string.second_pad), Modifier.initialFocus(startRow == SecondRows.ON), value = stringResource(if (s.on) R.string.common_on else R.string.common_off),
                    onFocused = { if (it) row = SecondRows.ON }) { onSet(s.copy(on = !s.on)) }
                @Composable
                fun line(key: String, label: Int, value: String, detail: Int? = null) = JoeyRow(stringResource(label), Modifier.initialFocus(startRow == key), value = "$value  ›",
                    detail = detail?.let { stringResource(it) }, enabled = s.on, onFocused = { if (it) row = key }) { if (s.on) onOpen(key) }
                line(SecondRows.STICK1, R.string.second_pad_stick1, stringResource(s.stick1.label), R.string.second_pad_look)
                line(SecondRows.STICK2, R.string.second_pad_stick2, stringResource(s.stick2.label), R.string.second_pad_move)
                line(SecondRows.Z1, R.string.second_pad_z1, keyName(words, s.z1, face, cn, xbox))
                line(SecondRows.Z2, R.string.second_pad_z2, keyName(words, s.z2, face, cn, xbox))
                line(SecondRows.MORE, R.string.second_pad_more, if (s.more.isEmpty()) stringResource(R.string.controls_none)
                    else SecondPad.MORE.filter { it in s.more }.joinToString(", ") { buttonName(words, it) })
                line(SecondRows.C, R.string.controls_row_c_buttons, when (s.c) {
                    SecondPad.CButtons.DPad -> stringResource(R.string.controls_group_dpad)
                    SecondPad.CButtons.Own -> ownCNames(words, setup, face, cn, xbox) ?: stringResource(R.string.controls_none)
                    SecondPad.CButtons.None -> stringResource(R.string.controls_none)
                }, if (N64Button.C.any { b -> setup.inputs(b).any { it in PadInput.RIGHT_STICK.values } }) R.string.second_pad_c_stick else null)
            }
        }
    }
}

/** The rows' choices: a stick, or what the C buttons are on. The other controller gets the other stick. */
internal fun secondChoices(words: Words, key: String, setup: PlayerSetup, face: AutoMap.FaceCodes?, cn: Map<PadInput, N64Button>?, xbox: Boolean): List<Pair<Choice, SecondPad>> {
    val s = setup.second
    if (key == SecondRows.C) return listOfNotNull(SecondPad.CButtons.DPad to words.get(R.string.controls_group_dpad),
        ownCNames(words, setup, face, cn, xbox)?.let { SecondPad.CButtons.Own to it }, SecondPad.CButtons.None to words.get(R.string.controls_none))
        .map { (c, name) -> Choice(name, null, s.c == c) to s.copy(c = c) }
    val first = key == SecondRows.STICK1
    return listOf(StickSource.LeftStick, StickSource.RightStick).map { st ->
        Choice(words.get(st.label), null, st == (if (first) s.stick1 else s.stick2)) to s.copy(firstOnRight = (st == StickSource.RightStick) == first)
    }
}

/** Controller 2's other buttons: A picks what presses one, X takes it off. */
@Composable
internal fun SecondMorePopup(setup: PlayerSetup, face: AutoMap.FaceCodes?, cn: Map<PadInput, N64Button>?, xbox: Boolean, start: N64Button?,
                             onDismiss: () -> Unit, onSet: (SecondPad) -> Unit, onPress: (N64Button) -> Unit) {
    val s = setup.second
    val words = rememberWords()
    var at by remember { mutableStateOf(start ?: SecondPad.MORE.first()) }
    JoeyDialog(onDismiss = onDismiss, width = 470.dp,
        hints = listOf(Hint("A", stringResource(R.string.hint_change)), Hint("X", stringResource(R.string.hint_clear)), Hint("B", stringResource(R.string.hint_back))),
        onPadButton = { code -> if (code == KeyEvent.KEYCODE_BUTTON_X) onSet(s.withMore(at, null)) }) {
        Column {
            PopupTitle(stringResource(R.string.second_pad_more))
            PopupRows {
                for (b in SecondPad.MORE) JoeyRow(buttonName(words, b), Modifier.initialFocus(b == (start ?: SecondPad.MORE.first())), value = keyName(words, s.more[b], face, cn, xbox) + "  ›",
                    onFocused = { if (it) at = b }) { onPress(b) }
            }
        }
    }
}
