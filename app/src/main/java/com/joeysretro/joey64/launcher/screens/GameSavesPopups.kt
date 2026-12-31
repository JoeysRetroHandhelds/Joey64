package com.joeysretro.joey64.launcher.screens

import android.text.format.DateFormat
import android.view.KeyEvent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.joeysretro.joey64.R
import com.joeysretro.joey64.launcher.components.Hint
import com.joeysretro.joey64.launcher.components.JoeyButton
import com.joeysretro.joey64.launcher.components.JoeyDialog
import com.joeysretro.joey64.launcher.components.JoeyRow
import com.joeysretro.joey64.launcher.components.PopupNote
import com.joeysretro.joey64.launcher.components.PopupRows
import com.joeysretro.joey64.launcher.components.PopupTitle
import com.joeysretro.joey64.launcher.components.gameName
import com.joeysretro.joey64.launcher.components.initialFocus
import com.joeysretro.joey64.launcher.library.ImportText
import com.joeysretro.joey64.launcher.storage.RetroArchSaves
import com.joeysretro.joey64.launcher.storage.RetroArchShare
import com.joeysretro.joey64.launcher.text.rememberWords
import com.joeysretro.joey64.launcher.theme.JoeyTheme
import java.time.ZoneId

/** Settings › Saves › Game saves: Joey64 alone, or the RetroArch folder both apps then use. */
@Composable
internal fun GameSavesPopup(shared: Boolean, onDismiss: () -> Unit, onPick: (retroArch: Boolean) -> Unit) {
    JoeyDialog(onDismiss = onDismiss, hints = listOf(Hint("A", stringResource(R.string.hint_select)), Hint("B", stringResource(R.string.hint_close))), width = 470.dp) {
        Column {
            PopupTitle(stringResource(R.string.saves_row_game_saves))
            JoeyRow(stringResource(R.string.game_saves_joey64), set = !shared) { onPick(false) }
            JoeyRow(stringResource(R.string.import_choose_ra), Modifier.initialFocus(), value = stringResource(R.string.saves_value_opens), set = shared) { onPick(true) }
            PopupNote(stringResource(R.string.game_saves_note))
        }
    }
}

/** The list of different saves while there is one to ask about, over Settings or the library. */
@Composable
internal fun GameSavesAsk(state: RetroArchShare.State) {
    val context = LocalContext.current
    if (state.ask.isNotEmpty()) ChooseSavesPopup(state.ask, { RetroArchShare.close(context) }) { RetroArchShare.answer(context, it) }
}

/** Each game whose two saves differ, the newer one ticked: ◀ ▶ or A changes it, or a tap on the other. [onUse]: the names to take from RetroArch. */
@Composable
private fun ChooseSavesPopup(clashes: List<RetroArchSaves.Clash>, onDismiss: () -> Unit, onUse: (Set<String>) -> Unit) {
    val words = rememberWords()
    val context = LocalContext.current
    var theirs by remember(clashes) { mutableStateOf(clashes.filter { it.retroNewer }.map { it.name }.toSet()) }
    val now = remember { System.currentTimeMillis() }
    val h24 = DateFormat.is24HourFormat(context)
    fun date(at: Long) = ImportText.date(words, at, now, ZoneId.systemDefault(), h24, false)
    JoeyDialog(onDismiss = onDismiss, hints = listOf(Hint("A", stringResource(R.string.hint_change)), Hint("B", stringResource(R.string.hint_close))), width = 470.dp) {
        Column {
            PopupTitle(stringResource(R.string.game_saves_choose), stringResource(R.string.game_saves_choose_note))
            PopupRows {
                for ((i, c) in clashes.withIndex()) {
                    fun pick(retro: Boolean) { theirs = if (retro) theirs + c.name else theirs - c.name }
                    val retro = c.name in theirs
                    JoeyRow(gameName(c.game), Modifier.initialFocus(i == 0).onPreviewKeyEvent { e ->
                        val k = e.nativeKeyEvent
                        if (k.keyCode != KeyEvent.KEYCODE_DPAD_LEFT && k.keyCode != KeyEvent.KEYCODE_DPAD_RIGHT) return@onPreviewKeyEvent false
                        if (k.action == KeyEvent.ACTION_DOWN) pick(k.keyCode == KeyEvent.KEYCODE_DPAD_RIGHT)
                        true
                    }, sideways = true, wrapLabel = true, below = { _, touched ->
                        Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            SaveSide(stringResource(R.string.game_saves_joey64), date(c.joeyAt), !retro, Modifier.weight(1f)) { touched(); pick(false) }
                            SaveSide(stringResource(R.string.game_saves_retroarch), date(c.retroAt), retro, Modifier.weight(1f)) { touched(); pick(true) }
                        }
                    }) { pick(!retro) }
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.End) {
                JoeyButton(stringResource(R.string.game_saves_use), primary = true) { onUse(theirs) }
            }
        }
    }
}

@Composable
private fun SaveSide(name: String, date: String, on: Boolean, modifier: Modifier, onTap: () -> Unit) {
    val c = JoeyTheme.colors
    // The tick keeps its place when it's on the other side, so nothing moves; a long date goes under the name.
    Row(modifier.focusProperties { canFocus = false }.clickable(onClick = onTap).semantics { role = Role.RadioButton; selected = on }.padding(vertical = 4.dp)) {
        Text("✓", style = JoeyTheme.type.body, color = c.accent, modifier = Modifier.width(18.dp).alignByBaseline().alpha(if (on) 1f else 0f).clearAndSetSemantics { })
        FlowRow(Modifier.alignByBaseline(), horizontalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
            Text(name, style = JoeyTheme.type.body, color = if (on) c.accent else c.text)
            Text(date, style = JoeyTheme.type.note, color = c.textDim)
        }
    }
}
