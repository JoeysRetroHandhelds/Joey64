package com.joeysretro.joey64.companion

import android.graphics.*
import java.nio.ByteBuffer

internal object MaddenDrive {
    // The scoreboard font stores the left pixel in the low nibble.
    // The 1999 and 2000 scoreboards have different scanline lengths.
    fun decode(rom: ByteBuffer, start: Int, length: Int, size: Int): ByteBuffer {
        val stride = when {
            length == 680 * 20 && size == 500 * 20 -> 680
            length == 560 * 16 && size == 500 * 16 -> 560
            else -> error("Invalid scoreboard dimensions")
        }
        require(start in 0..rom.limit() - length)
        return ByteBuffer.wrap(ByteArray(size) { i ->
            val b = rom.get(start + i / 500 * stride + i % 500).toInt() and 255
            ((b shl 4) or (b ushr 4)).toByte()
        })
    }

    private const val GOLD = 0xc59c58
    private const val INK = 0x080e1e
    private class Board(val c: Canvas) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        fun box(l: Int, t: Int, r: Int, b: Int, rgb: Int) {
            paint.color = rgb or Color.BLACK
            c.drawRect(l.toFloat(),t.toFloat(),r.toFloat(),b.toFloat(),paint)
        }
        fun panel(l: Int, t: Int, r: Int, b: Int) {
            box(l-12,t-12,r+12,b+12,0x060b12)
            box(l-7,t-7,r+7,b+7,0x70512b)
            box(l-4,t-4,r+4,b+4,GOLD)
            box(l,t,r,b,INK)
        }
        fun stadium() {
            box(-350,0,1590,1080,0x101d39)
            for (x in -340..1580 step 48) box(x,0,x+2,1080,0x23355a)
            for (y in 12..1080 step 48) box(-350,y,1590,y+2,0x23355a)
            box(-350,218,1590,862,GOLD)
            box(-350,225,1590,855,0x112c27)
            for (x in -340..1579 step 120) {
                box(x,234,x+60,846,0x16352c)
                box(x,234,x+3,846,0x405947)
                for (i in 0..9) for (y in intArrayOf(370,684)) {
                    box(x+12*i,y,x+12*i+2,y+26,0x607460)
                }
            }
            for (y in intArrayOf(48,1018)) for (x in -340..1580 step 36) {
                box(x,y,x+19,y+14,0x557290)
                box(x+3,y+2,x+16,y+11,0xc6e5fc)
            }
        }
    }

    fun title(c: Canvas, mark: Bitmap) = with(Board(c)) {
        stadium()
        if (mark.width == 640) {
            panel(176,96,1064,984)
            c.drawBitmap(mark,Rect(268,0,612,344),RectF(176f,96f,1064f,984f),paint)
            return@with
        }
        if (mark.height == 180) {
            panel(110,115,1130,965)
            c.drawBitmap(mark,Rect(18,0,234,180),RectF(110f,115f,1130f,965f),paint)
            return@with
        }
        panel(176,96,1064,984)
        // The controller diagram begins to the right of the football.
        c.drawBitmap(mark,Rect(30,12,232,214),RectF(176f,96f,1064f,984f),paint)
    }

    fun draw(c: Canvas, art: Map<String,Bitmap>, values: Map<String,Int>) = with(Board(c)) {
        stadium()
        fun sprite(name: String, x: Float, y: Float, scale: Float, strip: PageStrip? = null) {
            val im = art.getValue("@padded/"+name)
            val w = im.width * scale / 2
            val h = im.height * scale / 2
            if (strip == null) c.drawCenteredImage(im,null,x,y-h,2*w,2*h,paint)
            else strip.tile(im,x-w,y-h,2*w,2*h)
        }
        fun word(s: String, x: Float, y: Float, scale: Float) {
            val step = scale * (if (s.contains(':')) 10 else 12)
            val strip = PageStrip(c,paint)
            var left = 0f
            for (ch in s) {
                if (ch != ' ') sprite(if (ch == ':') "colon" else ch.toString(),left,y,scale,strip)
                left += step
            }
            strip.draw(x)
        }
        panel(66,110,1174,442)
        box(79,124,1161,428,0x111b31)
        // The visitors are on the left, as on the game's own scoreboard.
        val teams = intArrayOf(values.getValue("teamB"),values.getValue("teamA"))
        val plate = art.getValue("@padded/name"+teams[0])
        if (plate.width > 100) {
            box(79,124,1161,428,0x060709)
            box(619,145,622,407,0x666d76)
            for (side in 0..1) {
                val x = if (side == 0) 350f else 890f
                sprite("helmet"+teams[side],x,224f,2.0f)
                sprite("name"+teams[side],x,365f,2.7f)
            }
        } else if (plate.width > plate.height) {
            box(79,124,1161,428,0x073d90)
            box(86,131,1154,421,0x061636)
            box(617,160,623,392,0x475e85)
            sprite("name"+teams[0],352f,276f,4.8f)
            sprite("name"+teams[1],888f,276f,4.8f)
        } else {
            for (side in 0..1) {
                val left = if (side == 0) 90 else 800
                box(left,134,left+350,144,MaddenBank.colour(art.getValue("@padded/name"+teams[side])))
            }
            sprite("helmet"+teams[0],211f,283f,2.4f)
            c.save()
            c.translate(1240f,0f)
            c.scale(-1f,1f)
            sprite("helmet"+teams[1],211f,283f,2.4f)
            c.restore()
            for (side in 0..1) {
                c.save()
                c.translate(if (side == 0) 462f else 778f,276f)
                c.rotate(90f)
                sprite("name"+teams[side],0f,0f,2.4f)
                c.restore()
            }
        }
        panel(182,492,1058,712)
        val time = values.getValue("seconds")
        word((time/60).toString()+":"+(time%60).toString().padStart(2,'0'),620f,591f,10.6f)
        panel(66,762,1174,969)
        box(619,781,622,950,GOLD)
        word("DOWN",342f,810f,3.7f)
        word("TO GO",898f,810f,3.7f)
        word(values.getValue("down").toString(),342f,899f,6.5f)
        word(values.getValue("yards").toString(),898f,899f,6.5f)
    }
}
