package com.joeysretro.joey64.launcher.gamesettings

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.joeysretro.joey64.JLog
import com.joeysretro.joey64.R
import com.joeysretro.joey64.audio.AudioChoices
import com.joeysretro.joey64.audio.AudioKey
import com.joeysretro.joey64.audio.AudioStore
import com.joeysretro.joey64.controls.ControlsStore
import com.joeysretro.joey64.controls.InputNames
import com.joeysretro.joey64.controls.N64Button
import com.joeysretro.joey64.controls.PlayerSetup
import com.joeysretro.joey64.controls.latchLabel
import com.joeysretro.joey64.controls.turboLabel
import com.joeysretro.joey64.emulation.EmuChoices
import com.joeysretro.joey64.emulation.EmuKey
import com.joeysretro.joey64.emulation.EmuStore
import com.joeysretro.joey64.emulation.ExpansionPak
import com.joeysretro.joey64.launcher.data.LibraryDb
import com.joeysretro.joey64.launcher.library.LibraryArrange
import com.joeysretro.joey64.launcher.text.Words
import com.joeysretro.joey64.launcher.text.rememberWords
import com.joeysretro.joey64.states.GameStates
import com.joeysretro.joey64.touch.TouchSettings
import com.joeysretro.joey64.touch.TouchStore
import com.joeysretro.joey64.video.AutoWide
import com.joeysretro.joey64.video.OwnWidescreen
import com.joeysretro.joey64.video.VideoStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The panel's line about games that don't follow Global: [lead] in the value colour, then [rest]. */
data class OwnLine(val lead: String, val rest: String) {
    /** For a line of text, as the narrow screens' description. */
    val text get() = lead + tail
    /** [rest] with the space before it; none after a full-width colon, which has its own. */
    val tail get() = when { rest.isEmpty() -> ""; lead.endsWith('：') -> rest; else -> " $rest" }
}

/** One game's own setting of a row: the game's name and the value, "" when the row holds more than one word can say. */
data class OwnSetting(val game: String, val value: String)

/** A library file for naming a game that has its own settings. */
data class OwnFile(val fileName: String, val title: String, val headerId: String?, val md5: String?)

/**
 * Which games have their own setting of each row, for Global's panels (mockup own-setting-1222): "Paper Mario has
 * its own: 16:9", or "5 games have their own: A, B, C and 2 more". Row ids are the pages' own focus ids. Read off the main
 * thread; a page asks for its own part only.
 */
class OwnSettings(private val video: VideoStore, private val emu: EmuStore, private val audio: AudioStore, private val controls: ControlsStore,
                  private val touch: TouchStore, private val words: Words, private val library: () -> List<OwnFile>) {
    private val model = GameSettingsModel(video, emu, audio, controls, touch, words)

    fun video(): Map<String, List<OwnSetting>> = video.all().let { global -> collect(video.gamesWithOwn()) { save, file ->
        model.videoChanges(save, global).filter { it.row != "ws" || widescreenWorks(file) }.groupBy { VIDEO_ROWS[it.row] ?: it.row.substringBefore(':').let { r -> if (r == "filters") "filt" else r } }
            .mapValues { (row, ch) -> ch.singleOrNull()?.value?.takeIf { row !in NO_VALUE }.orEmpty() }
    } }

    fun emulation(): Map<String, List<OwnSetting>> = collect(emu.gamesWithOwn()) { save, file ->
        // A game that needs the Expansion Pak keeps it, whatever its file says; Thermal fallback is the same for every game.
        emu.game(save).orEmpty().filterKeys { it != EmuKey.Thermal && !(it == EmuKey.ExpansionPak && ExpansionPak.needed(file?.headerId)) }
            .entries.associate { (k, v) -> k.name to EmuChoices.label(words, k, v) }
    }

    fun audio(): Map<String, List<OwnSetting>> = collect(audio.gamesWithOwn()) { save, _ ->
        audio.game(save).orEmpty().filterKeys { it in AudioKey.PER_GAME }.entries.associate { (k, v) -> k.name to AudioChoices.label(words, k, v) }
    }

    /** [player]'s rows on Controls. */
    fun controls(player: Int): Map<String, List<OwnSetting>> {
        val all = controls.all().players[player]
        return collect(controls.gamesWithOwn()) { save, _ ->
            val mine = controls.game(save)?.players?.get(player)?.copy(device = all.device) ?: return@collect emptyMap()
            controlRows(controls.ownRows(save)[player]).associateWith { controlValue(words, mine, it) }
        }
    }

    /** Touch controls' rows, with Player 1's Tap to hold and Macros, which that page shows too. */
    fun touch(): Map<String, List<OwnSetting>> {
        val rows = collect(touch.gamesWithOwn()) { save, _ ->
            val mine = touch.game(save) ?: return@collect emptyMap()
            touch.ownRows(save).associateWith { touchValue(mine, it) }
        }
        return rows + controls(0).filterKeys { it == "Tap" || it == "Macros" }
    }

    private fun widescreenWorks(f: OwnFile?) = f != null && (OwnWidescreen.where(f.headerId) != null || AutoWide.listed(f.md5))

    private fun collect(saves: List<String>, rows: (String, OwnFile?) -> Map<String, String>): Map<String, List<OwnSetting>> {
        if (saves.isEmpty()) return emptyMap()
        val want = saves.toSet()
        val files = HashMap<String, OwnFile>()
        for (f in library()) ControlsStore.safe(GameStates.saveNameOf(f.fileName)).let { if (it in want) files.putIfAbsent(it, f) }
        val own = saves.map { it to rows(it, files[it]) }.filter { it.second.isNotEmpty() }
        val names = names(own.map { (save, _) -> save to (files[save]?.title ?: save) })
        val out = HashMap<String, MutableList<OwnSetting>>()
        for ((save, r) in own) for ((row, value) in r) out.getOrPut(row) { ArrayList() } += OwnSetting(names.getValue(save), value)
        for (l in out.values) l.sortBy { it.game.lowercase() }
        return out
    }

    private fun controlRows(changed: Set<String>): Set<String> = buildSet {
        for (r in changed) if (r.startsWith("Feel.")) add("StickFeel") else add(r)
        if (N64Button.DPAD.any { it.name in changed }) add("DPad")
        if ("CHold" in changed || N64Button.C.any { it.name in changed }) add("C")
    }

    private fun touchValue(t: TouchSettings, row: String): String = when (row) {
        TouchSettings.ROW_PAGE -> words.get(t.pageSize.label)
        TouchSettings.ROW_SHOW -> words.get(t.show.label); TouchSettings.ROW_OPACITY -> pct(t.opacity)
        TouchSettings.ROW_COLOURS -> words.get(t.colours.label)
        TouchSettings.ROW_HAPTICS -> onOff(t.haptics); TouchSettings.ROW_HIDE -> TouchSettings.hideLabel(words, t.hideAfter)
        TouchSettings.ROW_STICK -> words.get(t.stick.label); TouchSettings.ROW_SENS -> pct(t.sensitivity)
        TouchSettings.ROW_DEAD -> pct(t.deadZone); TouchSettings.ROW_FULL -> pct(t.fullAt); TouchSettings.ROW_SLIDE -> onOff(t.slide)
        else -> ""
    }

    private fun pct(n: Int) = words.get(R.string.game_settings_percent, n)
    private fun onOff(on: Boolean) = words.get(if (on) R.string.common_on else R.string.common_off)

    companion object {
        /** What [s] has on [row]. */
        fun controlValue(words: Words, s: PlayerSetup, row: String): String = when (row) {
            "Stick" -> words.get(s.stick.label); "DeadZone" -> words.get(R.string.game_settings_percent, s.deadZone); "Pak" -> words.get(s.pak.label)
            "RumbleOn" -> words.get(s.rumbleOn.label); "RumbleStrength" -> words.get(R.string.game_settings_percent, s.rumbleStrength)
            "Second" -> words.get(if (s.second.on) R.string.common_on else R.string.common_off)
            "Tap" -> latchLabel(words, s.latch); "Turbo" -> turboLabel(words, s.turbo)
            "Macros" -> if (s.macros.isEmpty()) words.get(R.string.controls_none) else words.plural(R.plurals.controls_macros_count, s.macros.size, s.macros.size)
            "CHold" -> s.cHold?.let { InputNames.key(words, it.code, null, false) } ?: words.get(R.string.controls_none)
            "DPad" -> InputNames.group(words, s, N64Button.DPAD).orEmpty()
            "C" -> if (s.cHold != null) "" else InputNames.group(words, s, N64Button.C).orEmpty()
            else -> N64Button.entries.firstOrNull { it.name == row }?.let { InputNames.list(words, s.inputs(it), null) }.orEmpty()
        }

        /** [GameChange.row] to the Video tab's focus id, where they differ. */
        private val VIDEO_ROWS = mapOf("adv:renderer" to "rend", "adv:driver" to "drv", "adv:pacing" to "pace")
        /** Rows whose value on a game is only "Changed". */
        private val NO_VALUE = setOf("col")
        private const val NAMES = 3
        private const val NAME_MAX = 40

        /** Goes up when games' own settings may have changed outside the page (removed in "Settings for", a play). */
        var changes by mutableIntStateOf(0)

        /**
         * Each game's name as the line shows it, by save name: the short name; copies and hacks that would read the same get
         * their full title, and their file's name when that's the same too.
         */
        fun names(games: List<Pair<String, String>>): Map<String, String> {
            val full = games.associate { (save, title) -> save to LibraryArrange.tidyTitle(title) }
            val short = full.mapValues { LibraryArrange.shortTitle(it.value) }
            fun Map<String, String>.shared() = values.groupingBy { it.lowercase() }.eachCount().filterValues { it > 1 }.keys
            val sameShort = short.shared(); val sameFull = full.shared()
            return games.associate { (save, _) ->
                val s = short.getValue(save); val f = full.getValue(save)
                save to when { s.lowercase() !in sameShort -> s; f.lowercase() !in sameFull -> f; else -> save }
            }
        }

        fun line(words: Words, own: List<OwnSetting>?): OwnLine? {
            if (own.isNullOrEmpty()) return null
            own.singleOrNull()?.let { o ->
                return if (o.value.isEmpty()) OwnLine(words.get(R.string.own_one_plain, cut(o.game)), "") else OwnLine(words.get(R.string.own_one, cut(o.game)), o.value)
            }
            val named = own.take(NAMES).joinToString(words.get(R.string.own_separator)) { cut(it.game) }
            val more = own.size - NAMES
            return OwnLine(words.plural(R.plurals.own_many, own.size, own.size), if (more > 0) words.get(R.string.own_and_more, named, more) else named)
        }

        private fun cut(name: String) = if (name.length <= NAME_MAX) name else name.take(NAME_MAX - 1).trimEnd() + "…"

        fun of(context: Context, words: Words) = OwnSettings(VideoStore(context), EmuStore(context), AudioStore(context), ControlsStore(context), TouchStore(context), words) { LibraryDb.get(context).ownFiles() }
    }
}

/** The line for [row] on Global ([global]); null for a game, and while nothing is known. Read again when [version] changes. */
@Composable
fun rememberOwnLine(global: Boolean, version: Any?, row: String, read: OwnSettings.() -> Map<String, List<OwnSetting>>): OwnLine? {
    val context = LocalContext.current
    val words = rememberWords()
    val changes = OwnSettings.changes
    val own by produceState(emptyMap<String, List<OwnSetting>>(), global, version, changes) {
        value = if (!global) emptyMap() else withContext(Dispatchers.IO) {
            try { OwnSettings.of(context, words).read() } catch (e: Exception) { JLog.e("Joey64Games", "games with their own settings: $e"); emptyMap() }
        }
    }
    return if (!global) null else remember(own, row, words) { OwnSettings.line(words, own[row]) }
}
