package com.joeysretro.joey64.companion

import org.json.JSONObject

/** Each occupied square refers to its ground and any object currently on it.
 * Positions are in 200-unit steps from the centre of the uncropped grid. */
internal object BlastBoard {
    const val STEP = 6
    const val EXTRA = 1281 // the board plane followed by the generation
    const val PLAYER = 0x1c064
    const val PIECE = 0x17978
    const val MINE = 0x18a08
    const val SWITCH = 0x198bc

    fun read(spec: JSONObject, r: Map<String,Int>, raw: IntArray): Map<String,Int> {
        val first = raw.size-EXTRA
        require(first==r.size+1)
        val level = r.getValue("level")
        require(if (r["multi"]==1) level in 80..124 else level in 1..60)
        val base = spec.getLong("islandBase").toInt()
        val delta = base-0x8013c8e0.toInt()
        val columns = r.getValue("columns")
        val rows = r.getValue("rows")
        var left = columns
        var right = -1
        var bottom = rows
        var top = -1
        for (i in 0 until r.getValue("cells")) {
            val p = first+i*STEP
            val x = raw[p] ushr 24
            val y = (raw[p] ushr 16) and 255
            require(x < columns && y < rows)
            if (raw[p+1] ushr 16 == 0 && raw[p+2]==0) continue
            left = minOf(left,x)
            right = maxOf(right,x)
            bottom = minOf(bottom,y)
            top = maxOf(top,y)
            val fn = (raw[p+2] - delta) and 0xffffff
            if (fn==PIECE || fn==PLAYER) {
                require(Float.fromBits(raw[p+4]) in -1800f..1800f && Float.fromBits(raw[p+5]) in -1800f..1800f)
            }
        }
        require(right>=left && top>=bottom)
        val fuse = if (r.getValue("tail")-delta == 0x80018ee4.toInt()) r.getValue("ticks") else 0
        require(fuse in 0..90)
        return r + mapOf("base" to base,"delta" to delta,"fuse" to fuse,
            "left" to left,"right" to right,"top" to top,"bottom" to bottom)
    }

    fun floor(kind: Int, theme: Int) = when(kind) {
        0 -> null
        2 -> "crack"
        10,11,12,13 -> "belt"
        29 -> "well"
        36 -> "ice"
        else -> "floor" + (5*theme + when(kind) {
            3,30,31,32 -> 4
            39 -> 2
            40 -> 3
            else -> 1
        })
    }

    fun piece(offset: Int) = when(offset) {
        0x50,0x5c20 -> "blue"
        0xc20,0x65d0 -> "pair"
        0x1bd0 -> "triple"
        0x2b80,0x88b0 -> "clock"
        0x3bc0,0x7360 -> "red"
        0x7f30 -> "crate"
        0x4b80 -> "belt"
        0x5520 -> "ice"
        else -> null
    }
}
