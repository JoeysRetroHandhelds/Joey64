package com.joeysretro.joey64.video

import androidx.annotation.StringRes
import com.joeysretro.joey64.R
import com.joeysretro.joey64.launcher.text.Words
import com.joeysretro.joey64.cheats.Cheat
import com.joeysretro.joey64.cheats.CheatLogic

/**
 * Widescreen and 60 fps (mockup version A, 2026-11-08: two rows in Settings › Video › Picture). Their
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
data class GameExtras(val widescreen: List<ExtraVersion>, val fps: List<ExtraVersion>, val source: Map<ExtraKind, String>, val pal: Boolean,
                      /** Every widescreen code of every list, as a code line, with the picture's shape it is made for: the Cheats page shows them all. */
                      val wideShapes: Map<String, Pair<Int, Int>> = emptyMap()) {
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
            return GameExtras(named(ws), named(fps), found.mapValues { it.value.first }, isPal(key), wideShapes(lists))
        }

        private fun wideShapes(lists: Map<String, List<Cheat>>): Map<String, Pair<Int, Int>> = buildMap {
            for (c in lists.values.flatten()) {
                if (ExtraKind.Widescreen.flag !in c.flags || c.gsButton) continue
                val sets = if (c.options.isEmpty()) listOf(c.codes) else c.options.map { CheatLogic.resolve(c, it.value) }
                for (codes in sets) if (codes.isNotEmpty()) put(codes.joinToString(","), if ("21:9" in c.name) 21 to 9 else 16 to 9)
            }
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
 * What a game starts with: the codes to give the core, the widescreen shape for Aspect ratio's Auto, and whether the CPU
 * runs faster for a 60 fps code. [log] says what was picked.
 */
data class ExtrasOn(val codeLines: List<String>, val shape: Pair<Int, Int>?, val fps: Boolean, val log: String,
                    val widescreenName: String? = null, val fpsName: String? = null,
                    /** The widescreen code's line alone: the one code Hardcore keeps (2026-11-16, option A). */
                    val widescreenLine: String? = null,
                    /** Every widescreen version's code line the lists have for this game, so a code turned on in Cheats is known (AutoWide). */
                    val wideCodes: List<String> = emptyList(),
                    /** This start widens through the core's N64_WIDE (AutoWide; development switch). */
                    val autoWide: Boolean = false,
                    /** With [autoWide]: it is off in Hardcore ([AutoWide.offInHardcore]). */
                    val casualOnly: Boolean = false,
                    /** With [autoWide], for a game that leaves out scenery at the sides: what it changes ([AutoWide.CAMERA_GAMES]). */
                    val camera: List<AutoWide.Poke> = emptyList(),
                    /** [shape] is for the game's own 16:9 mode ([OwnWidescreen]): stretched until it's on in the game ([OwnWideNote]). */
                    val ownMode: Boolean = false,
                    /** [wideCodes] with the picture's shape each is made for ([withUserCode]). */
                    val wideShapes: Map<String, Pair<Int, Int>> = emptyMap(),
                    /** With [shape] from a code on in Cheats: what it is without that code ([withCheats]). */
                    val without: ExtrasOn? = null) {
    companion object {
        val NONE = ExtrasOn(emptyList(), null, false, "none")

        /**
         * [hardcore]: 60 fps is off. Widescreen never picks a code (2026-12-20): Video's Widescreen row turns on automatic
         * widescreen for the games on [AutoWide.QUALIFIED] only, and a game's widescreen codes are on the Cheats page,
         * turned on by hand. [wideCodes] still lists them, so a code turned on in Cheats is known (no stacking).
         */
        fun of(x: GameExtras, v: VideoSettings, hardcore: Boolean): ExtrasOn {
            val fps = if (hardcore) null else x.pick(ExtraKind.Fps, v[VideoKey.Fps])
            val lines = listOfNotNull(fps).map { it.codes.joinToString(",") }
            val log = "widescreen codes in Cheats (${x.widescreen.size} here), fps ${fps?.name ?: if (hardcore) "off in Hardcore" else "off"} (${x.fps.size} here)"
            return ExtrasOn(lines, null, fps != null, log, null, fps?.name, null,
                wideCodes = x.wideShapes.keys.toList(), wideShapes = x.wideShapes)
        }

        /**
         * A widescreen code the user turned on in Cheats ([userLines]) shows more at the sides squeezed into the N64's picture,
         * so Aspect ratio's Auto takes the shape the code is made for, as it did when Video's Widescreen row picked the code.
         */
        fun withUserCode(on: ExtrasOn, userLines: List<String>): ExtrasOn {
            val shape = on.wideShapes.entries.firstOrNull { AutoWide.userHasWideCode(userLines, listOf(it.key)) }?.value ?: return on
            return on.copy(shape = shape, ownMode = false, without = on, log = on.log + ", a widescreen code on in Cheats: ${shape.first}:${shape.second} picture")
        }

        /**
         * After a change on the Cheats page mid-game: the shape for the codes on now ([userLines]). With the last widescreen
         * code off it is the one the game has without it, as the core puts back what the code changed.
         */
        fun withCheats(on: ExtrasOn, userLines: List<String>): ExtrasOn =
            withUserCode(on.without?.copy(wideCodes = on.wideCodes, wideShapes = on.wideShapes) ?: on, userLines)

        /**
         * Widescreen's "When a game has one" for a game with a 16:9 mode of its own ([OwnWidescreen]) and no code picked:
         * no code, only the 16:9 picture for Aspect ratio's Auto (2026-11-10). The game's own option
         * is still the player's to set in the game. Hardcore too (widescreen stays, 2026-11-16). Not for a game automatic
         * widescreen is used for all the same ([AutoWide.OVER_OWN], by [md5]).
         */
        @Suppress("UNUSED_PARAMETER")
        fun withOwnMode(on: ExtrasOn, gameCode: String?, v: VideoSettings, hardcore: Boolean, md5: String? = null): ExtrasOn {
            if (on.shape != null || AutoWide.rowOff(v[VideoKey.Widescreen])) return on
            val where = OwnWidescreen.where(gameCode)?.takeUnless { AutoWide.overOwn(md5) } ?: return on
            return on.copy(shape = 16 to 9, ownMode = true, log = on.log + ", the game's own 16:9 mode: 16:9 picture (set in the game: $where)")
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
