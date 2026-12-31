package com.joeysretro.joey64.saves

/**
 * One Controller Pak (32 KB) as the N64's own library lays it out: page 0 the ID, page 1 the index table (page 2 its copy),
 * pages 3 and 4 the list of 16 notes, pages 5 to 127 the notes. [read] is strict: a pak that isn't right in every part
 * [delete] and [add] rely on is damaged, and neither ever sees it. Both give a new pak and leave the one they got alone.
 */
internal object PakFile {
    const val SIZE = 0x8000
    const val PAGES = 123
    const val NOTES = 16
    private const val PAGE = 256
    private const val FIRST = 5
    private const val COUNT = 128
    private const val LIST = 3 * PAGE
    private const val FREE = 3
    private const val LAST = 1

    /**
     * A note: [index] its place in the list, [entry] the 32 bytes there, [chain] its pages in order. Two notes are the same
     * one to a game when [key] is: the game's code, its maker's, the name and the ending.
     */
    class Note(val index: Int, val entry: ByteArray, val chain: List<Int>) {
        val key: String get() = hex(entry, 0, 6) + hex(entry, 12, 20)
        val pages get() = chain.size
        /** The code of the game that wrote it ("NPDE"), as in its ROM's header. */
        val game: String get() = String(entry, 0, 4, Charsets.ISO_8859_1)
        /** As the N64 shows it: "PERFECT DARK", with an ending "NAME.A". */
        val name: String get() {
            val name = text(entry, 16, 16).trim()
            val end = text(entry, 12, 4).trim()
            return if (end.isEmpty()) name else "$name.$end"
        }
    }

    sealed interface Pak
    /** Never formatted: the game does it when it first saves there. */
    data object Unused : Pak
    data object Damaged : Pak
    class Good(val notes: List<Note>, val free: Int) : Pak {
        val used get() = PAGES - free
    }

    fun read(pak: ByteArray): Pak {
        if (pak.size != SIZE) return Damaged
        if ((pak[0] == 0.toByte() || pak[0] == 0xFF.toByte()) && pak.all { it == pak[0] }) return Unused
        if (!idFits(pak) || sum(pak, PAGE) != u8(pak, PAGE + 1)) return Damaged
        val notes = ArrayList<Note>()
        val taken = HashSet<Int>()
        for (i in 0 until NOTES) {
            val at = LIST + i * 32
            if ((0 until 6).all { pak[at + it] == 0.toByte() }) continue // an empty place
            val chain = ArrayList<Int>()
            var page = u16(pak, at + 6)
            while (page != LAST) {
                if (page !in FIRST until COUNT || !taken.add(page)) return Damaged
                chain += page
                page = u16(pak, PAGE + 2 * page)
            }
            if (chain.isEmpty()) return Damaged
            notes += Note(i, pak.copyOfRange(at, at + 32), chain)
        }
        return Good(notes, (FIRST until COUNT).count { u16(pak, PAGE + 2 * it) == FREE })
    }

    /** What [note] holds. */
    fun data(pak: ByteArray, note: Note): ByteArray {
        val out = ByteArray(note.pages * PAGE)
        note.chain.forEachIndexed { i, p -> pak.copyInto(out, i * PAGE, p * PAGE, (p + 1) * PAGE) }
        return out
    }

    /** [pak] without [note]: its pages are free and its place in the list empty, as the N64's own library leaves them. */
    fun delete(pak: ByteArray, note: Note): ByteArray {
        val out = pak.copyOf()
        for (p in note.chain) put16(out, PAGE + 2 * p, FREE)
        out.fill(0, LIST + note.index * 32, LIST + (note.index + 1) * 32)
        return sealed(out)
    }

    /** Why [note] can't go on a pak; null when it can. */
    enum class No { Same, Full, Room, Damaged }

    fun refuses(pak: Pak, note: Note): No? = when (pak) {
        Damaged -> No.Damaged
        Unused -> null
        is Good -> when {
            pak.notes.any { it.key == note.key } -> No.Same
            pak.notes.size >= NOTES -> No.Full
            pak.free < note.pages -> No.Room
            else -> null
        }
    }

    /** [pak] (in use, and one [refuses] says nothing about) with [note], holding [data]. */
    fun add(pak: ByteArray, note: Note, data: ByteArray): ByteArray {
        val there = read(pak) as Good
        require(refuses(there, note) == null && data.size == note.pages * PAGE)
        val out = pak.copyOf()
        val place = (0 until NOTES).first { i -> there.notes.none { it.index == i } }
        val chain = (FIRST until COUNT).filter { u16(pak, PAGE + 2 * it) == FREE }.take(note.pages)
        chain.forEachIndexed { i, p ->
            put16(out, PAGE + 2 * p, chain.getOrElse(i + 1) { LAST })
            data.copyInto(out, p * PAGE, i * PAGE, (i + 1) * PAGE)
        }
        note.entry.copyInto(out, LIST + place * 32)
        put16(out, LIST + place * 32 + 6, chain.first())
        return sealed(out)
    }

    private fun sealed(pak: ByteArray): ByteArray {
        pak[PAGE + 1] = sum(pak, PAGE).toByte()
        return pak.copyInto(pak, 2 * PAGE, PAGE, 2 * PAGE)
    }

    /** The first copy of the ID, with its two sums. */
    private fun idFits(b: ByteArray): Boolean {
        var s = 0
        for (i in 0 until 28 step 2) s += u16(b, 32 + i)
        return u16(b, 60) == s and 0xFFFF && u16(b, 62) == (0xFFF2 - s) and 0xFFFF && u8(b, 58) == 1
    }

    private fun sum(b: ByteArray, table: Int): Int {
        var s = 0
        for (i in 2 * FIRST until PAGE) s += u8(b, table + i)
        return s and 0xFF
    }

    private fun u8(b: ByteArray, at: Int) = b[at].toInt() and 0xFF
    private fun u16(b: ByteArray, at: Int) = u8(b, at) shl 8 or u8(b, at + 1)
    private fun put16(b: ByteArray, at: Int, v: Int) { b[at] = (v shr 8).toByte(); b[at + 1] = v.toByte() }
    private fun hex(b: ByteArray, at: Int, n: Int) = (at until at + n).joinToString("") { "%02x".format(b[it]) }

    /** The N64's own letters, from 15 (a space) on; 0 ends a text. */
    private const val LETTERS = " 0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ!\"#'*+,-./:=?@。゛゜ァィゥェォッャュョヲンアイウエオカキクケコサシスセソタチツテトナニヌネノハヒフヘホマミムメモヤユヨラリルレロワガギグゲゴザジズゼゾダヂヅデドバビブベボパピプペポ"

    private fun text(b: ByteArray, at: Int, n: Int): String = buildString {
        for (i in at until at + n) {
            val c = u8(b, i)
            if (c == 0) break
            append(LETTERS.getOrElse(c - 15) { '?' })
        }
    }
}
