package com.joeysretro.joey64.launcher.ingame

import com.joeysretro.joey64.launcher.components.joeyFill
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.joeysretro.joey64.R
import com.joeysretro.joey64.launcher.components.Hint
import com.joeysretro.joey64.launcher.components.HintEnd
import com.joeysretro.joey64.launcher.components.JoeyDialog
import com.joeysretro.joey64.launcher.components.JoeyOption
import com.joeysretro.joey64.launcher.components.LocalFocusLanding
import com.joeysretro.joey64.launcher.components.PopupDivider
import com.joeysretro.joey64.launcher.components.PopupTitle
import com.joeysretro.joey64.launcher.components.coverSelection
import com.joeysretro.joey64.launcher.components.initialFocus
import com.joeysretro.joey64.launcher.components.pressable
import com.joeysretro.joey64.launcher.components.rememberFocusState
import com.joeysretro.joey64.launcher.text.Words
import com.joeysretro.joey64.launcher.theme.DarkColors
import com.joeysretro.joey64.launcher.theme.JoeyTheme

/** What the game screen shows over the paused game (plan, Phase 3). */
/** A row of the Change disk list: the disk's [title], null for taking the disk out. */
class DiskRow(val title: String?, val mark: com.joeysretro.joey64.disks.Disks.Mark, val pick: () -> Unit)

sealed interface PauseScreen {
    /** Change disk (disk-swap mockup 2026-12-27): [now] is in the drive (null: nothing). */
    class Disks(val now: String?, val rows: List<DiskRow>) : PauseScreen
    /** A state that wasn't loaded: the disk [title] it was made with isn't in the library ("": not known which). */
    data class DiskMissing(val title: String) : PauseScreen
    companion object {
        /** [Achievements.board] for the leaderboard timer: the board that's running. */
        const val RUNNING_BOARD = -1
    }
    /** The menu; [from] is the row focus goes back to (the one that opened the picker). */
    data class Menu(val from: MenuRow = MenuRow.Resume) : PauseScreen {
        /** A fresh menu can have the same focus as the one that asked for the disk list. */
        internal fun stillShowing(current: PauseScreen?) = current === this
    }
    /**
     * The slot picker, for Save state ([save]) or Load state, over [slots] (Auto first, then Slots 1-10). [undo]: the undo
     * row's value under the slots (undomenu2 mockup 2026-11-23), null with nothing to undo (no row).
     */
    data class Picker(val save: Boolean, val slots: List<SlotView>, val focus: Int, val undo: String? = null, val undoSlot: Int? = null,
        /** Where Keep it puts a copy of an auto save state ("Slot 5"); null: no slot is free. */
        val keepIn: String? = null) : PauseScreen {
        companion object {
            /** The picker's focus on the undo row (no slot has this number). */
            const val UNDO_ROW = -2
        }
    }
    /** Paks over the paused game (paksmenu mockup 2026-11-17, screen 6), set to [saveName]. B goes back to the menu. */
    data class Paks(val saveName: String) : PauseScreen
    /** Cheats over the paused game (Phase 6) for [game]. B goes back to the menu; the game takes the changes on resume. */
    /** The game's achievements over the paused game (Phase 7), on the row with [focusId] when a tap opened it. B goes back to the menu. */
    /** [toGame]: opened by the Achievements hotkey, so B goes back to the game. */
    /** [board]: opened on the Leaderboards tab at that board ([RUNNING_BOARD]: the one running), from a leaderboard pop-up or the timer. */
    data class Achievements(val focusId: Int? = null, val toGame: Boolean = false, val board: Int? = null) : PauseScreen
    data class Cheats(val game: com.joeysretro.joey64.launcher.screens.CheatsGame, /** "Select + L3", or null with no hotkey for it. */ val gameSharkKeys: String? = null) : PauseScreen
    /** Game settings over the paused game (mockup 2026-11-07, screen 9) for [saveName]. B goes back to the menu. */
    data class GameSettings(val saveName: String) : PauseScreen
    /** Resuming after a row read only at start changed (screen 10): Restart now or Later. [subtitle] names the rows. */
    data class Restart(val subtitle: String,
                       /** The Expansion Pak turned off (settings audit 2026-12-10, E1): Later (focused) or Restart fresh. */
                       val fresh: Boolean = false) : PauseScreen
    /** RetroAchievements' sign-in, from a tap on the Sign-in expired pop-up; closes back to the game. */
    data object SignIn : PauseScreen
    /** Report a problem (report-problem mockup 2026-12-26), with the game's [picture] once it has been read. B on its list goes back to the menu. */
    data class Report(val picture: ImageBitmap? = null) : PauseScreen
    /**
     * Controller disconnected (problem screens 2026-11-08, screen 4): [name]'s controller, [player]'s (0-3), went
     * and the game is paused until it comes back. [builtIn]: this device has built-in controls to play on instead.
     */
    data class Disconnected(val player: Int, val name: String, val builtIn: Boolean, /** No built-in controls: Use touch controls (player 1). */ val touch: Boolean = false,
        /** The controller wasn't there when the game started (newpad3 mockup 2026-11-17, screen 8): "<name> isn't connected". */
        val atStart: Boolean = false) : PauseScreen
    /** A controller connected (newpad3 mockup 2026-11-17, screens 2-5): which player it is. */
    data class NewPad(val card: com.joeysretro.joey64.controls.NewPadCard) : PauseScreen
    /** Not enough space to save (screen 5): [text] says what wasn't saved and how much room there is. OK goes back to the game. */
    data class NoSpace(val text: String) : PauseScreen
    /** Restart now couldn't keep where the player is, so the game goes on: OK or B, as [NoSpace]. */
    data object NotRestarted : PauseScreen
    /** At game start, Widescreen stretching a game with a widescreen option of its own (2026-12-21): OK, or not again for this game. */
    data object OwnWide : PauseScreen
    /**
     * The library's question about a recovery state, before a start from outside Joey64: [minutesBefore] the game closed
     * it was written, or [leftAt] > 0 when it was closed in the background.
     */
    data class Recover(val gameTitle: String, val minutesBefore: Int, val leftAt: Long) : PauseScreen
    /**
     * Continue on Play's Ask for a start from another launcher (2026-11-30):
     * the library's "Pick where to start" (E4) over the game screen before the game starts. [cover] is the game's
     * box art when Joey64 has it.
     */
    /** One of Save sync's questions before the game starts (sync/SyncCenter). */
    class SyncQuestion(val game: String, val ask: com.joeysretro.joey64.sync.SyncAsk) : PauseScreen
    data class PickStart(val gameTitle: String, val states: List<com.joeysretro.joey64.states.GameStates.SlotFile>,
                         val cover: com.joeysretro.joey64.launcher.boxart.Cover? = null) : PauseScreen
    /**
     * Netplay (mockup 2026-11-10, screen 1): [player]'s pause menu has the game stopped for everyone. No buttons;
     * it goes by itself when they're back. B opens this player's own menu.
     */
    data class NetPaused(val player: Int, /** From the room's list, null before it arrives. */ val name: String? = null) : PauseScreen
    /** Netplay screen 5: the games no longer match. Keep playing, or Leave the room ([host]: End for everyone). */
    data class NetOutOfStep(val host: Boolean) : PauseScreen
    /** Netplay, the host: [player] left (player-left popup, 2026-11-05). The game is paused for everyone while it's up. */
    data class NetLeft(val player: Int, val name: String? = null) : PauseScreen
    /**
     * Auto's driver trial (gputry mockup 2026-11-15, screens 1-2): [failed] didn't start parallel-RDP and the game
     * screen restarts with [next]. Over the (black) game, which keeps running; no rows, B quits to the library.
     * [speed]: a faster driver's try didn't start, and [next] is the one in use (drvspeed mockup, screen 3).
     */
    data class GpuTry(val failed: String, val next: String, val either: Boolean, val steps: List<GpuStep>, val progress: Float,
                      val speed: Boolean = false) : PauseScreen
    /** No driver worked (screens 3b-3c): starts with GLideN64, the game paused until answered. [reportsOn]: Send reports is on. */
    data class GpuNone(val steps: List<GpuStep>, val reportsOn: Boolean) : PauseScreen
    /**
     * Preparing graphics (prepgfx mockup 2026-12-07): over the black screen before the first frame, while the core
     * builds this game's saved pipeline list with real compiles (the first start after a shader-changing update). [left]:
     * seconds left, null before there's a rate; [done] == [total] says Starting.
     */
    /** [importWait]: the launch handoff's wait for the import warm-up (its own text); false: the update wait's text. */
    data class Preparing(val game: String, val done: Int, val total: Int, val left: Long?, val hotkeyButton: Int = android.view.KeyEvent.KEYCODE_BUTTON_SELECT,
                         val importWait: Boolean = false) : PauseScreen
    /** The game's file is still being read from slow storage, before anything runs (LoadingGame, 2026-12-25). */
    data class Loading(val game: String, val progress: com.joeysretro.joey64.launcher.library.Progress?) : PauseScreen
    /** The pause menu's Hardcore row, Off to On (part B mockup 2026-11-16, screen 2): "Turn on Hardcore?", Cancel focused. */
    data object HardcoreOn : PauseScreen
}

/** One line of the driver trial's list: ✕ failed with its reason, ▶ starting now, · later, ✓ what runs. */
data class GpuStep(val mark: Mark, val text: String) { enum class Mark { Failed, Now, Later, Good } }

/** The driver trial cards' words and lists (gputry mockup 2026-11-15), from the chain's names and the trial's history. */
object GpuTrialCard {
    /** The renderer's name (not translated). */
    const val GLIDE = "GLideN64"

    /**
     * A trial reason as the card shows it. The history keeps the English reason (saved, and the reports' driverRule reads
     * it), so the known ones are matched as codes here; anything else is shown as saved.
     */
    fun reasonText(words: Words, why: String): String = when (why) {
        com.joeysretro.joey64.GpuTrial.NO_PICTURE, com.joeysretro.joey64.GpuTrial.NO_SWAPCHAIN -> words.get(R.string.gputrial_why_no_picture)
        com.joeysretro.joey64.GpuTrial.STOPPED -> words.get(R.string.gputrial_why_stopped)
        "doesn't load on this GPU" -> words.get(R.string.gputrial_why_no_load)
        "no Vulkan" -> words.get(R.string.gputrial_why_no_vulkan)
        "no Vulkan 1.1" -> words.get(R.string.gputrial_why_no_vulkan11)
        "no Vulkan 1.1 features" -> words.get(R.string.gputrial_why_no_vulkan11_features)
        "no 8- or 16-bit storage" -> words.get(R.string.gputrial_why_no_storage)
        "not in this build" -> words.get(R.string.gputrial_why_not_in_build)
        else -> why
    }

    /** Screen 3 of the drvspeed mockup: [tried] showed no picture, the game screen starts again on [back]. */
    fun speedCard(words: Words, tried: String, back: String) = PauseScreen.GpuTry(tried, back, false,
        listOf(GpuStep(GpuStep.Mark.Failed, words.get(R.string.gputrial_step_failed, tried, words.get(R.string.gputrial_why_no_picture))),
            GpuStep(GpuStep.Mark.Good, words.get(R.string.gputrial_step_back, back))), 0.6f, speed = true)

    /** [names]: the chain's drivers; [history]: level to reason; [level]: this start's ([names].size: GLideN64). */
    fun steps(words: Words, names: List<String>, history: List<Pair<Int, String>>, level: Int): List<GpuStep> {
        val none = level >= names.size
        val rows = names.mapIndexed { i, n ->
            val why = history.lastOrNull { it.first == i }?.second
            when {
                why != null -> GpuStep(GpuStep.Mark.Failed, words.get(R.string.gputrial_step_failed, n, reasonText(words, why)))
                i == level -> GpuStep(GpuStep.Mark.Now, words.get(R.string.gputrial_step_starting, n))
                else -> GpuStep(GpuStep.Mark.Later, n)
            }
        }
        return rows + if (none) GpuStep(GpuStep.Mark.Good, GLIDE) else GpuStep(GpuStep.Mark.Later, words.get(R.string.gputrial_step_glide_later, GLIDE))
    }

    /** The card for a start at [level] after failures; null on a first try, when nothing failed yet, or at GLideN64. */
    fun tryCard(words: Words, names: List<String>, history: List<Pair<Int, String>>, level: Int): PauseScreen.GpuTry? {
        val last = history.lastOrNull() ?: return null
        if (level >= names.size) return null
        return PauseScreen.GpuTry(names.getOrElse(last.first) { words.get(R.string.gputrial_the_driver) }, names[level], history.size >= 2,
            steps(words, names, history, level), (level + 0.5f) / (names.size + 1))
    }
}

/**
 * [s] with each `<b>…</b>` part in [style] (the strings mark the bold words so a translation can move them); the tags
 * come from strings.xml, the names put in them are plain.
 */
internal fun boldParts(s: String, style: SpanStyle): AnnotatedString = buildAnnotatedString {
    var rest = s
    while (true) {
        val a = rest.indexOf("<b>"); val b = rest.indexOf("</b>", a + 3)
        if (a < 0 || b < 0) { append(rest); break }
        append(rest.substring(0, a))
        withStyle(style) { append(rest.substring(a + 3, b)) }
        rest = rest.substring(b + 4)
    }
}

/** What the Controller disconnected popup's rows do. */
enum class DisconnectChoice { BuiltIn, Touch, WithoutThem, Quit }

enum class MenuRow { Resume, Save, Load, Disk, GameSettings, Paks, Cheats, Report, Hardcore, Achievements }

/** One cell of the slot picker. [savedAt] null: nothing in the slot. [picture]: the PNG beside the state, if any. */
data class SlotView(val slot: Int, val name: String, val savedAt: Long?, val picture: ImageBitmap?,
    val label: com.joeysretro.joey64.states.StateLabels.Label = com.joeysretro.joey64.states.StateLabels.Label("")) {
    /** Its own name, else the slot's. */
    val title get() = label.name.ifEmpty { name }
}

/** What the pause menu and the slot picker do. */
interface PauseActions {
    /** [PauseScreen.PickStart]'s answer: a slot, FRESH, or null (B: nothing starts); [always] = Y, Always do this. */
    fun pickStartAnswered(slot: Int?, always: Boolean) {}
    /** [PauseScreen.Recover]'s answer: true = Continue, false = Delete it, null = Not now (B too). */
    fun recoverAnswered(carryOn: Boolean?) {}
    /** [PauseScreen.SyncQuestion]'s answer. */
    fun syncAnswered(answer: com.joeysretro.joey64.sync.SyncAsk.Answer) {}
    fun resume()
    fun openSave()
    /** Whether Save state opens the slots; false when it saves to the next one at once. */
    val savePicks: Boolean get() = true
    fun openLoad()
    /** Start on a state in the picker: its name and pin, a copy of an auto save state in the first empty slot, and Delete. The picker comes back up to date. */
    fun labelState(save: Boolean, slot: Int, label: com.joeysretro.joey64.states.StateLabels.Label) {}
    fun keepState(save: Boolean, slot: Int) {}
    fun deleteState(save: Boolean, slot: Int) {}
    fun openGameSettings()
    /** Back from Game settings to the menu; what can change in game does now, the rest on Restart now or the next start. */
    fun closeGameSettings()
    /** The in-game Picture panel changed Shader, Sides or Overlay: the paused picture is drawn again with it. */
    fun pictureChanged() {}
    /** Game settings › Video's rows that open their panel over the game in this play (VideoPanel.PANEL_ROWS). */
    val videoPanelRows: Set<String> get() = emptySet()
    /** One of those panels saved a change, of [k]: it applies now, and the paused picture is drawn again with it. */
    fun videoChanged(k: com.joeysretro.joey64.video.VideoKey?) {}
    /** The menu's Game settings value: "3 changed" or "Global". */
    val gameSettingsLabel: String get() = ""
    fun restartNow()
    /** Restart fresh: no state written or loaded (the Expansion Pak turned off). */
    fun restartFresh() {}
    fun restartLater()
    /** Paks (paksmenu mockup 2026-11-17, screens 5-6): the card over the paused game. */
    fun openPaks() {}
    /** The disk in a 64DD game's drive ("": none); null for every other game, which has no Change disk row. */
    val diskNow: String? get() = null
    fun openDisks() {}
    /** Back from Paks to the menu; Controller, Rumble Pak and None take effect when the game resumes. */
    fun closePaks() {}
    /** The menu's Paks value: "Rumble Pak", or "P1 Rumble · P2 Transfer". */
    val paksLabel: String get() = ""
    fun openCheats()
    /** Back from Cheats to the menu; the cheats on now are what the game runs. */
    fun closeCheats()
    /** Report a problem: whether this game can have the row, the row, Send, and back to the menu. */
    val canReport: Boolean get() = false
    fun openReport() {}
    fun sendReport(what: com.joeysretro.joey64.reports.ProblemReports.What, picture: Boolean) {}
    fun openAchievements()
    fun closeAchievements()
    /** The sign-in popup closed (signed in, or B): back to the game. */
    fun closeSignIn()
    /** A row of the Controller disconnected popup. */
    fun disconnectChoice(choice: DisconnectChoice) {}
    /** The new controller card: a player (0-3), or -1 for Not now. */
    fun newPadPick(player: Int) {}
    /** The new controller card's Connecting rows changed (saved for the device). */
    fun newPadSettings(settings: com.joeysretro.joey64.controls.ConnectSettings) {}
    /** Not enough space to save: OK or B, back to the game. */
    fun closeNoSpace() {}
    /** The game's own widescreen option popup: OK or B, or [never] Don't show again for this game. */
    fun ownWideAnswered(never: Boolean) {}
    /** In a netplay room: the menu greys Save state, Load state, Cheats and Reset, and Quit is Leave the room. */
    val inRoom: Boolean get() = false
    /** In a netplay room: the menu's line under its title (screen 2), "Players 1 and 3 are waiting for you". */
    val netLine: String? get() = null
    /** Netplay screen 1's B: this player's own pause menu. */
    fun netMenu() {}
    /** Netplay: Keep playing (out of step) or Carry on without them (player left). */
    fun netCarryOn() {}
    /** Netplay: Leave the room, or the host's End for everyone. */
    fun netLeave() {}
    /** The driver trial card's B: back to the library (the start doesn't count against the driver). */
    fun gpuQuit() {}
    /** [PauseScreen.Preparing]'s B: start the game now. */
    /** [PauseScreen.Preparing]'s Quit: stop and go back, nothing saved (the game hasn't run). */
    fun prepareQuit() {}
    /** Back on the loading screen ([PauseScreen.Loading]): the start is given up. */
    fun loadingBack() {}
    /** The end card's rows: Start with GLideN64, or ([send]) send what happened first (Send reports off). */
    fun gpuStart(send: Boolean) {}
    /** Cheats' "Press GameShark button": back to the game with the button held for a second. */
    fun pressGameShark()
    fun reset()
    fun quit()
    /** The Quit row's name, from Controls > Hotkeys > Quit game ("Quit to library" or "Quit and exit Joey64"). */
    val quitLabel: String get() = "Quit to library"
    /**
     * RetroAchievements Hardcore for this play (part B mockup 2026-11-16, option A): null when the menu has no
     * Hardcore row (not available, not signed in, a netplay room), else whether it's on. On, Load state and Cheats are
     * locked and the hint row says why (2026-11-04).
     */
    val hardcore: Boolean? get() = null
    /** The hint row's right end in the menu: the time of day, and the battery (none: no battery line). */
    fun clock(): String = ""
    fun battery() = com.joeysretro.joey64.onscreen.BatteryNow()
    /** The Hardcore row: On goes Off at once (back to the game with a pop-up), Off asks first ([PauseScreen.HardcoreOn]). */
    fun hardcoreRow() {}
    /** The question's answer: Restart in Hardcore ([restart]), or Cancel / B back to the menu. */
    fun hardcoreOn(restart: Boolean) {}
    /** Back from the picker to the menu. */
    fun backToMenu(from: MenuRow)
    fun pick(save: Boolean, slot: Int)
    /** The picker's undo row: Undo save state ([save]) or Undo load state; closes the menu and shows the hotkey's pop-up. */
    fun undo(save: Boolean) {}
}

/**
 * The pause menu on Back and the slot picker it opens, in one popup window whose contents change
 * (the game's popups' lesson: a window closed for the next one let the undimmed screen flash through).
 *  - **Menu** (mockup, 2026-11-05): the game's name, Resume, Save state with the slot it
 *    saves to, Load state, then Reset and Quit to library. Game settings, Controls, Cheats and
 *    Achievements join it as they're built. B and Back resume.
 *  - **Slot picker** (mockup): Auto then Slots 1-10 (then Auto 2 ..., Settings › Saves), four to a row as 100 x 75 dp pictures,
 *    the selected slot's name and date at the right of the title. Saving can't go to Auto (dimmed:
 *    quitting writes it). A on an empty slot when loading does nothing. B goes back to the menu.
 */
@Composable
fun PausePopup(screen: PauseScreen, title: String, saveSlotName: String, now: Long, actions: PauseActions) {
    if (screen is PauseScreen.GameSettings) {
        com.joeysretro.joey64.launcher.screens.InGameGameSettings(com.joeysretro.joey64.launcher.gamesettings.GameRef(screen.saveName, title), onPictureChanged = { actions.pictureChanged() },
            videoRows = actions.videoPanelRows, onVideoChanged = { actions.videoChanged(it) }) { actions.closeGameSettings() }
        return
    }
    if (screen is PauseScreen.Paks) {
        com.joeysretro.joey64.launcher.screens.PaksPopup(screen.saveName, com.joeysretro.joey64.launcher.components.gameName(title)) { actions.closePaks() }
        return
    }
    if (screen is PauseScreen.Cheats) {
        com.joeysretro.joey64.launcher.screens.InGameCheats(screen.game,
            com.joeysretro.joey64.launcher.screens.GameSharkRow(screen.gameSharkKeys) { actions.pressGameShark() }) { actions.closeCheats() }
        return
    }
    if (screen is PauseScreen.Report) {
        ReportProblemPopup(com.joeysretro.joey64.launcher.components.gameName(title), screen.picture, onSend = { what, picture -> actions.sendReport(what, picture) }) { actions.backToMenu(MenuRow.Report) }
        return
    }
    if (screen is PauseScreen.SignIn) {
        com.joeysretro.joey64.launcher.screens.InGameSignIn { actions.closeSignIn() }
        return
    }
    if (screen is PauseScreen.Achievements) {
        com.joeysretro.joey64.launcher.screens.InGameAchievements(title, screen.focusId, focusBoard = screen.board,
            backLabel = stringResource(if (screen.toGame) R.string.pause_ach_back_to_game else R.string.pause_ach_back_to_menu)) { actions.closeAchievements() }
        return
    }
    if (screen is PauseScreen.Disconnected) { DisconnectedPopup(screen, actions); return }
    if (screen is PauseScreen.SyncQuestion) { androidx.compose.runtime.key(screen) { com.joeysretro.joey64.launcher.screens.SyncQuestionPopup(screen.game, screen.ask) { actions.syncAnswered(it) } }; return }
    if (screen is PauseScreen.NewPad) {
        androidx.compose.runtime.key(screen.card) {
            com.joeysretro.joey64.launcher.screens.NewControllerCard(screen.card, { actions.newPadSettings(it) }) { actions.newPadPick(it) }
        }
        return
    }
    if (screen is PauseScreen.NetPaused || screen is PauseScreen.NetOutOfStep || screen is PauseScreen.NetLeft) { NetplayPopup(screen, actions); return }
    if (screen is PauseScreen.GpuTry || screen is PauseScreen.GpuNone) { GpuTrialPopup(screen, actions); return }
    if (screen is PauseScreen.Preparing) { PreparingPopup(screen, actions); return }
    if (screen is PauseScreen.Loading) { com.joeysretro.joey64.launcher.components.LoadingGame(screen.game, screen.progress) { actions.loadingBack() }; return }
    if (screen is PauseScreen.HardcoreOn) {
        // Takes the menu's place (one card at a time); Cancel and B go back to the menu's Hardcore row.
        JoeyDialog(onDismiss = { actions.hardcoreOn(false) }, hints = listOf(Hint("A", stringResource(R.string.hint_select)), Hint("B", stringResource(R.string.hint_cancel))), width = 470.dp) {
            Column {
                PopupTitle(stringResource(R.string.pause_hardcore_on_title),
                    stringResource(R.string.pause_hardcore_on_text, com.joeysretro.joey64.launcher.components.gameName(title)))
                com.joeysretro.joey64.launcher.components.JoeyRow(stringResource(R.string.pause_hardcore_on_cancel), Modifier.initialFocus(),
                    detail = stringResource(R.string.pause_hardcore_on_cancel_line)) { actions.hardcoreOn(false) }
                com.joeysretro.joey64.launcher.components.JoeyRow(stringResource(R.string.pause_hardcore_on_restart)) { actions.hardcoreOn(true) }
            }
        }
        return
    }
    if (screen is PauseScreen.Recover) {
        com.joeysretro.joey64.launcher.screens.RecoveryPopup(screen.gameTitle, screen.minutesBefore, screen.leftAt) { actions.recoverAnswered(it) }
        return
    }
    if (screen is PauseScreen.PickStart) {
        val cover by com.joeysretro.joey64.launcher.boxart.rememberCover(screen.cover)
        com.joeysretro.joey64.launcher.screens.PickStartPopup(screen.gameTitle, screen.states, null, cover) { slot, always -> actions.pickStartAnswered(slot, always) }
        return
    }
    if (screen is PauseScreen.Disks) {
        val back = { actions.backToMenu(MenuRow.Disk) }
        JoeyDialog(onDismiss = back, hints = listOf(Hint("A", stringResource(R.string.hint_select)), Hint("B", stringResource(R.string.hint_back))), width = 470.dp) {
            Column {
                PopupTitle(stringResource(R.string.pause_change_disk), driveLine(screen.now.orEmpty()))
                // Upright, what a disk is goes under its name: beside it, the name got a few letters.
                androidx.compose.foundation.layout.BoxWithConstraints(Modifier.weight(1f, fill = false)) {
                val under = maxWidth < 380.dp
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    screen.rows.forEachIndexed { i, r ->
                        if (r.title == null) com.joeysretro.joey64.launcher.components.JoeyRow(stringResource(R.string.disk_take_out), Modifier.initialFocus(i == 0),
                            detail = stringResource(R.string.disk_take_out_line)) { r.pick() }
                        else {
                            val mark = when (r.mark) {
                                com.joeysretro.joey64.disks.Disks.Mark.Asked -> stringResource(R.string.disk_asked)
                                com.joeysretro.joey64.disks.Disks.Mark.Start -> stringResource(R.string.disk_start)
                                com.joeysretro.joey64.disks.Disks.Mark.None -> null
                            }
                            com.joeysretro.joey64.launcher.components.JoeyRow(r.title, Modifier.initialFocus(i == 0),
                                value = mark.takeUnless { under }, detail = mark.takeIf { under }) { r.pick() }
                        }
                    }
                }
                }
            }
        }
        return
    }
    if (screen is PauseScreen.DiskMissing) {
        JoeyDialog(onDismiss = { actions.closeNoSpace() }, hints = listOf(Hint("A", stringResource(R.string.hint_ok)), Hint("B", stringResource(R.string.hint_back_to_game))), width = 470.dp) {
            Column {
                PopupTitle(stringResource(R.string.disk_state_title), if (screen.title.isEmpty()) stringResource(R.string.disk_state_text_unknown)
                    else stringResource(R.string.disk_state_text, screen.title))
                JoeyOption(stringResource(R.string.common_ok), Modifier.initialFocus()) { actions.closeNoSpace() }
            }
        }
        return
    }
    if (screen is PauseScreen.NoSpace || screen == PauseScreen.NotRestarted) {
        JoeyDialog(onDismiss = { actions.closeNoSpace() }, hints = listOf(Hint("A", stringResource(R.string.hint_ok)), Hint("B", stringResource(R.string.hint_back_to_game))), width = 470.dp) {
            Column {
                if (screen is PauseScreen.NoSpace) PopupTitle(stringResource(com.joeysretro.joey64.saves.NoSpace.TITLE), screen.text)
                else PopupTitle(stringResource(R.string.ingame_not_restarted_title), stringResource(R.string.ingame_not_restarted_text))
                JoeyOption(stringResource(R.string.common_ok), Modifier.initialFocus()) { actions.closeNoSpace() }
            }
        }
        return
    }
    if (screen == PauseScreen.OwnWide) {
        JoeyDialog(onDismiss = { actions.ownWideAnswered(false) }, hints = listOf(Hint("A", stringResource(R.string.hint_select)), Hint("B", stringResource(R.string.hint_back_to_game))), width = 470.dp) {
            Column {
                PopupTitle(stringResource(R.string.ingame_ownwide_title), stringResource(R.string.ingame_ownwide_text))
                JoeyOption(stringResource(R.string.common_ok), Modifier.initialFocus()) { actions.ownWideAnswered(false) }
                JoeyOption(stringResource(R.string.ingame_ownwide_never)) { actions.ownWideAnswered(true) }
            }
        }
        return
    }
    val picker = screen as? PauseScreen.Picker
    val restart = screen as? PauseScreen.Restart
    val hardcore = androidx.compose.runtime.remember(screen) { actions.hardcore }
    // The slot the picker's focus is on: Auto while saving has no A (it's dimmed, quitting writes it).
    var pickerAt by androidx.compose.runtime.remember(picker) { androidx.compose.runtime.mutableIntStateOf(picker?.focus ?: -1) }
    val hSelect = stringResource(R.string.hint_select)
    val hBack = stringResource(R.string.hint_back)
    val hMove = stringResource(R.string.hint_move)
    val hSave = stringResource(R.string.hint_save)
    val hLoad = stringResource(R.string.hint_load)
    val hLater = stringResource(R.string.hint_later)
    val hResume = stringResource(R.string.hint_resume)
    val hUndo = stringResource(R.string.hint_undo)
    val hOptions = stringResource(R.string.hint_options)
    // Start (or holding a cell on a touch screen) on a state opens its options (save-states mockup 2026-12-26).
    var optionsOf by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf<Int?>(null) }
    val pickerCell = picker?.slots?.firstOrNull { it.slot == pickerAt }
    val hints = when {
        restart != null -> listOf(Hint("A", hSelect), Hint("B", hLater))
        picker == null -> listOf(Hint("A", hSelect), Hint("B", hResume))
        pickerAt == PauseScreen.Picker.UNDO_ROW -> listOf(Hint("A", hUndo), Hint("B", hBack))
        pickerCell?.savedAt != null -> listOfNotNull(Hint("A", if (picker.save) hSave else hLoad).takeIf { !picker.save || !offForSave(pickerCell) }, Hint("Start", hOptions), Hint("B", hBack))
        picker.save && com.joeysretro.joey64.states.StateSlots.isAuto(pickerAt) -> listOf(Hint("D-pad", hMove), Hint("B", hBack))
        else -> listOf(Hint("A", if (picker.save) hSave else hLoad), Hint("D-pad", hMove), Hint("B", hBack))
    }
    val hardcoreHint = stringResource(R.string.pause_hardcore_load_locked)
    // The time and the battery (clock-battery mockup 2026-12-26, picture 2), read again while the menu is up.
    val words = com.joeysretro.joey64.launcher.text.rememberWords()
    var status by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(actions.clock() to actions.battery()) }
    LaunchedEffect(Unit) { while (true) { status = actions.clock() to actions.battery(); kotlinx.coroutines.delay(2_000) } }
    val statusEnds = listOfNotNull(status.first.takeIf { it.isNotEmpty() }?.let { HintEnd(it) },
        com.joeysretro.joey64.onscreen.BatteryLeft.line(words, status.second)?.let { HintEnd(it, dim = true) })
    val menuEnds = if (screen !is PauseScreen.Menu) emptyList() else if (hardcore == true) listOf(HintEnd(hardcoreHint)) + statusEnds else statusEnds
    JoeyDialog(
        onDismiss = { if (restart != null) actions.restartLater() else actions.resume() },
        hints = hints,
        onOptions = if (pickerCell?.savedAt != null) ({ optionsOf = pickerCell.slot }) else null,
        interceptBack = { if (picker != null) { actions.backToMenu(if (picker.save) MenuRow.Save else MenuRow.Load); true } else false },
        // Five slot pictures to a row once older quit saves make it longer than three rows of four.
        width = when { restart != null -> 470.dp; picker == null -> 300.dp; picker.slots.size > 12 -> 564.dp; else -> 454.dp },
        wrap = screen is PauseScreen.Menu,
        // Hardcore on: the hint row says why Load state and Cheats are locked (2026-11-04).
        hintEnd = menuEnds.firstOrNull()?.text, hintMore = menuEnds.drop(1),
    ) {
        val landing = LocalFocusLanding.current
        LaunchedEffect(screen) { landing?.arm() }
        when (screen) {
            is PauseScreen.Menu -> Column {
                // A 64DD game has a row more, with a line under it: its name takes two lines at most, so Quit stays in view.
                val disk = androidx.compose.runtime.remember(screen) { actions.diskNow }
                val lines = if (disk == null) Int.MAX_VALUE else 2
                if (hardcore == null) PopupTitle(com.joeysretro.joey64.launcher.components.gameName(title), maxLines = lines)
                else Row(verticalAlignment = Alignment.Top) {
                    // The play's mode at the title's right (2026-11-04; part B mockup 2026-11-16, screens 2 and 6).
                    Column(Modifier.weight(1f)) { PopupTitle(com.joeysretro.joey64.launcher.components.gameName(title), maxLines = lines) }
                    Text(stringResource(if (hardcore) R.string.pause_tag_hardcore else R.string.pause_tag_casual), style = JoeyTheme.type.note,
                        color = if (hardcore) JoeyTheme.colors.gold else JoeyTheme.colors.textDim,
                        modifier = Modifier.padding(end = JoeyTheme.spacing.rowPadH, top = 6.dp))
                }
                // Netplay screen 2: only the line is new; the menu is today's.
                val netLine = androidx.compose.runtime.remember(screen) { actions.netLine }
                if (netLine != null) Text(netLine, style = JoeyTheme.type.note, color = JoeyTheme.colors.gold,
                    modifier = Modifier.padding(horizontal = JoeyTheme.spacing.rowPadH).padding(bottom = 6.dp))
                val room = androidx.compose.runtime.remember(screen) { actions.inRoom }
                // The rows scroll under the title: on a short screen (the Thor at 1080p) the card ran out of
                // room and squeezed the last row, Quit, to a thin line with no text. Focus brings a row into view.
                Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                val saveState = stringResource(R.string.pause_save_state)
                val loadState = stringResource(R.string.pause_load_state)
                val cheats = stringResource(R.string.pause_cheats)
                JoeyOption(stringResource(R.string.pause_resume), Modifier.initialFocus(screen.from == MenuRow.Resume)) { actions.resume() }
                // Netplay screen 6: greyed in a room, with the pop-up's words.
                if (room) {
                    NetBlockedRow(saveState)
                    NetBlockedRow(loadState)
                } else {
                JoeyOption(saveState, Modifier.initialFocus(screen.from == MenuRow.Save), value = if (actions.savePicks) "$saveSlotName  ›" else saveSlotName) { actions.openSave() }
                if (hardcore == true) com.joeysretro.joey64.launcher.components.JoeyRow(loadState, Modifier.initialFocus(screen.from == MenuRow.Load),
                    value = "›", enabled = false, lock = true) {}
                else JoeyOption(loadState, Modifier.initialFocus(screen.from == MenuRow.Load), value = "›") { actions.openLoad() }
                }
                disk?.let { now ->
                    com.joeysretro.joey64.launcher.components.JoeyRow(stringResource(R.string.pause_change_disk), Modifier.initialFocus(screen.from == MenuRow.Disk),
                        value = "›", detail = driveLine(now), detailMaxLines = 1) { actions.openDisks() }
                }
                PopupDivider()
                JoeyOption(stringResource(R.string.pause_game_settings), Modifier.initialFocus(screen.from == MenuRow.GameSettings),
                    value = androidx.compose.runtime.remember(screen) { actions.gameSettingsLabel } + "  ›") { actions.openGameSettings() }
                // Only when RetroAchievements knows the game (signed in, and it has a set).
                val hasSet = com.joeysretro.joey64.launcher.screens.activeCasualGame() != null ||
                    androidx.compose.runtime.remember(screen) { com.joeysretro.joey64.achievements.RaBridge.gameInfo() != "null" ||
                    com.joeysretro.joey64.achievements.RaBridge.debugCache != null }
                if (hasSet) JoeyOption(stringResource(R.string.pause_achievements), Modifier.initialFocus(screen.from == MenuRow.Achievements), value = "›") { actions.openAchievements() }
                // This play's Hardcore, only when it can be picked and outside a netplay room.
                if (hardcore != null) JoeyOption(stringResource(R.string.pause_hardcore), Modifier.initialFocus(screen.from == MenuRow.Hardcore),
                    value = stringResource(if (hardcore) R.string.common_on else R.string.common_off) + "  ›") { actions.hardcoreRow() }
                if (room) NetBlockedRow(cheats)
                else if (hardcore == true) com.joeysretro.joey64.launcher.components.JoeyRow(cheats, Modifier.initialFocus(screen.from == MenuRow.Cheats),
                    value = "›", enabled = false, lock = true) {}
                else JoeyOption(cheats, Modifier.initialFocus(screen.from == MenuRow.Cheats), value = "›") { actions.openCheats() }
                JoeyOption(stringResource(R.string.pause_paks), Modifier.initialFocus(screen.from == MenuRow.Paks),
                    value = androidx.compose.runtime.remember(screen) { actions.paksLabel } + "  ›") { actions.openPaks() }
                PopupDivider()
                if (androidx.compose.runtime.remember(screen) { actions.canReport })
                    JoeyOption(stringResource(R.string.pause_report), Modifier.initialFocus(screen.from == MenuRow.Report), value = "›") { actions.openReport() }
                val reset = stringResource(R.string.pause_reset)
                if (room) NetBlockedRow(reset) else JoeyOption(reset) { actions.reset() }
                if (room) JoeyOption(com.joeysretro.joey64.netplay.NetplayWords.leave(com.joeysretro.joey64.launcher.text.rememberWords())) { actions.netLeave() }
                else JoeyOption(actions.quitLabel) { actions.quit() }
                }
            }
            is PauseScreen.Picker -> SlotGrid(screen, now, onFocus = { pickerAt = it }, onUndo = { actions.undo(screen.save) },
                onOptions = { optionsOf = it }) { actions.pick(screen.save, it) }
            // In Hardcore (mockup A 2026-11-16, joey64-notes hardcore-restart.png): the line says a restart goes
            // Casual, Later is focused and keeps the change for the next start.
            // The Expansion Pak turned off (E1, 2026-12-10): a fresh restart, nothing loaded, so Hardcore isn't touched.
            is PauseScreen.Restart -> if (screen.fresh) Column {
                PopupTitle(stringResource(R.string.pause_restart_title), screen.subtitle)
                com.joeysretro.joey64.launcher.components.JoeyRow(stringResource(R.string.pause_restart_later), Modifier.initialFocus()) { actions.restartLater() }
                com.joeysretro.joey64.launcher.components.JoeyRow(stringResource(R.string.pause_restart_fresh)) { actions.restartFresh() }
            } else if (hardcore == true) Column {
                // PopupTitle's layout, with the Casual part brighter as drawn.
                Column(Modifier.padding(horizontal = JoeyTheme.spacing.rowPadH).padding(bottom = 6.dp)) {
                    Text(stringResource(R.string.pause_restart_title), style = JoeyTheme.type.popupTitle, color = JoeyTheme.colors.text)
                    Text(boldParts(stringResource(R.string.pause_restart_hardcore_text, screen.subtitle),
                        SpanStyle(color = JoeyTheme.colors.text, fontWeight = FontWeight.SemiBold)),
                        style = JoeyTheme.type.note, color = JoeyTheme.colors.textDim)
                }
                com.joeysretro.joey64.launcher.components.JoeyRow(stringResource(R.string.pause_restart_later), Modifier.initialFocus(),
                    detail = stringResource(R.string.pause_restart_later_hardcore)) { actions.restartLater() }
                com.joeysretro.joey64.launcher.components.JoeyRow(stringResource(R.string.pause_restart_casual),
                    detail = stringResource(R.string.pause_restart_casual_line)) { actions.restartNow() }
            } else Column {
                PopupTitle(stringResource(R.string.pause_restart_title), screen.subtitle)
                com.joeysretro.joey64.launcher.components.JoeyRow(stringResource(R.string.pause_restart_now), Modifier.initialFocus(),
                    detail = stringResource(R.string.pause_restart_now_line)) { actions.restartNow() }
                com.joeysretro.joey64.launcher.components.JoeyRow(stringResource(R.string.pause_restart_later),
                    detail = stringResource(R.string.pause_restart_later_line)) { actions.restartLater() }
            }
            is PauseScreen.Disks, is PauseScreen.DiskMissing, is PauseScreen.Paks, is PauseScreen.Cheats, is PauseScreen.Achievements, is PauseScreen.GameSettings, PauseScreen.SignIn, is PauseScreen.Report,
            is PauseScreen.Disconnected, is PauseScreen.NewPad, is PauseScreen.NoSpace, PauseScreen.NotRestarted, PauseScreen.OwnWide, is PauseScreen.NetPaused, is PauseScreen.NetOutOfStep, is PauseScreen.NetLeft,
            is PauseScreen.GpuTry, is PauseScreen.GpuNone, PauseScreen.HardcoreOn, is PauseScreen.PickStart, is PauseScreen.SyncQuestion, is PauseScreen.Recover, is PauseScreen.Preparing, is PauseScreen.Loading -> {}
        }
    }
    val cell = picker?.slots?.firstOrNull { it.slot == optionsOf && it.savedAt != null }
    if (cell != null) com.joeysretro.joey64.launcher.screens.StateOptionsPopup(cell.name,
        SlotDates.label(com.joeysretro.joey64.launcher.text.rememberWords(), cell.savedAt!!, now), cell.label,
        auto = com.joeysretro.joey64.states.StateSlots.isAuto(cell.slot), keepIn = picker.keepIn, onDismiss = { optionsOf = null },
        onLabel = { actions.labelState(picker.save, cell.slot, it) },
        onKeep = { optionsOf = null; actions.keepState(picker.save, cell.slot) },
        onDelete = { optionsOf = null; actions.deleteState(picker.save, cell.slot) })
}

/** Save state doesn't save here: quitting writes the auto ones, and nothing writes over a pinned one. */
@Composable
private fun driveLine(now: String) = if (now.isEmpty()) stringResource(R.string.disk_drive_empty)
    else stringResource(R.string.disk_in_drive, now)

private fun offForSave(s: SlotView) = com.joeysretro.joey64.states.StateSlots.isAuto(s.slot) || s.label.pinned

@Composable
private fun SlotGrid(picker: PauseScreen.Picker, now: Long, onFocus: (Int) -> Unit, onUndo: () -> Unit, onOptions: (Int) -> Unit, onPick: (Int) -> Unit) {
    val c = JoeyTheme.colors
    val words = com.joeysretro.joey64.launcher.text.rememberWords()
    var focused by remember(picker) { mutableIntStateOf(picker.focus) }
    Column(Modifier.padding(horizontal = 2.dp)) {
        val sel = picker.slots.firstOrNull { it.slot == focused }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
            PopupTitle(stringResource(if (picker.save) R.string.pause_save_state else R.string.pause_load_state))
            // A long name is cut short, not what follows it.
            if (sel != null) Row(Modifier.weight(1f).padding(start = 10.dp, end = 10.dp, bottom = 8.dp), horizontalArrangement = Arrangement.End) {
                val madeOnQuit = stringResource(R.string.pause_slot_made_on_quit)
                val empty = stringResource(R.string.pause_slot_empty)
                val unpin = stringResource(R.string.state_pinned_unpin)
                val part = @Composable { text: androidx.compose.ui.text.AnnotatedString, m: Modifier ->
                    Text(text, m, style = JoeyTheme.type.small, color = c.textDim, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                }
                val name = buildAnnotatedString {
                    withStyle(SpanStyle(color = c.text, fontWeight = FontWeight.Bold)) { append(sel.name) }
                    if (sel.label.name.isNotEmpty()) append(" · " + sel.label.name)
                }
                // Auto and pinned ones, dimmed when saving: says why (greyed items take focus, 2026-11-12).
                val state = if (picker.save && sel.label.pinned) unpin else if (picker.save && com.joeysretro.joey64.states.StateSlots.isAuto(sel.slot)) madeOnQuit
                    else (sel.savedAt?.let { SlotDates.label(words, it, now) } ?: empty)
                val oneLine = @Composable { Row {
                    part(name, Modifier.weight(1f, fill = false))
                    part(androidx.compose.ui.text.AnnotatedString(" · $state"), Modifier)
                } }
                // On a narrow screen a name and state that don't fit on one line get one each.
                if (com.joeysretro.joey64.launcher.layout.LocalScreenLayout.current.widthDp >= 520f) oneLine()
                else com.joeysretro.joey64.launcher.components.FirstThatFits(oneLine) {
                    Column(horizontalAlignment = Alignment.End) { part(name, Modifier); part(androidx.compose.ui.text.AnnotatedString(state), Modifier) }
                }
            }
        }
        // Slots past 10 (Increment save state automatically, 2026-12-14) can be many: the grid scrolls, focus brings its row in.
        com.joeysretro.joey64.launcher.components.OutlineRoom {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.heightIn(max = 400.dp).verticalScroll(rememberScrollState())
            .padding(horizontal = 8.dp, vertical = 10.dp)) { // 10 dp: room for a focused cell's outline inside the scroll's clip
            // Older quit saves (Settings › Saves) make it longer than three rows of four: five to a row then.
            // The cells share the row's width (fixed 100 dp cells overflowed the popup: the last column came out narrower,
            // and "Auto save state 2" wrapped into its edge, Odin 2 Portal 2026-11-13).
            val perRow = if (picker.slots.size > 12) 5 else 4
            for (row in picker.slots.chunked(perRow)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    for (s in row) {
                        val off = picker.save && offForSave(s)
                        SlotCell(s, off, now, initial = s.slot == picker.focus, onFocused = { focused = s.slot; onFocus(s.slot) },
                            modifier = Modifier.weight(1f), onOptions = if (s.savedAt == null) null else ({ onOptions(s.slot) })) {
                            if (picker.save || s.savedAt != null) onPick(s.slot)
                        }
                    }
                    repeat(perRow - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
        }
        // Undomenu2 mockup 2026-11-23: the window's undo, under the slots, only with something to undo (Down from
        // the bottom row reaches it). Its value: the save it puts back, or the slot it goes back to before.
        if (picker.undo != null) {
            PopupDivider()
            com.joeysretro.joey64.launcher.components.JoeyRow(
                stringResource(if (picker.save) R.string.pause_slot_undo_save else R.string.pause_slot_undo_load),
                value = picker.undo,
                detail = stringResource(if (picker.save) R.string.pause_slot_undo_save_line else R.string.pause_slot_undo_load_line),
                // The header names the slot being undone (2026-11-29; mockup screen 3 kept the last slot
                // passed in the grid, Slot 9 after going down through it). The hints change too.
                onFocused = { if (it) { picker.undoSlot?.let { s -> focused = s }; onFocus(PauseScreen.Picker.UNDO_ROW) } },
                onClick = onUndo,
            )
        }
    }
}

@Composable
private fun SlotCell(s: SlotView, off: Boolean, now: Long, initial: Boolean, onFocused: () -> Unit, modifier: Modifier = Modifier,
                     onOptions: (() -> Unit)? = null, onClick: () -> Unit) {
    val c = JoeyTheme.colors
    val words = com.joeysretro.joey64.launcher.text.rememberWords()
    val (source, focused) = rememberFocusState()
    LaunchedEffect(focused) { if (focused) onFocused() }
    val shape = RoundedCornerShape(6.dp)
    Box(
        modifier
            .widthIn(max = 100.dp).height(75.dp)
            // The outline before the dimming: a dimmed cell takes focus too and its outline shows in full.
            .coverSelection(focused, 6.dp)
            .alpha(if (off) 0.35f else 1f)
            .clip(shape)
            .joeyFill(c.chip, shape)
            .then(if (initial) Modifier.initialFocus() else Modifier)
            // A dimmed cell is still a focus stop (as greyed rows are, 2026-11-12); A does nothing on it.
            .pressable(source, onLongClick = onOptions, onClick = { if (!off) onClick() }),
    ) {
        if (s.picture != null) {
            Image(s.picture, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            // The name over the picture, on a dark fade (light text in both themes: it sits on the game's picture).
            // One that takes more lines than one is in the middle, with the whole picture dimmed behind it.
            val room = com.joeysretro.joey64.launcher.layout.LocalScreenLayout.current
            var wraps by remember(s.title, room, androidx.compose.ui.platform.LocalDensity.current) { androidx.compose.runtime.mutableStateOf(false) }
            val fade = DarkColors.surface.copy(alpha = 0.92f)
            Box(
                (if (wraps) Modifier.fillMaxSize().background(DarkColors.surface.copy(alpha = 0.7f)).padding(horizontal = 6.dp)
                else Modifier.align(Alignment.BottomStart).fillMaxWidth().background(Brush.verticalGradient(listOf(Color.Transparent, fade)))
                    .padding(start = 6.dp, end = 6.dp, top = 12.dp, bottom = 4.dp)),
                contentAlignment = if (wraps) Alignment.Center else Alignment.TopStart,
            ) {
                Text(s.title, onTextLayout = { if (it.lineCount > 1) wraps = true },
                    textAlign = if (wraps) androidx.compose.ui.text.style.TextAlign.Center else null, style = JoeyTheme.type.thumbLabel, color = if (focused) c.accent else DarkColors.text, maxLines = 3,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            }
        } else {
            // A name that takes three lines has the cell to itself.
            var tall by remember(s.title) { androidx.compose.runtime.mutableStateOf(false) }
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                Text(s.title, onTextLayout = { tall = it.lineCount > 2 }, style = JoeyTheme.type.thumbLabel, color = if (focused && c.isDark) c.accent else c.text,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center, maxLines = 3, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 4.dp))
                Spacer(Modifier.size(2.dp))
                // A state with no picture beside it (one RetroArch saved without): its date in place of "Empty".
                if (!tall) Text(s.savedAt?.let { SlotDates.label(words, it, now) } ?: stringResource(R.string.pause_slot_empty), style = JoeyTheme.type.label, color = c.textDim,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center, maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 4.dp))
            }
        }
        if (s.label.pinned) Icon(painterResource(R.drawable.ic_pin), contentDescription = stringResource(R.string.state_pinned), tint = c.gold,
            modifier = Modifier.align(Alignment.TopEnd).padding(4.dp).background(DarkColors.surface.copy(alpha = 0.7f), RoundedCornerShape(4.dp)).padding(2.dp).size(12.dp))
    }
}

/**
 * Controller disconnected (problem screens, scratchpad build_problems2.py, 2026-11-08): the
 * game is paused and carries on by itself when the controller comes back (MainActivity closes this then). Use built-in
 * controls when the device has them, else Use touch controls for player 1 (the touch controls show for now), Carry on without them for
 * players 2-4, Quit to library. B does nothing: the game waits.
 */
@Composable
private fun DisconnectedPopup(screen: PauseScreen.Disconnected, actions: PauseActions) {
    JoeyDialog(onDismiss = {}, hints = listOf(Hint("A", stringResource(R.string.hint_select))), width = 470.dp) {
        Column {
            var first = true
            fun firstFocus(): Modifier = if (first) { first = false; Modifier.initialFocus() } else Modifier
            val builtIn = stringResource(R.string.pause_disc_built_in)
            val touch = stringResource(R.string.pause_disc_touch)
            val without = stringResource(R.string.pause_disc_without)
            if (screen.atStart) {
                // Newpad3 mockup 2026-11-17, screen 8: the same card when the controller wasn't there at the start.
                PopupTitle(stringResource(R.string.pause_disc_not_connected, screen.name), stringResource(R.string.pause_disc_not_connected_line, screen.player + 1))
                if (screen.builtIn) com.joeysretro.joey64.launcher.components.JoeyRow(builtIn, firstFocus(),
                    detail = stringResource(R.string.pause_disc_plays_on, screen.player + 1)) { actions.disconnectChoice(DisconnectChoice.BuiltIn) }
                else if (screen.touch) com.joeysretro.joey64.launcher.components.JoeyRow(touch, firstFocus(),
                    detail = stringResource(R.string.pause_disc_plays_on, 1)) { actions.disconnectChoice(DisconnectChoice.Touch) }
                if (screen.player > 0) com.joeysretro.joey64.launcher.components.JoeyRow(without, firstFocus(),
                    detail = stringResource(R.string.pause_disc_sits_out, screen.player + 1)) { actions.disconnectChoice(DisconnectChoice.WithoutThem) }
                com.joeysretro.joey64.launcher.components.JoeyRow(actions.quitLabel, firstFocus(), detail = stringResource(R.string.pause_disc_back_to_library)) {
                    actions.disconnectChoice(DisconnectChoice.Quit) }
                return@Column
            }
            val after = stringResource(R.string.pause_disc_text, screen.player + 1)
            val text = androidx.compose.ui.text.buildAnnotatedString {
                pushStyle(androidx.compose.ui.text.SpanStyle(fontWeight = androidx.compose.ui.text.font.FontWeight.Bold, color = JoeyTheme.colors.text))
                append(screen.name); pop()
                append(after)
            }
            PopupTitle(stringResource(R.string.pause_disc_title))
            com.joeysretro.joey64.launcher.components.PromptText(text)
            if (screen.builtIn) JoeyOption(builtIn, firstFocus()) { actions.disconnectChoice(DisconnectChoice.BuiltIn) }
            else if (screen.touch) JoeyOption(touch, firstFocus()) { actions.disconnectChoice(DisconnectChoice.Touch) }
            if (screen.player > 0) JoeyOption(without, firstFocus()) { actions.disconnectChoice(DisconnectChoice.WithoutThem) }
            JoeyOption(actions.quitLabel, firstFocus()) { actions.disconnectChoice(DisconnectChoice.Quit) }
        }
    }
}

/** A pause menu row that does nothing in a netplay room (netplay mockup 2026-11-10, screen 6): greyed, with the pop-up's words. */
@Composable
private fun NetBlockedRow(label: String) =
    com.joeysretro.joey64.launcher.components.JoeyRow(label, enabled = false, detail = com.joeysretro.joey64.netplay.NetplayWords.blocked(com.joeysretro.joey64.launcher.text.rememberWords())) {}

/**
 * Auto's driver trial, said on screen (gputry mockup 2026-11-15, scratchpad build_gputry.py):
 *  - **Getting parallel-RDP going on this device** (screens 1-2): which driver didn't start and which one the game screen
 *    restarts with, the list with each driver's result, and a bar. Nothing to press; B quits to the library.
 *  - **parallel-RDP can't run on this device yet** (3b-3c): every driver failed, so GLideN64; Start with GLideN64, and with
 * Send reports off also Send what happened, then start (this one report only). B starts with GLideN64 (2026-11-29).
 */
@Composable
private fun GpuTrialPopup(screen: PauseScreen, actions: PauseActions) {
    val c = JoeyTheme.colors
    val bold = SpanStyle(fontWeight = FontWeight.SemiBold, color = c.text)
    when (screen) {
        is PauseScreen.GpuTry -> JoeyDialog(onDismiss = { actions.gpuQuit() }, hints = listOf(Hint("B", stringResource(R.string.hint_quit_to_library))), width = 470.dp) {
            Column {
                PopupTitle(stringResource(if (screen.speed) R.string.gputrial_speed_title else R.string.gputrial_try_title))
                val line = when {
                    screen.speed -> R.string.gputrial_speed_text
                    screen.either -> R.string.gputrial_either_text
                    else -> R.string.gputrial_first_text
                }
                com.joeysretro.joey64.launcher.components.PromptText(boldParts(stringResource(line, screen.failed, screen.next), bold))
                GpuSteps(screen.steps)
                Box(Modifier.padding(start = 8.dp, end = 8.dp, top = 2.dp, bottom = 10.dp).fillMaxWidth().height(4.dp)
                    .clip(RoundedCornerShape(2.dp)).background(c.separator)) {
                    Box(Modifier.fillMaxWidth(screen.progress.coerceIn(0f, 1f)).height(4.dp).background(c.accent))
                }
                // Something has to hold focus so B reaches the dialog; nothing to press (as NetPaused).
                Box(Modifier.size(1.dp).initialFocus().clearAndSetSemantics { }.pressable(rememberFocusState().first, onClick = {}))
            }
        }
        // B = Start with GLideN64, the safe answer (2026-11-29, TV audit: the card swallowed Back).
        is PauseScreen.GpuNone -> JoeyDialog(onDismiss = { actions.gpuStart(false) },
            hints = listOf(Hint("A", stringResource(if (screen.reportsOn) R.string.hint_start else R.string.hint_select)), Hint("B", stringResource(R.string.hint_start))), width = 470.dp) {
            Column {
                PopupTitle(stringResource(R.string.gputrial_none_title))
                val text = stringResource(R.string.gputrial_none_text, GpuTrialCard.GLIDE)
                val report = stringResource(R.string.gputrial_none_report)
                com.joeysretro.joey64.launcher.components.PromptText(boldParts(if (screen.reportsOn) text + "\n" + report else text, bold))
                GpuSteps(screen.steps)
                JoeyOption(stringResource(R.string.gputrial_start_glide, GpuTrialCard.GLIDE), Modifier.initialFocus()) { actions.gpuStart(false) }
                if (!screen.reportsOn) JoeyOption(stringResource(R.string.gputrial_send_then_start)) { actions.gpuStart(true) }
            }
        }
        else -> {}
    }
}

/**
     * Preparation finishes automatically. Back and outside taps must not bypass it.
 */
@Composable
private fun PreparingPopup(screen: PauseScreen.Preparing, actions: PauseActions) {
    val c = JoeyTheme.colors
    // The Quit hotkey (hotkey button + Start) quits here too: the card's window takes the keys, so the chord never reaches
    // the activity while it is up. Start alone does nothing: on a slow first start (RG353P, 15-17 s of builds) a Start meant
    // for the game quit it with nothing saved (rel16d-353, 2026-12-13).
    var hotkeyHeld by remember { androidx.compose.runtime.mutableStateOf(false) }
    JoeyDialog(onDismiss = {}, dismissible = false, hints = listOf(Hint("A", stringResource(R.string.hint_select))),
        onOptions = { if (hotkeyHeld) actions.prepareQuit() },
        onPadButton = { if (it == screen.hotkeyButton) hotkeyHeld = true },
        onPadButtonUp = { if (it == screen.hotkeyButton) hotkeyHeld = false }, width = 470.dp) {
        Column {
            PopupTitle(stringResource(R.string.prepgfx_title), com.joeysretro.joey64.launcher.components.gameName(screen.game))
            com.joeysretro.joey64.launcher.components.PromptText(androidx.compose.ui.text.AnnotatedString(stringResource(if (screen.importWait) R.string.prepgfx_import else R.string.prepgfx_text)))
            val frac = if (screen.total > 0) screen.done.toFloat() / screen.total else 0f
            Box(Modifier.padding(start = 8.dp, end = 8.dp, top = 2.dp).fillMaxWidth().height(4.dp)
                .clip(RoundedCornerShape(2.dp)).background(c.separator)) {
                Box(Modifier.fillMaxWidth(frac.coerceIn(0f, 1f)).height(4.dp).background(c.accent))
            }
            Row(Modifier.padding(start = 8.dp, end = 8.dp, top = 6.dp, bottom = 10.dp).fillMaxWidth()) {
                Text(stringResource(R.string.prepgfx_count, screen.done, screen.total), color = c.textDim, style = JoeyTheme.type.small,
                    modifier = Modifier.weight(1f))
                val right = when {
                    screen.done >= screen.total -> stringResource(R.string.prepgfx_starting)
                    screen.left != null -> stringResource(R.string.prepgfx_left, screen.left.toInt())
                    else -> null
                }
                if (right != null) Text(right, color = c.textDim, style = JoeyTheme.type.small)
            }
            com.joeysretro.joey64.launcher.components.JoeyButton(stringResource(R.string.prepgfx_quit), primary = false,
                modifier = Modifier.padding(start = 8.dp, end = 8.dp, bottom = 4.dp).fillMaxWidth().initialFocus()) { actions.prepareQuit() }
        }
    }
}

@Composable
private fun GpuSteps(steps: List<GpuStep>) {
    val c = JoeyTheme.colors
    Column(Modifier.padding(start = 8.dp, end = 8.dp, bottom = 10.dp)) {
        for (s in steps) {
            val (mark, colour) = when (s.mark) {
                GpuStep.Mark.Failed -> "✕" to c.error
                GpuStep.Mark.Now -> "▶" to c.accentText
                GpuStep.Mark.Later -> "·" to c.textFaint
                GpuStep.Mark.Good -> "✓" to c.textSecondary
            }
            Text("$mark  ${s.text}", color = colour, style = JoeyTheme.type.small)
        }
    }
}

/**
 * The in-game netplay popups (mockup 2026-11-10, scratchpad build_netplay3.py):
 *  - **Player N paused the game** (screen 1), on every other screen while that player's menu is open: no rows, B opens this
 *    player's own menu; MainActivity takes it away when they're back.
 *  - **The games are out of step** (screen 5), over the paused game: Keep playing, Leave the room (the host: End for everyone).
 *  - **Player N left the game** (the host; the player-left popup 2026-11-05): Carry on without them, Leave the room.
 * Its Wait row waits for rejoin (after the first testing build, 2026-11-10).
 */
@Composable
private fun NetplayPopup(screen: PauseScreen, actions: PauseActions) {
    val w = com.joeysretro.joey64.netplay.NetplayWords
    val words = com.joeysretro.joey64.launcher.text.rememberWords()
    when (screen) {
        is PauseScreen.NetPaused -> JoeyDialog(onDismiss = { actions.netMenu() }, hints = listOf(Hint("B", stringResource(R.string.hint_menu))), width = 470.dp) {
            Column {
                PopupTitle(w.pausedTitle(words, screen.player))
                val they = stringResource(R.string.pause_net_they)
                com.joeysretro.joey64.launcher.components.PromptText(buildAnnotatedString {
                    withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = JoeyTheme.colors.text)) { append(screen.name ?: they) }
                    append(w.pausedText(words))
                })
                // Something has to hold focus so B reaches the dialog; nothing to press.
                // TalkBack skips it: the clear comes before pressable, so pressable's button goes too (code audit 3, M33).
                Box(Modifier.size(1.dp).initialFocus().clearAndSetSemantics { }.pressable(rememberFocusState().first, onClick = {}))
            }
        }
        is PauseScreen.NetOutOfStep -> JoeyDialog(onDismiss = {}, hints = listOf(Hint("A", stringResource(R.string.hint_select))), width = 470.dp) {
            Column {
                PopupTitle(w.outOfStepTitle(words))
                com.joeysretro.joey64.launcher.components.PromptText(androidx.compose.ui.text.AnnotatedString(w.outOfStepText(words)))
                JoeyOption(stringResource(R.string.pause_net_keep_playing), Modifier.initialFocus()) { actions.netCarryOn() }
                JoeyOption(if (screen.host) w.endForEveryone(words) else w.leave(words)) { actions.netLeave() }
            }
        }
        is PauseScreen.NetLeft -> JoeyDialog(onDismiss = {}, hints = listOf(Hint("A", stringResource(R.string.hint_select))), width = 470.dp) {
            Column {
                PopupTitle(w.leftTitle(words, screen.player, screen.name))
                com.joeysretro.joey64.launcher.components.PromptText(androidx.compose.ui.text.AnnotatedString(w.leftText(words, screen.player)))
                JoeyOption(stringResource(R.string.pause_net_carry_on), Modifier.initialFocus()) { actions.netCarryOn() }
                JoeyOption(w.leave(words)) { actions.netLeave() }
            }
        }
        else -> {}
    }
}
