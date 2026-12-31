package com.joeysretro.joey64.companion

/** Vertex and triangle commands in the two layouts used by the level models: the original one, and the newer one
 * with 32 vertices and two triangles in a command. */
internal class DrawCode(private val newer: Boolean) {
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
}
