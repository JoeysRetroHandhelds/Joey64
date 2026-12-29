package com.joeysretro.joey64.launcher.screens

import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.joeysretro.joey64.JLog
import com.joeysretro.joey64.R
import com.joeysretro.joey64.launcher.text.ContextWords
import com.joeysretro.joey64.launcher.text.rememberWords
import com.joeysretro.joey64.controls.ControlsEditor
import com.joeysretro.joey64.controls.ControlsStore
import com.joeysretro.joey64.controls.DeviceChoice
import com.joeysretro.joey64.controls.Pak
import com.joeysretro.joey64.controls.PakDb
import com.joeysretro.joey64.controls.PakSummary
import com.joeysretro.joey64.controls.PadDevices
import com.joeysretro.joey64.controls.listed
import com.joeysretro.joey64.launcher.components.Hint
import com.joeysretro.joey64.launcher.components.JoeyDialog
import com.joeysretro.joey64.launcher.components.JoeyRow
import com.joeysretro.joey64.launcher.components.LocalFocusLanding
import com.joeysretro.joey64.launcher.components.PopupTitle
import com.joeysretro.joey64.launcher.components.initialFocus
import com.joeysretro.joey64.launcher.data.LibraryDb
import com.joeysretro.joey64.states.GameStates
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val TAG = "Joey64Paks"

/** What the Paks card needs to know about a game: its Auto pak, whether it has no Rumble Pak support, its Transfer Pak games. */
private data class PakFacts(val auto: Pak?, val cpOnly: Boolean, val tpakGroup: String?)

private fun pakFacts(context: Context, saveName: String): PakFacts = try {
    val game = LibraryDb.get(context).gameWithFile(saveName, GameStates::saveNameOf)
    val md5 = game?.md5
    val remix = PakDb.unlistedRemix(context, md5, game?.headerId, game?.packName)
    PakFacts(PakDb.auto(PakDb.load(context), PakDb.loadTransferAuto(context), md5, remix), PakDb.controllerOnly(PakDb.loadControllerOnly(context), md5),
        com.joeysretro.joey64.controls.TransferPakDb.groupOf(com.joeysretro.joey64.controls.TransferPakDb.load(context), md5))
} catch (e: Exception) { JLog.e(TAG, "paks: can't look up $saveName: $e"); PakFacts(null, false, null) }

/** The Paks row's value for [saveName] (PakSummary.label), read off the main thread. */
internal fun paksLabel(context: Context, saveName: String): String {
    val set = ControlsStore(context).forGame(saveName).let { it.listed(PadDevices.twoSticks(it.players[0].device)) }
    val facts = pakFacts(context, saveName)
    return PakSummary.label(ContextWords(context), set.players.map { p ->
        when {
            !p.plugged -> null
            p.pak == Pak.Auto -> facts.auto ?: Pak.Controller
            p.pak == Pak.Rumble && facts.cpOnly -> Pak.Controller
            else -> p.pak
        }
    })
}

private sealed interface PaksCard {
    data class Choice(val player: Int) : PaksCard
    data class Transfer(val player: Int, val row: String = "game") : PaksCard
    data class GbGame(val player: Int) : PaksCard
    data class GbSave(val player: Int) : PaksCard
    data class GbFolders(val player: Int, val games: Boolean) : PaksCard
}

/**
 * Paks (paksmenu mockup 2026-11-17, joey64-notes docs/img/paksmenu.png; screens 3, 4 and 6):
 * from a game's options in the library and the pause menu. One row per player: who holds that controller and the pak,
 * players with no controller greyed. A opens today's pak choices for that player in the card's place (one card at a
 * time), Transfer Pak goes on to today's Transfer Pak setup; B from them comes back to the player's row. X on a row with
 * the dot (this game's own pak) is Use global. It changes the game's own controls, as Controls with the game in the chip.
 */
@Composable
fun PaksPopup(saveName: String, gameTitle: String, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val words = rememberWords()
    val store = remember { ControlsStore(context) }
    val editor = remember(saveName) {
        ControlsEditor(store, saveName) { setup -> PadDevices.autoSetup(PadDevices.deviceFor(setup.device), setup.device, keep = null) }
    }
    var version by remember { mutableIntStateOf(0) }
    fun edit(block: () -> Unit) { block(); version++ }
    var facts by remember(saveName) { mutableStateOf<PakFacts?>(null) }
    LaunchedEffect(saveName) { facts = withContext(Dispatchers.IO) { pakFacts(context, saveName) } }
    var card by remember { mutableStateOf<PaksCard?>(null) }
    // The row focus comes back to from a card.
    var back by remember { mutableIntStateOf(0) }
    var focused by remember { mutableIntStateOf(0) }

    @Suppress("UNUSED_EXPRESSION") version
    val shown = editor.shown.let { it.listed(PadDevices.twoSticks(it.players[0].device)) }
    val f = facts
    val auto = f?.auto
    val cpOnly = f?.cpOnly == true
    fun toList(p: Int) { back = p; card = null }

    when (val k = card) {
        is PaksCard.Choice -> {
            val setup = shown.players[k.player]
            val noController = setup.device == DeviceChoice.None
            ChoicePopup(words.get(R.string.controls_pak_title, k.player + 1), words.get(R.string.paks_choice_sub), Pak.entries.map {
                val noRumble = it == Pak.Rumble && cpOnly
                // Without a controller only a Transfer Pak plugs the port in (PlayerSetup.plugged).
                val needsPad = noController && it != Pak.Transfer && it != Pak.None
                Choice(pakValue(words, it, auto), when { needsPad -> words.get(R.string.paks_needs_controller); noRumble -> words.get(NO_RUMBLE); else -> pakDetail(words, it) },
                    it == setup.pak, enabled = !noRumble && !needsPad)
            }, { toList(k.player) }) { i ->
                val pak = Pak.entries[i]
                edit { editor.set(k.player, setup.copy(pak = pak)) }
                JLog.i(TAG, "paks: $saveName player ${k.player + 1} -> ${pak.name}")
                // Transfer Pak opens its setup, also when it was already the pak (as on the Controls page).
                if (pak == Pak.Transfer) card = PaksCard.Transfer(k.player) else toList(k.player)
            }
            return
        }
        is PaksCard.Transfer -> {
            TransferSetupPopup(gameTitle, shown.players[k.player], k.row, { toList(k.player) },
                onGame = { card = PaksCard.GbGame(k.player) }, onSave = { card = PaksCard.GbSave(k.player) })
            return
        }
        is PaksCard.GbGame -> {
            val setup = shown.players[k.player]
            GameBoyListPopup(games = true, setup = setup, group = f?.tpakGroup, n64Title = gameTitle,
                onDismiss = { card = PaksCard.Transfer(k.player, "game") }, onFolders = { card = PaksCard.GbFolders(k.player, true) }) { game, save ->
                edit { editor.set(k.player, setup.copy(gbGame = game, gbSave = save)) }; card = PaksCard.Transfer(k.player, "game")
            }
            return
        }
        is PaksCard.GbSave -> {
            val setup = shown.players[k.player]
            GameBoyListPopup(games = false, setup = setup, group = f?.tpakGroup, n64Title = gameTitle,
                onDismiss = { card = PaksCard.Transfer(k.player, "save") }, onFolders = { card = PaksCard.GbFolders(k.player, false) },
                onDefaultSave = { save -> edit { editor.set(k.player, setup.copy(gbSave = save)) } }) { save, _ ->
                edit { editor.set(k.player, setup.copy(gbSave = save)) }; card = PaksCard.Transfer(k.player, "save")
            }
            return
        }
        is PaksCard.GbFolders -> {
            GameBoyFoldersPopup { card = if (k.games) PaksCard.GbGame(k.player) else PaksCard.GbSave(k.player) }
            return
        }
        null -> {}
    }

    JoeyDialog(
        onDismiss = onDismiss,
        hints = listOf(Hint("A", words.get(R.string.hint_change)), Hint("X", words.get(R.string.hint_use_global)), Hint("B", words.get(R.string.hint_back))),
        onPadButton = { code ->
            if (code == android.view.KeyEvent.KEYCODE_BUTTON_X && "Pak" in editor.changed(focused)) {
                edit { editor.resetRow(focused, "Pak") }
                JLog.i(TAG, "paks: $saveName player ${focused + 1} uses global")
            }
        },
        width = 470.dp,
    ) {
        val landing = LocalFocusLanding.current
        LaunchedEffect(Unit) { landing?.arm() }
        Column {
            // In a Transfer Pak game the card also says a player with no controller can still get one (2026-12-12).
            val tpakGame = f?.tpakGroup != null
            PopupTitle(words.get(R.string.paks_title),
                if (tpakGame) words.get(R.string.paks_sub) + " " + words.get(R.string.paks_sub_tpak) else words.get(R.string.paks_sub))
            for (i in 0..3) {
                val setup = shown.players[i]
                // No controller: greyed with None, unless a Transfer Pak with a Game Boy game plugs the port in anyway
                // (two Transfer Paks, one person trading). In a game that uses the Transfer Pak (tpakdb) A opens the
                // choices, where only the Transfer Pak and None can be picked without a controller; elsewhere the row
                // stays greyed with nothing to open, as a Transfer Pak alone does nothing there.
                val none = setup.device == DeviceChoice.None
                val opens = !none || setup.plugged || tpakGame
                val value = if (none && !setup.plugged) words.get(R.string.controls_none) + (if (opens) "  ›" else "") else {
                    val v = if (setup.pak == Pak.Rumble && cpOnly) words.get(R.string.paks_no_rumble_here) else pakValue(words, setup.pak, auto, setup)
                    "$v  ›"
                }
                JoeyRow(words.get(R.string.controls_player_n, i + 1), Modifier.initialFocus(i == back), value = value,
                    detail = when {
                        !none -> deviceName(words, setup.device)
                        tpakGame || setup.plugged -> words.get(R.string.paks_no_controller_tpak)
                        else -> words.get(R.string.controls_help_off_title)
                    },
                    enabled = opens, dot = "Pak" in editor.changed(i),
                    onFocused = { if (it) focused = i }) { card = PaksCard.Choice(i) }
            }
        }
    }
}
