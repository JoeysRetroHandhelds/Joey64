package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import java.nio.ByteBuffer

/** Adventure counters and the current room, one square per 100 game units. */
internal object BombBase {
    // Packed rooms have a five-byte header, then 24 blocks per layer. In memory
    // the dimensions are expanded and each layer header gains one padding byte.
    private const val packed = 3123
    private const val live = 3124
    private val probes = intArrayOf(361, 1159, 825, 1559, packed + 319)

    fun fields(base: Int): Map<String, Int> = buildMap {
        put("roomHeader", base + 12)
        for (i in 0 until 6) put("layer$i", base + 16 + i * live)
        for ((i, offset) in probes.withIndex()) {
            put("cell$i", base + 18 + offset / packed * live + offset % packed)
        }
    }

    // Some rooms have the same layer types. Distinguish those by their cells.
    // Only read layers present in this room, as old layers outlive a transition.
    private fun key(count: Int, type: Int, layer: (Int) -> Int, cell: (Int) -> Int): String {
        require(count in 1..6)
        return buildString {
            append("room/").append(type)
            repeat(count) { append('/').append(layer(it)) }
            append(':')
            for (i in probes.indices) if (probes[i] / packed < count) append('/').append(cell(i))
        }
    }

    fun cartridge(data: ByteBuffer): String {
        fun byte(i: Int) = data.get(i).toInt() and 255
        if (byte(5) == 2 && byte(6) == 2) {
            require(byte(0) == 3 && byte(1) == 16 && byte(2) == 0 && byte(3) == 8)
            return "small/${byte(4)}/${byte(7)}"
        }
        require(byte(5) == 6 && byte(6) == 4)
        return key(byte(0), byte(4), { byte(7 + it * packed) }, { byte(8 + probes[it]) })
    }

    fun room(values: Map<String, Int>): String {
        val header = values.getValue("roomHeader")
        if (header and 0xffffff == 0x202) {
            require(values.getValue("mapSize") == 0x03100008)
            return "small/${header ushr 24}/${values.getValue("layer0")}"
        }
        require(header and 0xffffff == 0x604 && values.getValue("mapSize") and 0xffffff == 0)
        return key(values.getValue("mapSize") ushr 24, header ushr 24,
            { values.getValue("layer$it") }, { values.getValue("cell$it") })
    }

    fun draw(c: Canvas, art: Map<String, Bitmap>, values: Map<String, Int>) {
        val ink = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val edges = c.clipBounds
        fun rect(x: Float, y: Float, w: Float, h: Float, color: Long, r: Float = 0f) {
            ink.color = color.toInt()
            c.drawRoundRect(x,y,x+w,y+h,r,r,ink)
        }
        fun icon(key: String, x: Float, y: Float, w: Float, h: Float = w) {
            c.drawBitmap(art.getValue(key),null,RectF(x-w/2,y-h/2,x+w/2,y+h/2),ink)
        }
        val left = edges.left.toFloat()
        val right = edges.right.toFloat()
        rect(left,0f,right-left,1080f,0xff090c2c)
        // The perspective grid from the opening sequence extends either side.
        ink.color = 0xff343d81.toInt()
        ink.strokeWidth = 4f
        for (i in -18..18) c.drawLine(620f+60*i,0f,620f+135*i,1080f,ink)
        var row = 0f
        while (row < 1080) {
            c.drawLine(left,row,right,row,ink)
            row += 38f + row*.086f
        }

        val room = art.getValue(room(values))
        run {
            rect(65f,29f,1110f,807f,0xff151833,42f)
            rect(73f,38f,1094f,778f,0xff687bbd,32f)
            rect(80f,45f,1080f,758f,0xff1b2147,24f)
            // Preserve the ROM collision grid. A bevel marks changes in elevation.
            val cols = room.width
            val rows = room.height
            val step = minOf(1056f / cols, 704f / rows)
            val leftEdge = 620f - step * cols / 2
            val pixels = IntArray(cols * rows)
            room.getPixels(pixels,0,cols,0,0,cols,rows)
            fun cell(x: Int, z: Int) = pixels[z * cols + x]
            for (z in 0 until rows) {
                var x = 0
                while (x < cols) {
                    val color = cell(x,z)
                    val start = x++
                    while (x < cols && cell(x,z) == color) x++
                    val l = leftEdge + start*step
                    val top = 72f + z*step
                    val w = (x-start)*step
                    rect(l,top,w+1.5f,step+1.5f,color.toLong())
                    rect(l,top,2f,step,0x42ffffff)
                    rect(l+w-3f,top,3f,step,0x55001324)
                    for (column in start until x) {
                        val u = leftEdge+column*step
                        if (z==0 || cell(column,z-1)!=color) rect(u,top,step,3f,0x59ffffff)
                        if (z==rows-1 || cell(column,z+1)!=color) rect(u,top+step-5,step,5f,0x66091b2c)
                    }
                }
            }
            // The map header places the first cell in world coordinates.
            val header = values.getValue("mapSize")
            val originX = (header ushr 16) and 255
            val originZ = header and 255
            val x = leftEdge + ((Float.fromBits(values.getValue("px")) + 50f) / 100f - originX) * step
            val y = 72f + ((Float.fromBits(values.getValue("pz")) + 50f) / 100f - originZ) * step
            ink.color = 0xff11112d.toInt()
            c.drawCircle(x,y,42f,ink)
            ink.color = 0xfffadc52.toInt()
            c.drawCircle(x,y,37f,ink)
            icon("face",x,y,58f)
        }

        val top = 848f
        // Timer uses the same eight digits as the live HUD.
        rect(59f,top,1122f,196f,0xff111532,64f)
        rect(71f,top+11f,1098f,171f,0xff465bac,53f)
        rect(84f,top+24f,1072f,145f,0xff09132e,44f)
        fun readout(key: String, digits: String, cx: Float) {
            val strip = PageStrip(c,ink)
            strip.tile(art.getValue(key),0f,top+58f,76f,76f)
            for (i in digits.indices) {
                strip.tile(art.getValue(digits[i].toString()),93f+i*48,top+54.6f,46f,82.8f)
            }
            strip.draw(cx)
        }
        readout("face",values.getValue("lives").toString(),223f)
        readout("gem",values.getValue("gems").toString(),459f)
        readout("watch",values.getValue("timer").toString().padStart(8,'0'),863f)
    }
}
