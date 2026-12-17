package com.joeysretro.joey64.video

import androidx.annotation.StringRes
import com.joeysretro.joey64.R
import com.joeysretro.joey64.launcher.text.Words
import com.joeysretro.joey64.cheats.Cheat
import com.joeysretro.joey64.cheats.CheatLogic
import com.joeysretro.joey64.cheats.Mods

/**
 * Widescreen and 60 fps (approved mockup version A, 2026-11-08: two rows in Settings › Video › Picture). Their
 * codes are in the game's cheat lists, flagged `widescreen` / `60fps` (joey64-data), and kept off the Cheats page.
 */
enum class ExtraKind(val flag: String) { Widescreen("widescreen"), Fps("60fps") }

/**
 * One version of a game's widescreen or 60 fps code, as its popup lists it. [name] is the cheat's own name (stored); [label]
 * comes from it ("16:9", "60 fps (1 player)") unless [alone] (one version, read as On). The line under it is [intro]'s words
 * (string resource), then the list's own [note].
 */
data class ExtraVersion(val name: String, val label: String, val note: String?, val wip: Boolean, val codes: List<String>,
                        val alone: Boolean = false, @StringRes val intro: Int? = null) {
    fun label(words: Words): String = if (alone) words.get(R.string.common_on) else label
    fun detail(words: Words): String? = intro?.let { words.get(it) }?.let { a -> if (note == null) a else words.get(R.string.gamecodes_join, a, note) } ?: note

    /** The picture's shape this widescreen version is made for. */
    val shape: Pair<Int, Int> get() = if ("21:9" in name) 21 to 9 else 16 to 9
}

/** A game's versions of each, from the first list (in [CheatLogic.SOURCES] order) that has that kind. */
data class GameExtras(val widescreen: List<ExtraVersion>, val fps: List<ExtraVersion>, val source: Map<ExtraKind, String>, val pal: Boolean) {
    fun of(k: ExtraKind) = if (k == ExtraKind.Widescreen) widescreen else fps

    /** The version a stored value picks: "off" none, "auto" (All games' "When a game has one") the first one not marked WIP. */
    fun pick(k: ExtraKind, value: String): ExtraVersion? {
        val list = of(k)
        return when (value) {
            "off", "" -> null
            ALL -> list.firstOrNull { !it.wip } ?: list.firstOrNull()
            // A name the lists no longer have (an update renamed it): the first, as "When a game has one" would.
            else -> list.firstOrNull { it.name == value } ?: list.firstOrNull { !it.wip } ?: list.firstOrNull()
        }
    }

    companion object {
        /** All games' "When a game has one". */
        const val ALL = "auto"
        val NONE = GameExtras(emptyList(), emptyList(), emptyMap(), pal = false)

        /** [lists] by source (as downloaded, before [CheatLogic.tidy]); [key] the header key "CRC1-CRC2-CC", for PAL. */
        fun from(lists: Map<String, List<Cheat>>, key: String?): GameExtras {
            val found = HashMap<ExtraKind, Pair<String, List<ExtraVersion>>>()
            for (src in CheatLogic.SOURCES + (lists.keys - CheatLogic.SOURCES.toSet())) {
                for (k in ExtraKind.entries) {
                    if (k in found) continue
                    val vs = lists[src].orEmpty().filter { k.flag in it.flags }.mapNotNull { version(k, it) }
                        .distinctBy { it.codes }
                    if (vs.isNotEmpty()) found[k] = src to vs
                }
            }
            val ws = found[ExtraKind.Widescreen]?.second.orEmpty()
            val fps = found[ExtraKind.Fps]?.second.orEmpty()
            return GameExtras(named(ws), named(fps), found.mapValues { it.value.first }, isPal(key))
        }

        /** One version alone reads On, as a plain switch. */
        private fun named(vs: List<ExtraVersion>) = if (vs.size == 1 && !vs[0].wip) listOf(vs[0].copy(alone = true)) else vs

        /** A code Joey64 can run as it is: no value to pick (a single option is filled in), no GameShark button. */
        private fun version(k: ExtraKind, c: Cheat): ExtraVersion? {
            if ("needs_value" in c.flags || c.gsButton) return null
            val opts = c.options.filter { !it.label.equals("Off", ignoreCase = true) }
            val codes = when {
                c.options.isEmpty() -> c.codes
                opts.size == 1 -> CheatLogic.resolve(c, opts[0].value)
                else -> return null
            }
            if (codes.isEmpty()) return null
            val wip = Regex("\\bWIP\\b", RegexOption.IGNORE_CASE).containsMatchIn(c.label)
            val note = tidyNote(c.note)
            return if (k == ExtraKind.Widescreen) {
                when {
                    "21:9" in c.label -> ExtraVersion(c.name, "21:9", note, wip, codes, intro = R.string.gamecodes_21_9)
                    "16:9" in c.label -> ExtraVersion(c.name, "16:9", note, wip, codes, intro = R.string.gamecodes_16_9)
                    else -> ExtraVersion(c.name, fpsLabel(c.label), note, wip, codes)
                }
            } else ExtraVersion(c.name, fpsLabel(c.label), note, wip, codes, intro = if (wip) R.string.gamecodes_may_glitch else null)
        }

        /** "Sixty Frames (1P Mode)" -> "60 fps (1 player)", "WIP 60 FPS hack" -> "60 fps hack" (the WIP tag says the rest). */
        internal fun fpsLabel(name: String): String {
            var s = name.replace(Regex("\\bWIP\\b", RegexOption.IGNORE_CASE), "")
            s = s.replace(Regex("Sixty (Frames|Hack)", RegexOption.IGNORE_CASE), "60 fps")
                .replace(Regex("Fifty (Frames|Hack)", RegexOption.IGNORE_CASE), "50 fps")
                .replace(Regex("\\b(\\d\\d) ?FPS\\b", RegexOption.IGNORE_CASE), "$1 fps")
                .replace(Regex("\\(1P Mode\\)", RegexOption.IGNORE_CASE), "(1 player)")
            return s.replace(Regex("\\s+"), " ").trim().ifEmpty { name }
        }

        /** The list's note without what the popup already says (one version at a time; the shape is the label). */
        internal fun tidyNote(note: String?): String? {
            var s = note ?: return null
            s = s.replace(Regex("Do not use with other widescreen (enhancements|hacks)( or hacks)?\\.?", RegexOption.IGNORE_CASE), "")
                .replace(Regex("For (16|21):9 aspect ratios\\.?", RegexOption.IGNORE_CASE), "")
            s = s.replace(Regex(",(?=\\S)"), ", ").replace(Regex("\\s+"), " ").trim().trimEnd('.', ' ')
            return s.ifEmpty { null }
        }

        /** The header's country byte: Europe, Germany, France, Italy, Spain, Australia, X/Y (other PAL), Netherlands, Scandinavia. */
        internal fun isPal(key: String?): Boolean {
            val cc = key?.split('-')?.getOrNull(2)?.toIntOrNull(16) ?: return false
            return cc.toChar() in "PDFISUXYHLW"
        }
    }
}

/**
 * How one picked version stands for this copy (approved mods mockup 2026-12-16): made and checked for it, made for
 * another copy (not used), held off by a cheat that writes where it does, or with no manifest (used as before).
 */
sealed class ExtraStatus {
    object Unverified : ExtraStatus()
    data class ThisCopy(val mod: Mods.Mod) : ExtraStatus()
    data class OtherCopy(val mod: Mods.Mod) : ExtraStatus()
    data class Clash(val cheat: String, val mod: Mods.Mod?) : ExtraStatus()

    /** Whether the version goes on at start. */
    val used get() = this is Unverified || this is ThisCopy

    companion object {
        /** [cheats]: the game's cheats on, by name (CheatChoices.named). */
        fun of(v: ExtraVersion, md5: String?, mods: List<Mods.Mod>, cheats: List<Pair<String, List<String>>>): ExtraStatus {
            val m = Mods.match(mods, md5, v.codes)
            if (m is Mods.Match.OtherCopy) return OtherCopy(m.mod)
            val mod = (m as? Mods.Match.ThisCopy)?.mod
            Mods.clash(v.codes, mod?.scratch.orEmpty(), cheats)?.let { return Clash(it, mod) }
            return if (mod != null) ThisCopy(mod) else Unverified
        }
    }
}

/**
 * What a game starts with: the codes to give the core, the widescreen shape for Aspect ratio's Auto, and whether the CPU
 * runs faster for a 60 fps code. [log] says what was picked. [guards] go with [codeLines] one for one (cheat_guard.h's
 * text, "" for none), [kinds] say which each is.
 */
data class ExtrasOn(val codeLines: List<String>, val shape: Pair<Int, Int>?, val fps: Boolean, val log: String,
                    val widescreenName: String? = null, val fpsName: String? = null,
                    /** The widescreen code's line alone: the one code Hardcore keeps (2026-11-16, option A). */
                    val widescreenLine: String? = null,
                    val guards: List<String> = List(codeLines.size) { "" },
                    val kinds: List<ExtraKind> = emptyList(),
                    val widescreenGuard: String = "",
                    /** A PAL game: its fps code is "50 fps". */
                    val pal: Boolean = false) {
    companion object {
        val NONE = ExtrasOn(emptyList(), null, false, "none")

        /**
         * [hardcore]: the widescreen code stays (RetroAchievements counts widescreen as quality of life), 60 fps is off.
         * [md5], [mods] and [cheats] (the cheats on, by name) decide each version's [ExtraStatus]: one for another copy
         * or under a clash stays off, one made for this copy goes on guarded.
         */
        fun of(x: GameExtras, v: VideoSettings, hardcore: Boolean, md5: String? = null, mods: List<Mods.Mod> = emptyList(),
               cheats: List<Pair<String, List<String>>> = emptyList()): ExtrasOn {
            val notes = ArrayList<String>()
            fun take(k: ExtraKind, ver: ExtraVersion?): Pair<ExtraVersion, String>? {
                ver ?: return null
                return when (val st = ExtraStatus.of(ver, md5, mods, if (hardcore) emptyList() else cheats)) {
                    is ExtraStatus.OtherCopy -> { notes += "${k.flag} ${ver.name} not for this copy (made for ${st.mod.game ?: st.mod.id})"; null }
                    is ExtraStatus.Clash -> { notes += "${k.flag} ${ver.name} off, clashes with the cheat ${st.cheat}"; null }
                    is ExtraStatus.ThisCopy -> { notes += "${k.flag} ${ver.name} made for this copy (${st.mod.id}, ${st.mod.verify.size} verify words)"; ver to st.mod.guard }
                    ExtraStatus.Unverified -> ver to ""
                }
            }
            val ws = take(ExtraKind.Widescreen, x.pick(ExtraKind.Widescreen, v[VideoKey.Widescreen]))
            val fps = if (hardcore) null else take(ExtraKind.Fps, x.pick(ExtraKind.Fps, v[VideoKey.Fps]))
            val on = listOfNotNull(ws?.let { ExtraKind.Widescreen to it }, fps?.let { ExtraKind.Fps to it })
            val lines = on.map { it.second.first.codes.joinToString(",") }
            val log = "widescreen ${ws?.first?.name ?: "off"} (${x.widescreen.size} here), fps ${fps?.first?.name ?: if (hardcore) "off in Hardcore" else "off"} (${x.fps.size} here)" +
                notes.joinToString("") { "; $it" }
            return ExtrasOn(lines, ws?.first?.shape, fps != null, log, ws?.first?.name, fps?.first?.name, ws?.first?.codes?.joinToString(","),
                guards = on.map { it.second.second }, kinds = on.map { it.first }, widescreenGuard = ws?.second.orEmpty(), pal = x.pal)
        }

        /**
         * Widescreen's "When a game has one" for a game with a 16:9 mode of its own ([OwnWidescreen]) and no code picked:
         * no code, only the 16:9 picture for Aspect ratio's Auto (2026-11-10). The game's own option
         * is still the player's to set in the game. Hardcore too (widescreen stays, 2026-11-16).
         */
        @Suppress("UNUSED_PARAMETER")
        fun withOwnMode(on: ExtrasOn, gameCode: String?, v: VideoSettings, hardcore: Boolean): ExtrasOn {
            if (on.shape != null || v[VideoKey.Widescreen] != GameExtras.ALL) return on
            val where = OwnWidescreen.where(gameCode) ?: return on
            return on.copy(shape = 16 to 9, log = on.log + ", the game's own 16:9 mode: 16:9 picture (set in the game: $where)")
        }
    }
}

/**
 * Games with a 16:9 mode of their own, drawn squeezed for a widescreen TV, so they need only the picture stretched to 16:9:
 * the LaunchBox N64 Widescreen Project's first group (read 2026-11-09) plus Conker's Bad Fur Day. By the header's game
 * code without the region letter; codes from our ROMs' headers (compat set) or, for the six we don't have, ares'
 * and cen64's game lists.
 */
object OwnWidescreen {
    private val GAMES = mapOf(
        "NO7" to "007: The World Is Not Enough, options",
        "NAR" to "Armorines, options",
        "NB7" to "Banjo-Tooie, options",
        "NDO" to "Donkey Kong 64, options",
        "NGE" to "GoldenEye 007, Ratio 16:9 on the watch",
        "NJF" to "Jet Force Gemini, options",
        "NML" to "Mickey's Speedway USA, options",
        "NMI" to "Mission: Impossible, options",
        "NPD" to "Perfect Dark, Options › Video › Ratio 16:9, per agent file",
        "NDT" to "South Park, options",
        "NRC" to "Top Gear Overdrive, options",
        "NSC" to "Starshot: Space Circus Fever, options",
        "NSP" to "Superman, options",
        "NT2" to "Turok 2, options",
        "NTK" to "Turok 3, options",
        "NFU" to "Conker's Bad Fur Day, options",
    )

    /** Where [gameCode]'s ("NPDE" or "NPD") own 16:9 option is, or null when it has none on the list. */
    fun where(gameCode: String?): String? = gameCode?.takeIf { it.length >= 3 }?.let { GAMES[it.take(3).uppercase()] }
}
