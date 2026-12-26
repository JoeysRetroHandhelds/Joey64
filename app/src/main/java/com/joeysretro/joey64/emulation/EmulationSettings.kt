package com.joeysretro.joey64.emulation

import android.content.Context
import androidx.annotation.StringRes
import com.joeysretro.joey64.R
import com.joeysretro.joey64.launcher.text.Words
import com.joeysretro.joey64.JLog
import com.joeysretro.joey64.controls.ControlsStore
import org.json.JSONObject
import java.io.File

/**
 * Settings › Emulation (mockup, 2026-11-08: scratchpad build_emu.py, with these answers:
 * Thermal fallback moves here from Video, Overclock is Auto / Normal / 2x / 4x, the Expansion Pak
 * greys out for games that need it; Performance mode measured and dropped, 2026-11-08). Like Video: every
 * setting is a key with a string value; a game stores only the keys changed for it (the yellow
 * dot), and Y removes one. The Expansion Pak is set for one game only.
 */
enum class EmuKey(val key: String, val default: String) {
    Overclock("overclock", "auto"),
    CpuCore("cpu_core", "auto"),
    ExpansionPak("expansion_pak", "on"),
    Thermal("thermal", "off"),
    /**
     * Run-ahead (runahead mockup 2026-11-17, allowed in Hardcore, with the
     * device note): Off, or 1-4 frames, the host's N64_RUNAHEAD. Off by default on every
     * device; nothing turns it on but the user. The host leaves it off in a netplay room.
     */
    RunAhead("run_ahead", "off"),
    /**
     * Run-ahead method (queueoptions design 03): Standard runs the extra frames on every frame; Preemptive frames
     * (the host's N64_RA_METHOD=1) runs them again only when the buttons or sticks changed. It does nothing while
     * Run-ahead is off.
     */
    RunAheadMethod("run_ahead_method", "standard"),
    /**
     * Frame skip (frameskip mockup 2026-11-22, joey64-notes docs/img/frameskip.png; all three choices,
     * allowed in Hardcore, the run-ahead box shown): Off, When behind (the host's N64_FRAMESKIP=2: a frame is left
     * undrawn only while the audio runs low, never two in a row) or Every other frame (N64_FRAMESKIP=1). Off by default
     * on every device; parallel-RDP only; the host leaves it off in a netplay room.
     */
    FrameSkip("frame_skip", "off"),
    /**
     * VI refresh (issue #11, as M64Plus FZ's per-game ViRefresh): the core's mupen64plus-virefresh, cycles per
     * scanline. Auto is the core's own; 1500 fixes audio drifting from video in some PAL cutscenes (Perfect Dark,
     * Smash, Rayman 2, DK64 PAL). Changes the game's timing, so Hardcore plays use Auto.
     */
    ViRefresh("vi_refresh", "auto"),
    /**
     * Save type (savetype mockup 2026-12-11): the save chip the core gives the game, for one game only.
     * Automatic is the core's own pick ([SaveTypes]); a pick is the core's N64_SAVE_TYPE. Allowed in Hardcore. The save
     * file holds every chip's part, so switching never loses a save.
     */
    SaveType("save_type", "auto");

    fun fixedByHardcore(hardcore: Boolean) = hardcore && (this == Overclock || this == ViRefresh)

    companion object {
        fun of(key: String) = entries.firstOrNull { it.key == key }
        /** Set for one game only: All games shows it greyed. */
        val GAME_ONLY = setOf(ExpansionPak, SaveType)
        /** The same for every game: a game's file never holds it (an older one's is dropped when read). */
        val ALL_ONLY = setOf(Thermal)
        /** Every row is read when the game starts. */
        val AT_START = entries.toSet()
    }
}

data class EmuChoice(val value: String, @StringRes val label: Int, @StringRes val detail: Int? = null) {
    fun label(words: Words): String = words.get(label)
    fun detail(words: Words): String? = detail?.let { words.get(it) }
}

object EmuChoices {
    val overclock = listOf(
        EmuChoice("auto", R.string.emu_choice_auto, R.string.emu_choice_auto_detail),
        EmuChoice("normal", R.string.emu_choice_normal, R.string.emu_choice_normal_detail),
        EmuChoice("2x", R.string.emu_choice_2x, R.string.emu_choice_2x_detail),
        EmuChoice("4x", R.string.emu_choice_4x, R.string.emu_choice_4x_detail))
    val cpuCore = listOf(
        EmuChoice("auto", R.string.emu_choice_auto, R.string.emu_choice_auto_detail),
        EmuChoice("recompiler", R.string.emu_choice_recompiler, R.string.emu_choice_recompiler_detail),
        EmuChoice("interpreter", R.string.emu_choice_interpreter, R.string.emu_choice_interpreter_detail))
    val expansionPak = listOf(
        EmuChoice("on", R.string.common_on, R.string.emu_choice_pak_on_detail),
        EmuChoice("off", R.string.common_off, R.string.emu_choice_pak_off_detail))
    val thermal = listOf(
        EmuChoice("off", R.string.common_off),
        EmuChoice("on", R.string.common_on, R.string.emu_choice_thermal_on_detail))
    val runAhead = listOf(
        EmuChoice("off", R.string.common_off, R.string.emu_choice_run_ahead_off_detail),
        EmuChoice("1", R.string.emu_choice_run_ahead_1, R.string.emu_choice_run_ahead_1_detail),
        EmuChoice("2", R.string.emu_choice_run_ahead_2, R.string.emu_choice_run_ahead_2_detail),
        EmuChoice("3", R.string.emu_choice_run_ahead_3, R.string.emu_choice_run_ahead_3_detail),
        EmuChoice("4", R.string.emu_choice_run_ahead_4, R.string.emu_choice_run_ahead_4_detail))
    val runAheadMethod = listOf(
        EmuChoice("standard", R.string.emu_choice_run_ahead_standard, R.string.emu_choice_run_ahead_standard_detail),
        EmuChoice("preemptive", R.string.emu_choice_run_ahead_preemptive, R.string.emu_choice_run_ahead_preemptive_detail))
    val frameSkip = listOf(
        EmuChoice("off", R.string.common_off, R.string.emu_choice_frame_skip_off_detail),
        EmuChoice("behind", R.string.emu_choice_frame_skip_behind, R.string.emu_choice_frame_skip_behind_detail),
        EmuChoice("every_other", R.string.emu_choice_frame_skip_every_other, R.string.emu_choice_frame_skip_every_other_detail))
    val viRefresh = listOf(
        EmuChoice("auto", R.string.emu_choice_auto, R.string.emu_choice_vi_auto_detail),
        EmuChoice("1500", R.string.emu_choice_vi_1500, R.string.emu_choice_vi_1500_detail),
        EmuChoice("2200", R.string.emu_choice_vi_2200, R.string.emu_choice_vi_2200_detail))
    /** Automatic's line is the game's own ([SaveTypes]); the tab puts it in place of the detail. */
    val saveType = listOf(
        EmuChoice("auto", R.string.emu_choice_save_auto),
        EmuChoice(SaveTypes.EEPROM_4K, R.string.emu_choice_save_eeprom4k, R.string.emu_choice_save_eeprom4k_detail),
        EmuChoice(SaveTypes.EEPROM_16K, R.string.emu_choice_save_eeprom16k, R.string.emu_choice_save_eeprom16k_detail),
        EmuChoice(SaveTypes.SRAM, R.string.emu_choice_save_sram, R.string.emu_choice_save_sram_detail),
        EmuChoice(SaveTypes.FLASH, R.string.emu_choice_save_flash, R.string.emu_choice_save_flash_detail))

    fun of(k: EmuKey): List<EmuChoice> = when (k) {
        EmuKey.Overclock -> overclock
        EmuKey.CpuCore -> cpuCore
        EmuKey.ExpansionPak -> expansionPak
        EmuKey.Thermal -> thermal
        EmuKey.RunAhead -> runAhead
        EmuKey.RunAheadMethod -> runAheadMethod
        EmuKey.FrameSkip -> frameSkip
        EmuKey.ViRefresh -> viRefresh
        EmuKey.SaveType -> saveType
    }

    fun label(words: Words, k: EmuKey, value: String): String = of(k).firstOrNull { it.value == value }?.label(words) ?: value

    /** A save type's name, "none" (a game with no save chip) included. */
    fun saveTypeLabel(words: Words, value: String): String =
        if (value == SaveTypes.NONE) words.get(R.string.emu_choice_save_none) else label(words, EmuKey.SaveType, value)
}

/** Emulation settings with every key filled in: All games over the defaults, then a game's own keys. */
data class EmuSettings(val values: Map<EmuKey, String>) {
    operator fun get(k: EmuKey): String = values[k] ?: k.default

    companion object {
        val DEFAULTS = EmuSettings(emptyMap())

        fun resolve(all: Map<EmuKey, String>, game: Map<EmuKey, String>?): EmuSettings =
            EmuSettings(all.filterKeys { it !in EmuKey.GAME_ONLY } + (game ?: emptyMap()).filterKeys { it !in EmuKey.ALL_ONLY })

        fun toJson(m: Map<EmuKey, String>) = JSONObject().apply { put("version", 1); for ((k, v) in m) put(k.key, v) }
        fun fromJson(o: JSONObject): Map<EmuKey, String> = o.keys().asSequence().mapNotNull { k ->
            EmuKey.of(k)?.let { it to o.optString(k) }?.takeIf { it.second.isNotEmpty() }
        }.toMap()
    }
}

/**
 * Games that need the Expansion Pak, by the header's game code (first 3 characters, any region):
 * Donkey Kong 64 (NDO) and Majora's Mask (NZS) won't run without it, Perfect Dark (NPD) loses most
 * of the game. Their Expansion Pak row is greyed ("Needed by this game") and Off is never applied.
 * Also in gamedb/games.json.
 */
/**
 * Games that hang at boot with the core's count per op at 1 (Overclock 2x / 4x, a 60 fps code's speed-up): they keep
 * their ROM database timing (Normal) whatever Overclock says. BattleTanx - Global Assault (USA) and BattleTanx (USA):
 * "HANG while starting (frame 1)" with CountPerOp=1 on the Odin 3 Portal (system driver and Turnip alike), fine at their
 * database 3 (2026-12-09 fps60 chat; 2026-12-16 run cfx-bt-o3p). Global Assault (Europe) runs at 1, its database value,
 * so the list matches the full 4-character game code.
 */
object CountPerOpOne {
    val HANGS = setOf("NBQE", "NBXE")
    fun hangs(gameCode: String?): Boolean = gameCode != null && gameCode.take(4) in HANGS
}

object ExpansionPak {
    val NEEDED_BY = setOf("NDO", "NZS", "NPD")
    fun needed(gameCode: String?): Boolean = gameCode != null && gameCode.length >= 3 && gameCode.take(3) in NEEDED_BY
}

/**
 * The Expansion Pak and save states (settings audit 2026-12-10, E1). A state holds all 8 MB of RDRAM, but the console's
 * memory size is set when the game starts (the core's dram_size; reads past it miss) and the game sizes its own memory at
 * boot, so a state from an 8 MB play loaded into a 4 MB one breaks. So: turning the pak on mid-play keeps the spot and
 * takes effect at the next fresh start; turning it off asks to restart fresh (Later keeps 8 MB for this play and any
 * Continue from its states, until a fresh start). The marker `files/pakplay/<save name>` says the game's last play,
 * and so its states, had 8 MB; a fresh 4 MB play removes it. One marker per game: a slot state from an older 8 MB play
 * started after a fresh 4 MB one still loads into 4 MB (as before).
 */
object PakPlay {
    /** This start keeps the pak's 8 MB though the game's setting is Off: it starts from a state of an 8 MB play. */
    fun keepEight(setOff: Boolean, fromState: Boolean, statesEight: Boolean): Boolean = setOff && fromState && statesEight

    /** The marker after this play starts: true = write it (an 8 MB play), false = remove it (a fresh 4 MB play), null = leave it. */
    fun markAfter(eight: Boolean, fromState: Boolean): Boolean? = when {
        eight -> true
        !fromState -> false
        else -> null
    }

    /** A change of the row in game that asks to restart (fresh): only turning it off, never for a game that needs it. */
    fun asksRestart(atStart: String, now: String, needed: Boolean): Boolean = !needed && atStart != now && now == "off"

    fun marker(context: Context, saveName: String): File = File(File(context.filesDir, "pakplay"), saveName)
}

/**
 * What Auto picks, for the popups' "Auto gives ..." line. The host decides it (libretro_host.cpp: the recompiler
 * for every game, and kSmootherGames); these copies are checked against it by EmuSettingsTest. No game needs the
 * interpreter since Sin and Punishment runs on the recompiler (core 19eff8c), so the list is empty.
 */
object EmuAuto {
    val INTERPRETER_GAMES = emptySet<String>()
    val SMOOTHER_GAMES = emptySet<String>() // every game at its original rate since 2026-11-14; Overclock is the setting

    fun cpuCore(gameCode: String?): String = if (gameCode?.take(3) in INTERPRETER_GAMES) "interpreter" else "recompiler"

    /** [smootherDevice]: whether this device got smoother timing at its last game start (null: no game started yet). */
    fun overclock(gameCode: String?, smootherDevice: Boolean?): String? = when {
        smootherDevice == null -> null
        smootherDevice && gameCode?.take(3) in SMOOTHER_GAMES -> "2x"
        else -> "normal"
    }
}

/** What a game starts with, from its [EmuSettings]: the core's options and the host's environment. Pure, so it's tested. */
data class EmuApply(val coreOptions: Map<String, String>, val env: Map<String, String>) {
    /** Overclock isn't Auto: the 60 fps codes' CPU speed-up leaves it alone. */
    val overclockSet: Boolean get() = "mupen64plus-CountPerOp" in coreOptions

    companion object {
        /**
         * RetroAchievements Hardcore runs every game at Normal speed (2026-11-16; mockup
         * hardcore-overclock A and A, 2026-11-17): an Overclock of 2x or 4x is set aside for the play. Auto and
         * Normal already are the real N64's speed.
         */
        fun hardcoreDrops(e: EmuSettings): Boolean = e[EmuKey.Overclock] == "2x" || e[EmuKey.Overclock] == "4x"

        /**
         * Overclock: Normal is the core's own count per op (0 = its ROM database, else 2); 2x is count per op 1
         * (the smoother timing's); 4x is 1 halved again (CountPerOpDenomPot 1). Setting any of them also
         * keeps the host's per-game smoother timing off. Auto sets nothing. CPU core: Auto sets nothing (the
         * host picks: kInterpreterGames). Expansion Pak Off: never for a game that needs it ([needsPak]).
         */
        fun of(e: EmuSettings, needsPak: Boolean, hardcore: Boolean = false, room: Boolean = false, gameCode: String? = null): EmuApply {
            val opts = LinkedHashMap<String, String>()
            when (if ((hardcore || CountPerOpOne.hangs(gameCode)) && hardcoreDrops(e)) "normal" else e[EmuKey.Overclock]) {
                "normal" -> opts["mupen64plus-CountPerOp"] = "0"
                "2x" -> opts["mupen64plus-CountPerOp"] = "1"
                "4x" -> { opts["mupen64plus-CountPerOp"] = "1"; opts["mupen64plus-CountPerOpDenomPot"] = "1" }
            }
            when (e[EmuKey.CpuCore]) {
                "recompiler" -> opts["mupen64plus-cpucore"] = "dynamic_recompiler"
                "interpreter" -> opts["mupen64plus-cpucore"] = "cached_interpreter"
            }
            // VI refresh: not in Hardcore, nor in a netplay room (settings audit 2026-12-10: the core's netplay syncs count per op,
            // the Expansion Pak and the CPU core from player 1, not VI timing, so one player's own value ran other timing).
            e[EmuKey.ViRefresh].toIntOrNull()?.takeIf { !hardcore && !room }?.let { opts["mupen64plus-virefresh"] = "$it" }
            if (e[EmuKey.ExpansionPak] == "off" && !needsPak) opts["mupen64plus-ForceDisableExtraMem"] = "True"
            val env = LinkedHashMap<String, String>()
            // Save type: allowed in Hardcore (it changes no game rules, savetype mockup); not in a netplay room, where
            // each player's own pick would give the cartridges different save chips (release audit 0.2.16: the room's players desync).
            SaveTypes.coreType(e[EmuKey.SaveType])?.takeIf { !room }?.let { env["N64_SAVE_TYPE"] = "$it" }
            if (e[EmuKey.Thermal] == "on") env["N64_THERMAL_GOV"] = "1"
            // Run-ahead: allowed in Hardcore (2026-11-17); the host turns it off in a netplay room.
            e[EmuKey.RunAhead].toIntOrNull()?.takeIf { it in 1..4 }?.let {
                env["N64_RUNAHEAD"] = "$it"
                if (e[EmuKey.RunAheadMethod] == "preemptive") env["N64_RA_METHOD"] = "1"
            }
            // Frame skip: allowed in Hardcore (it only leaves pictures undrawn; 2026-11-22); off in a netplay room (the host).
            when (e[EmuKey.FrameSkip]) {
                "behind" -> env["N64_FRAMESKIP"] = "2"
                "every_other" -> env["N64_FRAMESKIP"] = "1"
            }
            return EmuApply(opts, env)
        }
    }
}

/**
 * Where Emulation lives: `files/emulation/all.json` (All games) and `files/emulation/games/<save name>.json`
 * (only the keys changed for that game). Written whole (`.part`, then renamed), as Video is.
 *
 * Thermal fallback was Settings › Video's until 2026-11-08: whenever a Video file still has
 * "thermal" (an older install, or a restored older backup), it moves here (All games and each
 * game's), so nobody's choice is lost.
 */
class EmuStore(private val dir: File, private val videoDir: File?) {
    constructor(context: Context) : this(File(context.filesDir, "emulation"), File(context.filesDir, "video"))

    private val allFile = File(dir, "all.json")
    private val games = File(dir, "games")

    init { migrateThermal() }

    fun all(): Map<EmuKey, String> = (read(allFile) ?: emptyMap()).filterKeys { it !in EmuKey.GAME_ONLY }
    fun saveAll(m: Map<EmuKey, String>) = write(allFile, m.filterKeys { it !in EmuKey.GAME_ONLY })
    /** A game's own keys. A key that is the same for every game (Thermal fallback, moved into game files from an older
     *  Video file until 2026-12-14) is taken out of the file here: it applied but couldn't be seen or reset on the game. */
    fun game(saveName: String): Map<EmuKey, String>? {
        val f = gameFile(saveName)
        val m = read(f) ?: return null
        if (m.keys.none { it in EmuKey.ALL_ONLY }) return m
        val kept = m.filterKeys { it !in EmuKey.ALL_ONLY }
        JLog.i(TAG, "dropped a game's own Thermal fallback (same for every game): ${f.name}")
        saveGame(saveName, kept)
        return kept.takeIf { it.isNotEmpty() }
    }
    fun saveGame(saveName: String, m: Map<EmuKey, String>) {
        val kept = m.filterKeys { it !in EmuKey.ALL_ONLY }
        if (kept.isEmpty()) removeGame(saveName) else write(gameFile(saveName), kept)
    }
    fun removeGame(saveName: String) { gameFile(saveName).delete() }
    fun gamesWithOwn(): List<String> = games.listFiles { f -> f.isFile && f.name.endsWith(".json") }
        ?.map { it.name.removeSuffix(".json") }?.filter { game(it) != null }?.sorted() ?: emptyList()
    fun forGame(saveName: String?): EmuSettings = EmuSettings.resolve(all(), saveName?.takeIf { it.isNotEmpty() }?.let { game(it) })

    private fun gameFile(saveName: String) = File(games, ControlsStore.safe(saveName) + ".json")

    private fun migrateThermal() {
        val video = videoDir ?: return
        fun move(from: File, to: File) {
            if (!from.isFile) return
            try {
                val o = JSONObject(from.readText())
                val v = o.optString("thermal").takeIf { it.isNotEmpty() } ?: return
                // All games' moves over; a game's own is dropped (Thermal fallback is the same for every game).
                if (to == allFile) write(to, (read(to) ?: emptyMap()) + (EmuKey.Thermal to v))
                o.remove("thermal")
                // A game's Video file that held only Thermal fallback goes, so Video's "for" list doesn't name it.
                if (o.keys().asSequence().none { it != "version" } && from.parentFile?.name == "games") from.delete()
                else from.writeText(o.toString(1))
                JLog.i(TAG, "Thermal fallback moved from Video: ${from.name}")
            } catch (e: Exception) {
                JLog.e(TAG, "can't move Thermal fallback from ${from.name}: $e")
            }
        }
        move(File(video, "all.json"), allFile)
        File(video, "games").listFiles { f -> f.isFile && f.name.endsWith(".json") }?.forEach { move(it, File(games, it.name)) }
    }

    private fun read(f: File): Map<EmuKey, String>? {
        if (!f.isFile) return null
        return try { EmuSettings.fromJson(JSONObject(f.readText())) } catch (e: Exception) { JLog.e(TAG, "can't read ${f.name}: $e"); null }
    }

    private fun write(f: File, m: Map<EmuKey, String>) {
        try {
            f.parentFile?.mkdirs()
            val part = File(f.parentFile, f.name + ".part")
            part.writeText(EmuSettings.toJson(m).toString(1))
            if (!part.renameTo(f)) { f.delete(); if (!part.renameTo(f)) throw java.io.IOException("can't rename ${part.name}") }
        } catch (e: Exception) {
            JLog.e(TAG, "can't write ${f.name}: $e")
        }
    }

    private companion object { const val TAG = "Joey64Emu" }
}
