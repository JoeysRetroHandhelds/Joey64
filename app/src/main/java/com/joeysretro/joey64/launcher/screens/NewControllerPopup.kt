package com.joeysretro.joey64.launcher.screens

import android.hardware.input.InputManager
import android.os.Handler
import android.os.Looper
import android.view.InputDevice
import android.view.KeyEvent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.res.stringResource
import com.joeysretro.joey64.JLog
import com.joeysretro.joey64.R
import com.joeysretro.joey64.controls.AskWhen
import com.joeysretro.joey64.controls.BuiltInTaken
import com.joeysretro.joey64.controls.ConnectSettings
import com.joeysretro.joey64.controls.ControlsStore
import com.joeysretro.joey64.controls.NewPadCard
import com.joeysretro.joey64.controls.NewPads
import com.joeysretro.joey64.launcher.components.Hint
import com.joeysretro.joey64.launcher.components.JoeyDialog
import com.joeysretro.joey64.launcher.components.JoeyRow
import com.joeysretro.joey64.launcher.components.PopupDivider
import com.joeysretro.joey64.launcher.components.PopupTitle
import com.joeysretro.joey64.launcher.components.SectionLabel
import com.joeysretro.joey64.launcher.components.initialFocus
import com.joeysretro.joey64.launcher.theme.JoeyTheme

/**
 * The new controller card (newpad3 mockup 2026-11-17, joey64-notes docs/img/newpad3.png),
 * in the launcher and over the paused game: Players 1-4 with who has each, the suggested one first and ticked. A only
 * moves the tick (2026-12-26); the ticked player's line says what giving it the controller does. Then Controls ›
 * Connecting's two rows, changed with ◀ ▶ (saved for the device at once; the ticked player's line follows), and Done,
 * which gives the controller to the ticked player, as Start does from any row. Not now and B leave it unused.
 */
@Composable
fun NewControllerCard(card: NewPadCard, onSettings: (ConnectSettings) -> Unit, inGame: Boolean = true, onPick: (Int) -> Unit) {
    var settings by remember { mutableStateOf(card.settings) }
    val view = remember(settings) { NewPadCard(card.set, card.pad, card.seen, card.layout, settings, card.own, card.second) }
    fun change(s: ConnectSettings) { settings = s; onSettings(s) }
    var ticked by remember { mutableStateOf(card.focus) }
    var at by remember { mutableStateOf(CardRow.Player) }
    fun on(r: CardRow): (Boolean) -> Unit = { if (it) at = r }
    val done = { onPick(ticked) }
    JoeyDialog(onDismiss = { onPick(-1) }, hints = listOfNotNull(
        when (at) {
            CardRow.Player -> Hint("A", stringResource(R.string.hint_tick))
            CardRow.Taken -> null
            CardRow.Setting -> Hint("◀▶", stringResource(R.string.hint_change))
            CardRow.Done -> Hint("A", stringResource(R.string.hint_done))
            CardRow.NotNow -> Hint("A", stringResource(R.string.hint_select))
        },
        if (at == CardRow.Done) null else Hint("Start", stringResource(R.string.hint_done)),
        Hint("B", stringResource(R.string.hint_not_now))), onOptions = done, width = 540.dp) {
        Column {
            val cardWords = com.joeysretro.joey64.launcher.text.rememberWords()
            PopupTitle(view.title(cardWords), if (card.seen) stringResource(if (card.own) R.string.newpad_seen_own_subtitle else R.string.newpad_seen_subtitle)
                else card.layout?.let { stringResource(R.string.newpad_known_subtitle, it) } ?: stringResource(R.string.newpad_by_position_subtitle))
            val c = JoeyTheme.colors
            view.rows(cardWords).forEachIndexed { i, r ->
                val tick = r.player == ticked
                JoeyRow(r.label, if (i == 0) Modifier.initialFocus() else Modifier, detail = r.detail.takeIf { tick || !r.open }, enabled = r.open,
                    onFocused = on(if (r.open) CardRow.Player else CardRow.Taken),
                    trailing = { f ->
                        Text(r.who, style = JoeyTheme.type.note, color = com.joeysretro.joey64.launcher.components.rowTextColor(c, f, c.textDim))
                        Box(Modifier.padding(start = 10.dp).width(18.dp)) { if (tick) PickerTick() }
                    }) { ticked = r.player }
            }
            PopupDivider()
            SectionLabel(stringResource(R.string.newpad_section_every))
            CycleRow(stringResource(R.string.newpad_row_when), null, androidx.compose.ui.res.stringResource(settings.ask.label), on(CardRow.Setting)) { step ->
                change(settings.copy(ask = AskWhen.entries[(settings.ask.ordinal + step + AskWhen.entries.size) % AskWhen.entries.size]))
            }
            CycleRow(stringResource(R.string.newpad_row_built_in), stringResource(R.string.newpad_row_built_in_detail), androidx.compose.ui.res.stringResource(settings.builtIn.label), on(CardRow.Setting)) { step ->
                change(settings.copy(builtIn = BuiltInTaken.entries[(settings.builtIn.ordinal + step + BuiltInTaken.entries.size) % BuiltInTaken.entries.size]))
            }
            PopupDivider()
            JoeyRow(stringResource(R.string.hint_done), onFocused = on(CardRow.Done)) { done() }
            JoeyRow(stringResource(R.string.newpad_not_now), detail = view.notNowDetail(cardWords, inGame), onFocused = on(CardRow.NotNow)) { onPick(-1) }
        }
    }
}

/** Which kind of row has the focus: the hints say what A does there. */
private enum class CardRow { Player, Taken, Setting, Done, NotNow }

/** A row whose value ◀ ▶ step through (A steps forward). */
@Composable
private fun CycleRow(label: String, detail: String?, value: String, onFocused: (Boolean) -> Unit, onStep: (Int) -> Unit) {
    JoeyRow(label, Modifier.onPreviewKeyEvent { e ->
        val n = e.nativeKeyEvent
        val step = when (n.keyCode) { KeyEvent.KEYCODE_DPAD_LEFT -> -1; KeyEvent.KEYCODE_DPAD_RIGHT -> 1; else -> 0 }
        if (step == 0) return@onPreviewKeyEvent false
        if (n.action == KeyEvent.ACTION_DOWN) onStep(step)
        true
    }, value = "◀ $value ▶", detail = detail, sideways = true, onFocused = onFocused) { onStep(1) }
}

/**
 * The launcher's side (newpad3 mockup, screens 3, 5 and 6): a controller that connects while the launcher is up,
 * or one never seen that was already connected when it opened, gets the card, one at a time, once no other card is open.
 * Not while [enabled] is false (first run, the Controls page or Game settings: their editor holds All games and would
 * write over the answer).
 */
@Composable
internal fun NewControllerHost(enabled: Boolean) {
    val context = LocalContext.current
    val store = remember { ControlsStore(context) }
    val cardsOpen = com.joeysretro.joey64.launcher.components.LocalPopupHost.current?.entries?.size ?: 0
    // Device ids waiting, with whether each connected while the launcher was up.
    var queue by remember { mutableStateOf(listOf<Pair<Int, Boolean>>()) }
    var shown by remember { mutableStateOf<Pair<Int, NewPadCard>?>(null) }
    fun offer(id: Int, event: Boolean) {
        if (queue.none { it.first == id } && shown?.first != id) queue = queue + (id to event)
    }
    DisposableEffect(Unit) {
        val im = context.getSystemService(InputManager::class.java)
        val l = object : InputManager.InputDeviceListener {
            // Not while a game is up (the launcher stays under it in this process): the game's own card asks, and this
            // one asked again over the library on the way back (settings audit round 2, P4).
            override fun onInputDeviceAdded(id: Int) { if (!com.joeysretro.joey64.MainActivity.gameRunning) offer(id, true) }
            override fun onInputDeviceRemoved(id: Int) {
                queue = queue.filter { it.first != id }
                if (shown?.first == id) shown = null
            }
            override fun onInputDeviceChanged(id: Int) {}
        }
        im?.registerInputDeviceListener(l, Handler(Looper.getMainLooper()))
        for (id in InputDevice.getDeviceIds()) offer(id, false)
        onDispose { im?.unregisterInputDeviceListener(l) }
    }
    LaunchedEffect(queue, cardsOpen, enabled, shown) {
        if (shown != null || !enabled || cardsOpen > 0) return@LaunchedEffect
        while (queue.isNotEmpty()) {
            val (id, event) = queue.first()
            // A controller that just connected settles first: AYN's input service adds a short-lived copy of it (another
            // descriptor, gone ~80 ms later) before the one that stays, and that copy got a "New controller" card
            // (Odin 3 Portal, 2026-11-26). Its removal takes it off the queue and restarts this.
            if (event) kotlinx.coroutines.delay(NewPads.SETTLE_MS)
            queue = queue.drop(1)
            val d = InputDevice.getDevice(id) ?: continue
            com.joeysretro.joey64.controls.PadDevices.samePads(store)
            val card = NewPads.cardFor(store, d, event) ?: continue
            JLog.i(TAG, "controls: ${card.logTitle}, asking which player (focus Player ${card.focus + 1})")
            shown = id to card
            break
        }
    }
    val (id, card) = shown ?: return
    androidx.compose.runtime.key(id) {
        NewControllerCard(card, { store.saveConnecting(it) }, inGame = false) { p ->
            NewPads.answer(store, card, InputDevice.getDevice(id), p)
            JLog.i(TAG, "controls: ${card.pad.name} " + if (p < 0) "not now" else "is player ${p + 1}")
            shown = null
        }
    }
}

private const val TAG = "Joey64Controls"
