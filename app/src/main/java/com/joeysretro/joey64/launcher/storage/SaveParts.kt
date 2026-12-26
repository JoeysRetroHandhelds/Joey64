package com.joeysretro.joey64.launcher.storage

import com.joeysretro.joey64.launcher.library.FzSaves
import com.joeysretro.joey64.launcher.library.FzSaves.Part

/** One .srm as the files RMG and simple64 keep, one for each kind of save, and back. No byte is swapped ([FzSaves]). */
internal object SaveParts {
    private val blank by lazy { FzSaves.blankSrm() }

    /** The lengths [part]'s file has in some program. */
    fun sizes(part: Part): List<Int> = when (part) {
        Part.Eeprom -> listOf(512, part.max)
        Part.Mempaks -> (1..FzSaves.MEMPAKS).map { it * FzSaves.MEMPAK_SIZE }
        else -> listOf(part.max)
    }

    fun region(srm: ByteArray, part: Part): ByteArray = srm.copyOfRange(part.at, part.at + part.max)

    /**
     * The files [srm] needs: every kind with something in it, and every kind that has a file already ([there]), which would
     * keep old progress otherwise. A save with nothing in it gets its Controller Pak file, so there is one.
     */
    fun split(srm: ByteArray, there: Set<Part> = emptySet()): Map<Part, ByteArray> {
        require(srm.size == FzSaves.SRM_SIZE)
        val out = LinkedHashMap<Part, ByteArray>()
        for (p in Part.entries) {
            val bytes = region(srm, p)
            if (p in there || !bytes.contentEquals(region(blank, p))) out[p] = bytes
        }
        if (out.isEmpty()) out[Part.Mempaks] = region(srm, Part.Mempaks)
        return out
    }

    /** The whole save of [files]; a kind without one is as the core starts it. */
    fun join(files: Map<Part, ByteArray>): ByteArray = FzSaves.toSrm(files)

    /** Whether a game has saved nothing: no save memory written, and no note in any Controller Pak (each program formats those its own way). */
    fun isBlank(srm: ByteArray): Boolean {
        for (p in listOf(Part.Eeprom, Part.Sram, Part.Flash)) {
            val first = srm[p.at]
            if (first != 0.toByte() && first != 0xFF.toByte()) return false
            for (i in p.at until p.at + p.max) if (srm[i] != first) return false
        }
        return (0 until FzSaves.MEMPAKS).all { emptyPak(srm, Part.Mempaks.at + it * FzSaves.MEMPAK_SIZE) }
    }

    /** No page of the pak at [at] is in use, and its note list is empty. */
    private fun emptyPak(b: ByteArray, at: Int): Boolean {
        val same = b[at]
        if ((same == 0.toByte() || same == 0xFF.toByte()) && (at until at + FzSaves.MEMPAK_SIZE).all { b[it] == same }) return true
        for (page in 5 until 128) if (b[at + 256 + 2 * page] != 0.toByte() || b[at + 257 + 2 * page] != 3.toByte()) return false
        return (at + 0x300 until at + 0x500).all { b[it] == 0.toByte() }
    }
}
