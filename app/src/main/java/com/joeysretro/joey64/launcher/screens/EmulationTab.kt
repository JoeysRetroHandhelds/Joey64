package com.joeysretro.joey64.launcher.screens

import com.joeysretro.joey64.launcher.components.PopupRows
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.joeysretro.joey64.JLog
import com.joeysretro.joey64.R
import com.joeysretro.joey64.launcher.text.Words
import com.joeysretro.joey64.launcher.text.rememberWords
import androidx.compose.ui.res.stringResource
import com.joeysretro.joey64.emulation.EmuAuto
import com.joeysretro.joey64.emulation.EmuChoices
import com.joeysretro.joey64.audio.AudioChoices
import com.joeysretro.joey64.audio.AudioKey
import com.joeysretro.joey64.audio.AudioSettings
import com.joeysretro.joey64.audio.AudioStore
import com.joeysretro.joey64.emulation.EmuKey
import com.joeysretro.joey64.emulation.EmuSettings
import com.joeysretro.joey64.emulation.EmuStore
import com.joeysretro.joey64.emulation.ExpansionPak
import com.joeysretro.joey64.emulation.SaveTypes
import com.joeysretro.joey64.launcher.components.DescriptionLine
import com.joeysretro.joey64.launcher.components.Hint
import com.joeysretro.joey64.launcher.components.JoeyDialog
import com.joeysretro.joey64.launcher.components.JoeyRow
import com.joeysretro.joey64.launcher.components.PopupTitle
import com.joeysretro.joey64.launcher.components.SectionLabel
import com.joeysretro.joey64.launcher.components.initialFocus
import com.joeysretro.joey64.launcher.controls.Control
import com.joeysretro.joey64.launcher.data.LibraryDb
import com.joeysretro.joey64.states.GameStates
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private data class GameOptions(val code: String? = null, val save: SaveTypes.Pick? = null, val runAhead: Boolean = true)

/**
 * Settings › Emulation (mockup, 2026-11-08: scratchpad build_emu.py). Left, Console: the
 * Expansion Pak, set for one game only (greyed on All games, and for a game that needs it). Right,
 * Advanced: Overclock, CPU core, Thermal fallback. For one game ([target]) a row set for it has the
 * dot and Y puts it back. Performance mode was dropped (2026-11-08: measured, no difference on the Thor).
 */
@Composable
fun EmulationTab(target: String?, onHints: (List<Hint>) -> Unit, onControl: (((Control) -> Boolean)?) -> Unit, modifier: Modifier = Modifier,
                 /** Game settings' changed row to open at. */
                 start: EmuKey? = null,
                 /** Over the paused game: the Expansion Pak row says it comes at the next fresh start (E1). */
                 inGame: Boolean = false, nav: PageNav = PageNav.none) {
    val context = LocalContext.current
    val words = rememberWords()
    val store = remember { EmuStore(context) }
    var version by remember { mutableIntStateOf(0) }
    @Suppress("UNUSED_EXPRESSION") version
    val all = remember(version) { store.all() }
    val own = remember(version, target) { target?.let { store.game(it) } ?: emptyMap() }
    val e = EmuSettings.resolve(all, own)
    // The focused row: an EmuKey's name, or one of the Speed group's ids (SPEED_*).
    val opened = remember { nav.page }
    val landId = remember(nav.page, nav.from) {
        if (start != null && nav.page == opened && nav.from == null) start.name else nav.start(when (nav.page) {
            null -> if (target == null) SettingsPage.FastForward.key else EmuKey.FrameSkip.name; SettingsPage.FastForward -> SPEED_FF; else -> EmuKey.RunAheadMethod.name })
    }
    var focused by remember(nav.page) { mutableStateOf(landId) }
    var popup by remember { mutableStateOf<EmuKey?>(null) }
    var speedPopup by remember { mutableStateOf<String?>(null) }
    var typing by remember { mutableStateOf(false) }
    // The Speed group (emuspeed_mock.png, 2026-11-11): the same settings as Controls › Hotkeys'
    // Fast-forward, Slow motion and Rewind popups, in hotkeys.json; the same for every game.
    val controls = remember { com.joeysretro.joey64.controls.ControlsStore(context) }
    var hk by remember { mutableStateOf(controls.hotkeys()) }
    fun setHk(f: (com.joeysretro.joey64.controls.Hotkeys) -> com.joeysretro.joey64.controls.Hotkeys) {
        val h = f(controls.hotkeys()); controls.saveHotkeys(h); hk = h
    }
    val sounds = remember { AudioStore(context) }
    val sound = remember(version) { AudioSettings.resolve(sounds.all(), null) }
    fun setSound(k: AudioKey, value: String?) { sounds.saveAll(if (value == null) sounds.all() - k else sounds.all() + (k to value)); version++ }
    val game = target != null
    // The game's header code, for Auto's pick and the Expansion Pak's needs list, and what Save type's Automatic gives it.
    val looked by key(target) {
        produceState(GameOptions()) {
            val t = target ?: return@produceState
            value = withContext(Dispatchers.IO) {
                try {
                    val g = LibraryDb.get(context).gameWithFile(t, GameStates::saveNameOf)
                    val save = g?.let { SaveTypes.load(context).pick(it.md5, it.headerKey, it.headerId, it.revision) }
                    GameOptions(g?.headerId, save, runAheadAvailable(context, t, g))
                } catch (x: Exception) {
                    JLog.e("Joey64Emu", "can't look up $t: $x")
                    GameOptions()
                }
            }
        }
    }
    val code = looked.code
    val savePick = looked.save
    // Automatic's line (savetype mockup): the type and where it comes from.
    val saveAutoLine = savePick?.let { p ->
        val type = EmuChoices.saveTypeLabel(words, p.type)
        when (p.how) {
            SaveTypes.How.List -> words.get(R.string.emu_save_auto_list, type)
            SaveTypes.How.GameId -> if (p.idName.isNullOrEmpty()) words.get(R.string.emu_save_auto_id_plain, type) else words.get(R.string.emu_save_auto_id, type, p.idName)
            SaveTypes.How.Header -> words.get(R.string.emu_save_auto_header, type)
            SaveTypes.How.Default -> words.get(R.string.emu_save_auto_default, type)
        }
    }
    val needsPak = ExpansionPak.needed(code)
    val smoother = remember { context.getSharedPreferences("device", android.content.Context.MODE_PRIVATE).let { p ->
        if (p.contains("smoother")) p.getBoolean("smoother", false) else null } }

    // From the store, not this composition's maps: the Y handler and popups can hold an older composition's
    // functions, which wrote the tab as it was then and undid the changes since (code audit 3, M26).
    fun set(k: EmuKey, value: String) {
        if (target == null) store.saveAll(store.all() + (k to value)) else store.saveGame(target, (store.game(target) ?: emptyMap()) + (k to value))
        version++
    }
    fun reset(k: EmuKey) {
        if (target == null) store.saveAll(store.all() - k) else store.saveGame(target, (store.game(target) ?: emptyMap()) - k)
        version++
    }
    // Greyed: the Expansion Pak on All games, or for a game that needs it.
    // Thermal fallback, now in Speed, is the same for every game like the rest of the group (emuspeed_mock screen 4).
    // Overclock while Hardcore is on (this play's, or Settings › RetroAchievements' for the next): greyed, "Normal in
    // Hardcore", as Video's 60 fps row (mockup hardcore-overclock, Settings row A, 2026-11-17).
    val hardcore = remember { com.joeysretro.joey64.achievements.RaHardcore.on() || com.joeysretro.joey64.achievements.RaHardcore.wanted(context) }
    fun fixed(k: EmuKey) = (k == EmuKey.ExpansionPak && (!game || needsPak)) || (k == EmuKey.Thermal && game) || (k == EmuKey.SaveType && !game) ||
        (k == EmuKey.RunAhead && !looked.runAhead) || k.fixedByHardcore(hardcore)
    // No dot on a greyed row: a game that needs the pak keeps it on whatever its file says.
    fun dot(k: EmuKey) = game && k in own && !fixed(k)
    fun autoGives(k: EmuKey): String? = when (k) {
        EmuKey.CpuCore -> if (game) words.get(R.string.emulation_auto_gives, EmuChoices.label(words, k, EmuAuto.cpuCore(code))) else null
        EmuKey.Overclock -> if (game) EmuAuto.overclock(code, smoother)?.let { words.get(R.string.emulation_auto_gives_device, EmuChoices.label(words, k, it)) } else null
        else -> null
    }

    fun keyOf(id: String) = EmuKey.entries.firstOrNull { it.name == id }
    fun fixedRow(id: String) = keyOf(id)?.let { fixed(it) } ?: game
    val defaults = com.joeysretro.joey64.controls.Hotkeys()
    /** Y on a Speed row: back to its default (they have no All games / game split). */
    fun speedReset(h: com.joeysretro.joey64.controls.Hotkeys, id: String) = when (id) {
        SPEED_FF -> h.copy(ffSpeed = defaults.ffSpeed); SPEED_FF_MODE -> h.copy(ffMode = defaults.ffMode)
        SPEED_SLOW -> h.copy(slowSpeed = defaults.slowSpeed); SPEED_SLOW_MODE -> h.copy(slowMode = defaults.slowMode)
        SPEED_RW -> h.copy(rewindOn = defaults.rewindOn); SPEED_RW_BACK -> h.copy(rewindSeconds = defaults.rewindSeconds); else -> h }
    fun resetSpeed(id: String) = setHk { speedReset(it, id) }

    // The handler is set once per target; it calls this composition's Y (with the game's needs list as loaded since)
    // through rememberUpdatedState.
    val onY by rememberUpdatedState {
        if (popup != null || speedPopup != null || fixedRow(focused) || navHints(words, focused) != null) false
        else { keyOf(focused)?.let { reset(it) } ?: soundKey(focused)?.let { setSound(it, null) } ?: resetSpeed(focused); true }
    }
    LaunchedEffect(target) {
        onControl { ctl -> if (ctl == Control.Search) onY() else false }
    }
    // Offered only when it would change something: the row isn't at its default, or the game has its own.
    val changed = keyOf(focused)?.let { if (game) it in own else e[it] != EmuSettings.resolve(emptyMap(), null)[it] }
        ?: soundKey(focused)?.let { sound[it] != AudioSettings.DEFAULTS[it] } ?: (speedReset(hk, focused) != hk)
    val y = if (!changed) null else Hint("Y", if (target == null || keyOf(focused) == null) stringResource(R.string.hint_reset_to_default) else stringResource(R.string.hint_use_global))
    val hBack = stringResource(R.string.hint_back)
    val hChange = stringResource(R.string.hint_change)
    val hints = if (navRow(focused)) navHints(words, focused)!! else when {
        fixedRow(focused) -> listOf(Hint("B", hBack))
        focused == SPEED_SLOW -> listOfNotNull(Hint("◀▶", hChange), y, Hint("B", hBack))
        else -> listOfNotNull(Hint("A", hChange), y, Hint("B", hBack))
    }

    // One list with the panel beside it (2026-11-11).
    val panel = remember(nav.page) { com.joeysretro.joey64.launcher.components.ListPanelState() }
    val allE = EmuSettings.resolve(all, null)
    val fk = keyOf(focused)
    val sameForAll = stringResource(R.string.emulation_same_for_all_help)
    // Run-ahead's device note (runahead mockup screen 2): the Resolution note's lower tier.
    val runAheadNote = remember { com.joeysretro.joey64.video.ResNote.runAhead(context) }?.let { stringResource(it) }
    /** A page's rows with their values, for the panel of the row that opens it. */
    fun inside(page: SettingsPage): List<Pair<String, String>> {
        fun k(k: EmuKey) = title(words, k) to EmuChoices.label(words, k, e[k])
        fun s(k: AudioKey) = soundTitle(words, k) to AudioChoices.label(words, k, sound[k])
        return if (page == SettingsPage.EmulationAdvanced) listOf(k(EmuKey.RunAheadMethod), k(EmuKey.CpuCore),
            if (hardcore) title(words, EmuKey.ViRefresh) to words.get(R.string.emulation_auto_in_hardcore) else k(EmuKey.ViRefresh))
        else listOf(words.get(R.string.emulation_row_ff_speed) to com.joeysretro.joey64.controls.Hotkeys.ffSpeedLabel(words, hk.ffSpeed),
            words.get(R.string.emulation_row_ff_mode) to words.get(hk.ffMode.label), words.get(R.string.emulation_row_slow_speed) to words.get(R.string.emulation_percent, hk.slowSpeed),
            words.get(R.string.emulation_row_slow_mode) to words.get(hk.slowMode.label), s(AudioKey.FfSound), s(AudioKey.KeepPitch), k(EmuKey.Thermal),
            words.get(R.string.emulation_row_rewind) to words.get(if (hk.rewindOn) R.string.common_on else R.string.common_off),
            words.get(R.string.emulation_row_rewind_back) to com.joeysretro.joey64.controls.Hotkeys.rewindSecondsLabel(words, hk.rewindSeconds))
    }
    fun speed(id: String) = soundKey(id)?.let { k ->
        val chs = AudioChoices.of(k)
        if (game) com.joeysretro.joey64.launcher.components.PanelInfo(soundTitle(words, k), sameForAll)
        else com.joeysretro.joey64.launcher.components.PanelInfo(soundTitle(words, k), words.get(if (k == AudioKey.FfSound) R.string.audio_ff_sound_help else R.string.audio_keep_pitch_help),
            chs.map { com.joeysretro.joey64.launcher.components.PanelChoice(it.label(words), it.detail(words), it.value == sound[k], it.experimental) }) { i -> setSound(k, chs[i].value) }
    } ?: speedInfo(words, id, hk, game, sameForAll, onExact = { typing = true }) { f -> setHk(f) }
    val info = if (navRow(focused)) navPanel(words, nav, focused, ::inside)!! else if (fk != null) {
        val help = when {
            fk == EmuKey.ExpansionPak && !game -> words.get(R.string.emulation_pak_all_help)
            fk == EmuKey.RunAhead && !looked.runAhead -> words.get(R.string.emulation_run_ahead_unavailable)
            fk == EmuKey.ExpansionPak && needsPak -> words.get(R.string.emulation_pak_needed_help)
            fk == EmuKey.SaveType && !game -> words.get(R.string.emulation_save_all_help)
            fk == EmuKey.SaveType -> describe(words, fk)
            fk == EmuKey.Thermal && game -> sameForAll
            fk == EmuKey.Overclock && hardcore -> words.get(R.string.emulation_overclock_hardcore_help, describe(words, fk))
            fk == EmuKey.ViRefresh && hardcore -> words.get(R.string.emulation_vi_hardcore_help)
            else -> (if (dot(fk)) words.get(R.string.emulation_changed_for_game, EmuChoices.label(words, fk, allE[fk])) + "\n\n" else "") + listOfNotNull(describe(words, fk), autoGives(fk)?.let { words.get(R.string.emulation_sentence, it) }).joinToString(" ")
        }
        if (fixed(fk)) com.joeysretro.joey64.launcher.components.PanelInfo(title(words, fk), help)
        else EmuChoices.of(fk).let { chs -> com.joeysretro.joey64.launcher.components.PanelInfo(title(words, fk), help,
            chs.map { com.joeysretro.joey64.launcher.components.PanelChoice(it.label(words), choiceDetail(words, fk, it, saveAutoLine), it.value == e[fk]) },
            note = when (fk) { EmuKey.RunAhead -> runAheadNote; EmuKey.FrameSkip -> frameSkipNote(words, e)
                EmuKey.ExpansionPak -> if (inGame) words.get(R.string.emulation_pak_next_fresh) else null
                EmuKey.SaveType -> words.get(R.string.emulation_save_note); else -> null }) { i -> set(fk, chs[i].value) } }
    } else speed(focused)

    key(nav.page) {
    com.joeysretro.joey64.launcher.components.ListPanel(panel, info, hints, onHints, modifier, own = com.joeysretro.joey64.launcher.gamesettings.rememberOwnLine(target == null, version, focused) { emulation() }) {
        @Composable
        fun row(k: EmuKey, label: String, value: String = EmuChoices.label(words, k, e[k]), experimental: Boolean = false) =
            JoeyRow(label, Modifier.initialFocus(focused == k.name), value = value, sideways = true, enabled = !fixed(k),
                dot = dot(k), experimental = experimental, choices = true, onFocused = { if (it) focused = k.name }) { if (!fixed(k) && !panel.enter()) popup = k }
        @Composable
        fun speedRow(id: String, label: String, value: String) =
            JoeyRow(label, Modifier.initialFocus(focused == id), value = value, sideways = true, enabled = !game, choices = id != SPEED_RW,
                onFocused = { if (it) focused = id }) {
                if (!game) {
                    if (id == SPEED_RW) setHk { it.copy(rewindOn = !it.rewindOn) } else if (!panel.enter()) speedPopup = id
                }
            }
        val same = stringResource(R.string.emulation_same_for_every_game)
        val more = stringResource(R.string.emulation_value_more)
        when (nav.page) {
            null -> {
                ForGameRow(nav, focused) { focused = it }
                SectionLabel(stringResource(R.string.emulation_section_speed))
                // The same for every game: only on Global.
                if (!game) PageRow(SettingsPage.FastForward, nav, focused) { focused = it }
                row(EmuKey.FrameSkip, stringResource(R.string.emulation_row_frame_skip))
                if (hardcore) row(EmuKey.Overclock, stringResource(R.string.emulation_row_overclock), stringResource(R.string.emulation_normal_in_hardcore))
                else row(EmuKey.Overclock, stringResource(R.string.emulation_row_overclock))
                SectionLabel(stringResource(R.string.settings_section_response))
                row(EmuKey.RunAhead, stringResource(R.string.emulation_row_run_ahead), experimental = true)
                // Set for one game only: neither does anything for every game.
                if (game) {
                    row(EmuKey.ExpansionPak, stringResource(R.string.emulation_row_expansion_pak), when {
                        needsPak -> stringResource(R.string.emulation_pak_needed)
                        else -> EmuChoices.label(words, EmuKey.ExpansionPak, e[EmuKey.ExpansionPak])
                    })
                    // Save type (savetype mockup 2026-12-11): one game only; Automatic says what it gives.
                    row(EmuKey.SaveType, stringResource(R.string.emulation_row_save_type), when {
                        e[EmuKey.SaveType] != "auto" -> EmuChoices.label(words, EmuKey.SaveType, e[EmuKey.SaveType])
                        savePick != null -> stringResource(R.string.emulation_save_auto_value, EmuChoices.saveTypeLabel(words, savePick.type))
                        else -> EmuChoices.label(words, EmuKey.SaveType, "auto")
                    })
                }
                SectionLabel(stringResource(R.string.settings_section_more))
                PageRow(SettingsPage.EmulationAdvanced, nav, focused, ADVANCED.any { dot(it) }) { focused = it }
            }
            SettingsPage.FastForward -> {
                val h = hk
                speedRow(SPEED_FF, stringResource(R.string.emulation_row_ff_speed), if (game) same else String.format(more, com.joeysretro.joey64.controls.Hotkeys.ffSpeedLabel(words, h.ffSpeed)))
                speedRow(SPEED_FF_MODE, stringResource(R.string.emulation_row_ff_mode), if (game) same else String.format(more, words.get(h.ffMode.label)))
                StepRow(stringResource(R.string.emulation_row_slow_speed), if (game) same else stringResource(R.string.emulation_percent, h.slowSpeed), com.joeysretro.joey64.controls.Hotkeys.SLOW_RANGE, h.slowSpeed, focused == SPEED_SLOW,
                    first = focused == SPEED_SLOW, enabled = !game, onFocused = { if (it) focused = SPEED_SLOW }) { v -> setHk { it.copy(slowSpeed = v) } }
                speedRow(SPEED_SLOW_MODE, stringResource(R.string.emulation_row_slow_mode), if (game) same else String.format(more, words.get(h.slowMode.label)))
                // How fast-forward and slow motion sound: Audio's own settings, the same for every game.
                speedRow(FF_SOUND, stringResource(R.string.audio_row_ff_sound), if (game) same else AudioChoices.label(words, AudioKey.FfSound, sound[AudioKey.FfSound]))
                speedRow(FF_PITCH, stringResource(R.string.audio_row_keep_pitch), if (game) same else AudioChoices.label(words, AudioKey.KeepPitch, sound[AudioKey.KeepPitch]))
                row(EmuKey.Thermal, stringResource(R.string.emulation_row_thermal), if (game) same else EmuChoices.label(words, EmuKey.Thermal, e[EmuKey.Thermal]))
                speedRow(SPEED_RW, stringResource(R.string.emulation_row_rewind), if (game) same else if (h.rewindOn) stringResource(R.string.common_on) else stringResource(R.string.common_off))
                speedRow(SPEED_RW_BACK, stringResource(R.string.emulation_row_rewind_back), com.joeysretro.joey64.controls.Hotkeys.rewindSecondsLabel(words, h.rewindSeconds).let { if (game) same else String.format(more, it) })
            }
            else -> {
                row(EmuKey.RunAheadMethod, stringResource(R.string.emulation_row_run_ahead_method))
                row(EmuKey.CpuCore, stringResource(R.string.emulation_row_cpu_core))
                if (hardcore) row(EmuKey.ViRefresh, stringResource(R.string.emulation_row_vi_refresh), stringResource(R.string.emulation_auto_in_hardcore))
                else row(EmuKey.ViRefresh, stringResource(R.string.emulation_row_vi_refresh))
            }
        }
    }
    }

    popup?.let { k ->
        EmuChoicePopup(k, e[k], autoGives(k), frameSkipNote(words, e).takeIf { k == EmuKey.FrameSkip }
            ?: words.get(R.string.emulation_save_note).takeIf { k == EmuKey.SaveType }, saveAutoLine, onDismiss = { popup = null }) { set(k, it); popup = null }
    }
    // The narrow screens' popups for the Speed group's choice rows (no panel there).
    if (typing) FfSpeedPad(stringResource(R.string.emulation_row_ff_speed), hk.ffSpeed, { typing = false }) { v -> typing = false; setHk { it.copy(ffSpeed = v) } }
    if (speedPopup == SPEED_FF) FfSpeedPopup(stringResource(R.string.emulation_row_ff_speed), hk.ffSpeed, { speedPopup = null }) { v -> speedPopup = null; setHk { it.copy(ffSpeed = v) } }
    else speedPopup?.let { id ->
        val i = speed(id)
        JoeyDialog(onDismiss = { speedPopup = null }, hints = listOf(Hint("A", stringResource(R.string.hint_select)), Hint("B", stringResource(R.string.hint_close))), width = 470.dp) {
            Column {
                PopupTitle(i.title, i.help)
                i.choices.forEachIndexed { n, ch ->
                    JoeyRow(ch.label, Modifier.initialFocus(ch.on), detail = ch.detail, experimental = ch.experimental,
                        set = ch.on) { i.onPick?.invoke(n); speedPopup = null }
                }
            }
        }
    }
}

/** The Emulation page of a row: the Advanced page's keys, fast-forward's (with the two sounds of Audio), or null for the tab. */
internal fun emuPage(k: EmuKey?): SettingsPage? = when (k) {
    in ADVANCED -> SettingsPage.EmulationAdvanced
    EmuKey.Thermal -> SettingsPage.FastForward
    else -> null
}
internal val ADVANCED = setOf(EmuKey.RunAheadMethod, EmuKey.CpuCore, EmuKey.ViRefresh)

private const val FF_SOUND = "ff_sound"
private const val FF_PITCH = "ff_pitch"
private fun soundKey(id: String) = when (id) { FF_SOUND -> AudioKey.FfSound; FF_PITCH -> AudioKey.KeepPitch; else -> null }
private fun soundTitle(words: Words, k: AudioKey) = words.get(if (k == AudioKey.FfSound) R.string.audio_row_ff_sound else R.string.audio_row_keep_pitch)

private const val SPEED_FF = "speed_ff"
private const val SPEED_FF_MODE = "speed_ff_mode"
private const val SPEED_SLOW = "speed_slow"
private const val SPEED_SLOW_MODE = "speed_slow_mode"
private const val SPEED_RW = "speed_rw"
private const val SPEED_RW_BACK = "speed_rw_back"

/** The Speed group's panel (emuspeed_mock): its help, which button turns it on, and the choices of a mode row. */
private fun speedInfo(words: Words, id: String, h: com.joeysretro.joey64.controls.Hotkeys, game: Boolean, sameForAll: String, /** Fast-forward's Exact. */ onExact: () -> Unit,
                      set: ((com.joeysretro.joey64.controls.Hotkeys) -> com.joeysretro.joey64.controls.Hotkeys) -> Unit):
    com.joeysretro.joey64.launcher.components.PanelInfo {
    fun button(a: com.joeysretro.joey64.controls.HotkeyAction) = words.get(R.string.emulation_line_button) to (if (h.keys[a] == null) words.get(R.string.emulation_button_not_set)
        else words.get(R.string.emulation_button_change, hotkeyValue(words, h, a)))
    fun g(help: String) = if (game) sameForAll else help
    val hk = com.joeysretro.joey64.controls.Hotkeys
    return when (id) {
        SPEED_FF -> com.joeysretro.joey64.launcher.components.PanelInfo(words.get(R.string.emulation_row_ff_speed),
            g(words.get(R.string.emulation_ff_speed_help)), if (game) emptyList() else ffSpeedChoices(words, h.ffSpeed),
            lines = listOf(button(com.joeysretro.joey64.controls.HotkeyAction.FastForward))) { i ->
                hk.FF_SPEEDS.getOrNull(i)?.let { v -> set { x -> x.copy(ffSpeed = v) } } ?: onExact() }
        SPEED_FF_MODE -> if (game) com.joeysretro.joey64.launcher.components.PanelInfo(words.get(R.string.emulation_row_ff_mode), sameForAll)
            else com.joeysretro.joey64.controls.FastForwardMode.entries.let { m ->
                com.joeysretro.joey64.launcher.components.PanelInfo(words.get(R.string.emulation_row_ff_mode), words.get(R.string.emulation_mode_help),
                    m.map { com.joeysretro.joey64.launcher.components.PanelChoice(words.get(it.label), words.get(it.detail), it == h.ffMode, it.experimental) }) { i ->
                    set { x -> x.copy(ffMode = m[i]) } } }
        SPEED_SLOW -> com.joeysretro.joey64.launcher.components.PanelInfo(words.get(R.string.emulation_row_slow_speed),
            g(words.get(R.string.emulation_slow_speed_help)),
            lines = listOf(button(com.joeysretro.joey64.controls.HotkeyAction.SlowMotion), words.get(R.string.emulation_slow_speed_range) to words.get(R.string.emulation_slow_speed_steps)))
        SPEED_SLOW_MODE -> if (game) com.joeysretro.joey64.launcher.components.PanelInfo(words.get(R.string.emulation_row_slow_mode), sameForAll)
            else com.joeysretro.joey64.controls.SlowMode.entries.let { m ->
                com.joeysretro.joey64.launcher.components.PanelInfo(words.get(R.string.emulation_row_slow_mode), words.get(R.string.emulation_mode_help),
                    m.map { com.joeysretro.joey64.launcher.components.PanelChoice(words.get(it.label), words.get(it.detail), it == h.slowMode) }) { i ->
                    set { x -> x.copy(slowMode = m[i]) } } }
        SPEED_RW -> com.joeysretro.joey64.launcher.components.PanelInfo(words.get(R.string.emulation_row_rewind),
            g(words.get(R.string.emulation_rewind_help)),
            lines = listOf(button(com.joeysretro.joey64.controls.HotkeyAction.Rewind),
                words.get(R.string.emulation_line_memory) to words.get(R.string.emulation_rewind_memory, hk.rewindMb(h.rewindSeconds, h.rewindEvery), hk.rewindSecondsLabel(words, h.rewindSeconds))))
        else -> if (game) com.joeysretro.joey64.launcher.components.PanelInfo(words.get(R.string.emulation_row_rewind_back), sameForAll)
            else hk.REWIND_SECONDS.let { secs ->
                com.joeysretro.joey64.launcher.components.PanelInfo(words.get(R.string.emulation_row_rewind_back), words.get(R.string.emulation_rewind_back_help),
                    secs.map { com.joeysretro.joey64.launcher.components.PanelChoice(hk.rewindSecondsLabel(words, it), words.get(R.string.emulation_about_mb, hk.rewindMb(it, h.rewindEvery)), it == h.rewindSeconds) }) { i ->
                    set { x -> x.copy(rewindSeconds = secs[i]) } } }
    }
}

private fun title(words: Words, k: EmuKey) = words.get(when (k) {
    EmuKey.Overclock -> R.string.emulation_row_overclock
    EmuKey.CpuCore -> R.string.emulation_row_cpu_core
    EmuKey.ExpansionPak -> R.string.emulation_row_expansion_pak
    EmuKey.Thermal -> R.string.emulation_row_thermal
    EmuKey.RunAhead -> R.string.emulation_row_run_ahead
    EmuKey.RunAheadMethod -> R.string.emulation_row_run_ahead_method
    EmuKey.FrameSkip -> R.string.emulation_row_frame_skip
    EmuKey.ViRefresh -> R.string.emulation_row_vi_refresh
    EmuKey.SaveType -> R.string.emulation_row_save_type
})

/** A choice's line; Save type's Automatic has the game's own ([SaveTypes]). */
private fun choiceDetail(words: Words, k: EmuKey, ch: com.joeysretro.joey64.emulation.EmuChoice, saveAutoLine: String?): String? =
    if (k == EmuKey.SaveType && ch.value == "auto") saveAutoLine else ch.detail(words)

/** The frameskip mockup's box (screen 2): run-ahead's extra frames are what fall behind, so the two don't mix. */
private fun frameSkipNote(words: Words, e: com.joeysretro.joey64.emulation.EmuSettings): String? =
    if (e[EmuKey.FrameSkip] != "off" && e[EmuKey.RunAhead] != "off")
        words.get(R.string.emulation_frame_skip_run_ahead_note) else null

/** The row's description without "Applies when the game next starts." (the popup says that in its note). */
private fun describeBody(words: Words, k: EmuKey): String = words.get(when (k) {
    EmuKey.Overclock -> R.string.emulation_overclock_help
    EmuKey.CpuCore -> R.string.emulation_cpu_core_help
    EmuKey.ExpansionPak -> R.string.emulation_expansion_pak_help
    EmuKey.Thermal -> R.string.emulation_thermal_help
    EmuKey.RunAhead -> R.string.emulation_run_ahead_help
    EmuKey.RunAheadMethod -> R.string.emulation_run_ahead_method_help
    EmuKey.FrameSkip -> R.string.emulation_frame_skip_help
    EmuKey.ViRefresh -> R.string.emulation_vi_refresh_help
    EmuKey.SaveType -> R.string.emulation_save_type_help
})

private fun describe(words: Words, k: EmuKey): String = words.get(R.string.emulation_help_and_applies, describeBody(words, k), words.get(R.string.emulation_applies_next_start))

/** The popup (mockup screens 3 to 5): the choices with their lines, the one in use filled, "Auto gives ..." under the title. */
@Composable
private fun EmuChoicePopup(k: EmuKey, current: String, autoGives: String?, note: String?, saveAutoLine: String?, onDismiss: () -> Unit, onPick: (String) -> Unit) {
    val words = rememberWords()
    JoeyDialog(onDismiss = onDismiss, hints = listOf(Hint("A", stringResource(R.string.hint_select)), Hint("B", stringResource(R.string.hint_close))), width = 500.dp) {
        Column {
            // The row's description (review sheet L9), then "Auto gives ..."; the note below says when it applies.
            PopupTitle(title(words, k), listOfNotNull(describeBody(words, k), autoGives).joinToString("\n"))
            if (k == EmuKey.RunAhead) { val ctx = LocalContext.current
                remember { com.joeysretro.joey64.video.ResNote.runAhead(ctx) }
                    ?.let { com.joeysretro.joey64.launcher.components.DeviceNote(stringResource(it)) } }
            PopupRows {
            note?.let { com.joeysretro.joey64.launcher.components.DeviceNote(it) }
            for (ch in EmuChoices.of(k)) {
                val on = ch.value == current
                JoeyRow(ch.label(words), Modifier.initialFocus(on), detail = choiceDetail(words, k, ch, saveAutoLine),
                    set = on) { onPick(ch.value) }
            }
            com.joeysretro.joey64.launcher.components.PopupNote(stringResource(R.string.emulation_applies_next_start))
            }
        }
    }
}

/** Both the saved setting and the interpolation warning follow the same game restrictions. */
internal fun runAheadAvailable(context: android.content.Context, target: String, g: com.joeysretro.joey64.launcher.data.LibraryGame?): Boolean =
    com.joeysretro.joey64.video.Interpolation.runAheadRuns(disk = g != null && g.headerId == null && g.headerKey == null, gameCode = g?.headerId,
        gameBoyGame = com.joeysretro.joey64.controls.TransferPakDb.let { it.takesPak(it.loadPakGames(context), g?.md5) } &&
            com.joeysretro.joey64.controls.GameBoyFiles.anyGoesIn(context, com.joeysretro.joey64.controls.ControlsStore(context).forGame(target).players))
