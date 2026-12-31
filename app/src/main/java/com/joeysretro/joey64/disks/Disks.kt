package com.joeysretro.joey64.disks

import com.joeysretro.joey64.launcher.library.LibraryArrange

/** What is known of the 64DD's disks by the 4 characters each has (0x43670 in a full dump), and the order of the Change disk list. */
object Disks {
    /** An empty drive's, in the core and in a save state. */
    const val NONE = "----"
    /** Where a full dump (.ndd) has its 4 characters. */
    const val ID_AT = 0x43670

    private val NAMES = mapOf(
        "DKDJ" to "Kyojin no Doshin",
        "DKIJ" to "Kyojin no Doshin (Demo)",
        "DKKJ" to "Kyojin no Doshin - Kaihou Sensen Chibikko Chikko Daishuugou",
        "DSCJ" to "SimCity 64",
        "DMPJ" to "Mario Artist - Paint Studio",
        "DMTJ" to "Mario Artist - Talent Studio",
        "DMGJ" to "Mario Artist - Polygon Studio",
        "DMBJ" to "Mario Artist - Communication Kit",
        "EFZJ" to "F-Zero X - Expansion Kit",
        "DPGJ" to "Nihon Pro Golf Tour 64",
        "DRDJ" to "Randnet Disk",
        "DEZA" to "Dezaemon DD",
    )

    /** Which disks a disk's game asks for, from the texts on the disks themselves. */
    private val ASKS = mapOf(
        "DKKJ" to listOf("DKDJ"),
        "DSCJ" to listOf("DMPJ"),
        "DMBJ" to listOf("DMPJ", "DMTJ", "DMGJ"),
        "DMPJ" to listOf("DMTJ", "DMGJ", "EFZJ"),
        "DMTJ" to listOf("DMPJ", "DMGJ"),
        "DMGJ" to listOf("DMPJ", "DMTJ"),
    )

    /** The disk's name, for one that isn't in the library; "" when these characters are no known disk's. */
    fun nameOf(id: String?): String = NAMES[id].orEmpty()

    fun asks(id: String?): List<String> = ASKS[id].orEmpty()

    /** The 4 characters in a full dump read from its start; null when it's cut short. As the core gives them ('?' for a byte that is no letter). */
    fun idIn(s: java.io.InputStream): String? {
        var left = ID_AT.toLong()
        while (left > 0) {
            val n = s.skip(left)
            if (n > 0) left -= n else if (s.read() >= 0) left-- else return null
        }
        return buildString { repeat(4) { val b = s.read(); if (b < 0) return null; append(if (b in 0x20..0x7e) b.toChar() else '?') } }
    }

    enum class Mark { None, Asked, Start }

    /** The names shown for disks called [raw] in the library: without what follows in brackets, unless that leaves two alike. */
    fun titles(raw: List<String>): List<String> {
        val tidy = raw.map(LibraryArrange::tidyTitle)
        val short = tidy.map(LibraryArrange::fileTitle)
        return short.mapIndexed { i, s -> if (short.count { it.equals(s, ignoreCase = true) } > 1) tidy[i] else s }
    }

    /** One row of the list: a disk, or with none of them "Take the disk out". */
    data class Row<T>(val disk: T?, val mark: Mark = Mark.None)

    /**
     * The list with [now] in the drive (null: nothing) and [start] the disk the game started from: [start] at the top while it
     * isn't in, then the ones the game asks for, then the others by name, and taking the disk out while there is one.
     */
    fun <T : Any> rows(all: List<T>, now: T?, start: T, id: (T) -> String?, name: (T) -> String): List<Row<T>> {
        val asked = asks(id(start))
        val others = (all - start).filter { it != now }.sortedWith(compareBy({ asked.indexOf(id(it)).let { i -> if (i < 0) asked.size else i } }, { name(it).lowercase() }))
        return buildList {
            if (now != start) add(Row(start, Mark.Start))
            others.forEach { add(Row(it, if (id(it) in asked) Mark.Asked else Mark.None)) }
            if (now != null) add(Row(null))
        }
    }
}
