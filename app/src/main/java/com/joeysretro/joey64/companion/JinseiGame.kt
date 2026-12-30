package com.joeysretro.joey64.companion

import android.graphics.*
import java.nio.ByteBuffer

internal object JinseiGame {
    fun logo(rom: ByteBuffer): Bitmap {
        val start = 0x29b9f0
        val palette = start + 320*240
        fun index(offset: Int) = rom.get(start + offset).toInt() and 255
        val pixels = IntArray(252*192) { i ->
            val y = 14+i/252
            val offset = 35 + i%252 + y*320
            val slot = index(offset)
            val color = PageBanks.rgba(rom.getShort(palette + 2*slot).toInt())
            when {
                // The bottom shadow fades into the white paper of the title screen.
                y >= 179 -> (255 - (color and 255)) shl 24
                slot != 255 -> color
                // Small white highlights inside the metallic rim share the paper's index.
                index(offset-1) != 255 && index(offset+1) != 255 -> color
                index(offset-320) != 255 && index(offset+320) != 255 -> color
                else -> 0
            }
        }
        return Bitmap.createBitmap(pixels,252,192,Bitmap.Config.ARGB_8888)
    }

    fun title(c: Canvas, art: Map<String,Bitmap>, mark: Bitmap) {
        val p = Paint(Paint.FILTER_BITMAP_FLAG)
        fun picture(key: String, bounds: RectF) = c.drawBitmap(art.getValue("@title/$key"),null,bounds,p)
        picture("country",RectF(-190f,0f,1430f,1080f))
        c.drawCenteredImage(mark,null,620f,91f,1168f,890f,p)
        picture("angel",RectF(37f,601f,325f,1033f))
        picture("devil",RectF(876f,601f,1236f,1033f))
    }

    // Unused seats have money and initial abilities too, but no name.
    fun players(row: Map<String,Int>) = (0..3).takeWhile { row.getValue("name$it") != 0 }.size

    fun valid(row: Map<String,Int>): Boolean {
        val count = players(row)
        return count >= 2 && (count..3).all { row.getValue("name$it") == 0 }
    }

    fun draw(c: Canvas, art: Map<String,Bitmap>, values: Map<String,Int>) {
        val p = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        c.drawBitmap(art.getValue("country"),null,RectF(-190f,0f,1430f,1080f),p)
        val count = players(values)
        val keys = listOf("intellect","strength","sense","morals")
        val tiles = intArrayOf(0,1,3,2)
        val colors = intArrayOf(0xffff8d88.toInt(),0xff88cfff.toInt(),0xff9aef91.toInt(),0xffffd982.toInt())
        p.typeface = Typeface.DEFAULT_BOLD
        val top = (1080f-count*240f)/2
        for (i in 0 until count) {
            val y = top + i*240
            p.color = colors[i]
            c.drawRoundRect(34f,y,1206f,y+224,24f,24f,p)
            p.color = 0xf0142544.toInt()
            c.drawRoundRect(42f,y+8,1198f,y+216,19f,19f,p)
            p.color = colors[i]
            p.textSize = 80f
            c.drawCenteredText("${i+1}P",131f,y+141,p)
            p.color = Color.WHITE
            for ((j,key) in keys.withIndex()) {
                val x = 300f+j*150
                val t = 16*tiles[j]
                c.drawCenteredImage(art.getValue("stats"),Rect(0,t,16,t+16),x,y+23,88f,88f,p)
                p.textSize = 67f
                c.drawCenteredText(values.getValue("$key$i").toString(),x,y+186,p)
            }
            val label=PageStrip(c,p)
            for (j in 0..1) label.tile(art.getValue("yen"),j*75f,y+28,76f,76f,Rect(0,16*j,16,16*j+16))
            label.draw(998f)
            val money = values.getValue("cash$i").toString()
            p.textSize = minOf(67f,460f/money.length)
            c.drawCenteredText(money,998f,y+186,p)
        }
    }
}
