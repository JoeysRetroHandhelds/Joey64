package com.joeysretro.joey64.launcher.storage

/**
 * The names RMG and simple64 (mupen64plus-core standalone) give a game's in-game saves, from its game list
 * (assets/rmgnames.tsv, devtools/make-rmgnames.py) and the core's own rules (main.c get_save_filename and get_*_path,
 * SaveFilenameFormat 1, its default).
 */
internal class RmgNames(lines: Sequence<String>) {
    /**
     * [base]: "<game's name, first 32 characters>-<first 8 of the ROM's MD5>", what a new file is called. [legacy]: the whole
     * name on its own, which the core still reads first when there is one; null when it can't be a file's name. [tag]: the MD5
     * end, "-A722F816".
     */
    data class Name(val base: String, val legacy: String?, val tag: String)

    private val byMd5 = HashMap<String, String>()
    /** Null: more than one entry has the pair, which the core takes for no match (rom.c ini_search_by_crc). */
    private val byCrc = HashMap<String, String?>()

    init {
        for (line in lines) {
            if (line.startsWith("#")) continue
            val f = line.split('\t')
            if (f.size != 3) continue
            byMd5[f[0]] = f[2]
            if (f[1].isNotEmpty()) byCrc[f[1]] = if (f[1] in byCrc) null else f[2]
        }
    }

    /**
     * [crc]: the header's CRC pair, 16 hex digits, or "". [header]: its game name. Null when the name isn't plain ASCII: those
     * bytes go into the file's name as they are, which a file made here couldn't match.
     */
    fun of(md5: String, crc: String, header: String): Name? {
        val short = md5.take(8).uppercase()
        val known = byMd5[md5.lowercase()] ?: byCrc[crc.uppercase()]
        val name = known ?: "$header (unknown rom)"
        if (name.any { it !in ' '..'~' }) return null
        val base = known?.take(32) ?: header.ifEmpty { "unknown" }
        return Name(safe("$base-$short"), name.takeIf { n -> n.none { it in RESERVED } }, "-$short")
    }

    companion object {
        private const val RESERVED = ":<>\"/\\|?*"
        private fun safe(s: String) = String(CharArray(s.length) { if (s[it] in RESERVED) '_' else s[it] })
    }
}

/** The library's games by their save names, for finding each one's files in RMG's format. */
internal class RmgIndex(private val names: RmgNames, private val games: List<Game>, private val owners: Map<String, String> = emptyMap()) {
    /** A library file: the name its save goes by, and what [RmgNames.of] needs. */
    data class Game(val saveName: String, val md5: String, val crc: String, val header: String)

    companion object {
        /**
         * [known], the games this device has had, with the library's as they are [now]: in the order they were first seen. One
         * whose folder left the library stays, or its save wouldn't be found, and would pass to another copy of its ROM.
         */
        fun merged(known: List<Game>, now: List<Game>): List<Game> {
            val out = LinkedHashMap<String, Game>()
            for (g in known) out[g.saveName] = g
            val seen = HashSet<String>()
            for (g in now) if (seen.add(g.saveName)) out[g.saveName] = g
            return out.values.toList()
        }
    }

    private val byName = LinkedHashMap<String, RmgNames.Name>()
    private val byTag = HashMap<String, MutableList<String>>()
    private val byLegacy = HashMap<String, String>()

    init {
        val legacy = HashMap<String, MutableSet<String>>()
        for (g in games) {
            if (g.saveName in byName) continue
            val n = names.of(g.md5, g.crc, g.header) ?: continue
            byName[g.saveName] = n
            byTag.getOrPut(n.tag) { ArrayList() } += g.saveName
            n.legacy?.let { legacy.getOrPut(it) { HashSet() } += n.tag }
        }
        // A whole name that several games share ("SUPER MARIO 64 (unknown rom)", every hack of it) says nothing about whose save it is.
        for ((name, tags) in legacy) if (tags.size == 1) byLegacy[name] = tags.first()
        for (e in byName) if (e.value.legacy !in byLegacy) e.setValue(e.value.copy(legacy = null))
    }

    /** The save names of the files that hold the same ROM as [saveName]'s (itself too): RMG has one save for them all. */
    fun sameRom(saveName: String): List<String> = byName[saveName]?.let { byTag[it.tag] }.orEmpty()

    /** The same games with [owners] of its own. */
    fun with(owners: Map<String, String>) = RmgIndex(names, games, owners)

    fun name(saveName: String): RmgNames.Name? = byName[saveName]

    /** [saveName]'s name in RMG's format; null when it isn't known, or another copy of the ROM has the save there. */
    fun owned(saveName: String): RmgNames.Name? = byName[saveName]?.takeIf { ownerOf(it.tag) == saveName }

    /** Of several files with one ROM, the one whose save RMG's file is: [owners]' choice, else the library's first. */
    private fun ownerOf(tag: String): String? = byTag[tag]?.let { all -> owners[tag]?.takeIf { it in all } ?: all.first() }

    /** The game a file's name without its extension belongs to, or null. */
    fun gameOf(stem: String): String? {
        val tag = if (stem.length > 9 && stem[stem.length - 9] == '-') stem.takeLast(9).uppercase() else null
        return (tag?.takeIf { it in byTag } ?: byLegacy[stem])?.let(::ownerOf)
    }
}
