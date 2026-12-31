package com.joeysretro.joey64.companion

/** Vertex and triangle commands in the layouts used by the level models: 0 the original one, 1 the newer one with
 * 32 vertices and two triangles in a command, 2 the second generation, which [read] turns into the newer one. */
internal class DrawCode(private val kind: Int) {
    constructor(newer: Boolean) : this(if (newer) 1 else 0)

    val newer = kind > 0
    val second = kind == 2
    val slots = if (newer) 32 else 16
    private val step = if (newer) 2 else 10

    fun first(cmd: Int) = if (newer) (cmd ushr 16 and 255) / 2 else cmd ushr 16 and 15

    fun count(cmd: Int) = if (newer) cmd ushr 10 and 63 else (cmd and 65535) / 16

    /** The corners' slots, three a triangle, or null for any other command. */
    fun faces(cmd: Int, arg: Int): IntArray? {
        fun at(word: Int, shift: Int) = (word ushr shift and 255) / step
        return when (cmd ushr 24) {
            0xbf -> intArrayOf(at(arg, 16), at(arg, 8), at(arg, 0))
            0xb1 -> if (newer) intArrayOf(at(cmd, 16), at(cmd, 8), at(cmd, 0), at(arg, 16), at(arg, 8), at(arg, 0)) else null
            else -> null
        }
    }

    /** A command as the readers know it, its first word in the upper half. A second generation command that clears and
     * sets modes at once becomes [MODES], and one that sets the light's own colour [LIGHT]; the rest have a twin. */
    fun read(cmd: Int, arg: Int): Long {
        fun pair(a: Int, b: Int) = (a.toLong() shl 32) or (b.toLong() and 0xffffffffL)
        if (!second) return pair(cmd, arg)
        val low = cmd and 0xffffff
        return when (cmd ushr 24) {
            1 -> {
                val n = cmd ushr 12 and 255
                val at = (cmd and 255) / 2 - n
                if (n in 1..32 && at in 0..32 - n) pair((4 shl 24) or (2 * at shl 16) or (n shl 10), arg) else pair(NONE, 0)
            }
            5 -> pair(0xbf shl 24, low)
            6 -> pair((0xb1 shl 24) or low, arg)
            0xde -> pair((6 shl 24) or low, arg)
            0xdf -> pair(0xb8 shl 24, 0)
            0xd7 -> pair((0xbb shl 24) or (if (low and 255 != 0) 1 else 0), arg)
            0xd9 -> pair((MODES shl 24) or modes(low.inv() and 0xffffff), modes(arg))
            0xdb -> if (low == 0x0a0000) pair(LIGHT shl 24, arg) else pair(NONE, 0)
            0xdc -> if (low and 255 == 10) when (low ushr 8 and 255) {
                6 -> pair((3 shl 24) or 0x860010, arg)
                9 -> pair((3 shl 24) or 0x880010, arg)
                else -> pair(NONE, 0)
            } else pair(NONE, 0)
            0xe2, 0xe3 -> pair(0xb9 shl 24, arg)
            // The original's command numbers mean nothing here.
            in 3..4, in 0xb0..0xd3, 7, 0 -> pair(NONE, 0)
            else -> pair(cmd, arg)
        }
    }

    /** Lighting keeps its bit; hiding the back moved. */
    private fun modes(bits: Int) = (bits and 0x20000) or (if (bits and 0x400 != 0) 0x2000 else 0)

    companion object {
        const val MODES = 0xd9
        const val LIGHT = 0xdb
        private const val NONE = 0xe7 shl 24

        /** false and true, or the kind itself, as a page's file has it. */
        fun of(value: Any?) = DrawCode((value as? Number)?.toInt() ?: if (value == true) 1 else 0)
    }
}
