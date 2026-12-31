package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import java.nio.ByteBuffer

internal object MazeTreats {
    fun decode(rom: ByteBuffer, start: Int, length: Int, size: Int): ByteBuffer {
        require(size in 1..262144 && length in 1..262144 && start in 0..rom.limit()-length)
        val out = ByteArray(size)
        var pos = start
        val end = start+length
        var at = 0
        var run = 0
        var back = 0
        var prefixes = 0
        while (at<size) {
            require(pos<end && run<=size && back<=size && prefixes<=size)
            val v = rom.get(pos++).toInt() and 255
            when {
                v<128 -> {
                    val distance = back*16+(v and 15)+1
                    val n = run*8+(v shr 4)+prefixes+2
                    require(distance<=at && n<=size-at)
                    repeat(n) {
                        out[at] = out[at-distance]
                        at++
                    }
                    run = 0
                    back = 0
                    prefixes = 0
                }
                v<144 -> {
                    val n = run*16+(v and 15)+1
                    require(n<=size-at && n<=end-pos)
                    repeat(n) { out[at++] = rom.get(pos++) }
                    // A distance prefix can precede intervening literal bytes.
                    run = 0
                    prefixes = 0
                }
                else -> {
                    if (v<160) {
                        run = v and 3
                        back = (v shr 2) and 3
                    } else if (v<192) run = run*32+(v and 31)
                    else back = back*64+(v and 63)
                    prefixes++
                }
            }
        }
        require(pos==end)
        return ByteBuffer.wrap(out)
    }

    private fun rail(c: Canvas, p: Paint, x: Float, y: Float, w: Float, h: Float) {
        fun edge(d: Float, color: Long) {
            p.color = color.toInt()
            val r = minOf(68f,h/2)-d
            c.drawRoundRect(x+d,y+d,x+w-d,y+h-d,r,r,p)
        }
        edge(0f,0xff2423ba)
        edge(5f,0xff3197ff)
        edge(10f,0xff2522b7)
        edge(16f,0xff050514)
    }

    private fun base(c: Canvas, p: Paint) {
        p.color = 0xff050514.toInt()
        c.drawRect(c.clipBounds.left.toFloat(),0f,c.clipBounds.right.toFloat(),1080f,p)
        rail(c,p,30f,32f,1180f,1016f)
    }

    fun title(c: Canvas, art: Map<String, Bitmap>, mark: Bitmap) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        base(c,p)
        val h = 534f*mark.height/mark.width
        c.drawBitmap(mark,null,RectF(86f,540-h,1154f,540+h),p)
        for (y in listOf(194f,886f)) {
            for (i in 0..14) {
                val x = 620f+(i-7)*66
                c.drawBitmap(art.getValue("dot"),null,RectF(x-14,y-14,x+14,y+14),p)
            }
        }
    }

    fun draw(c: Canvas, art: Map<String, Bitmap>, values: Map<String, Int>) {
        val dots = values.getValue("dots")
        val total = dots+values.getValue("left")
        if (total !in 1..999) return
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        base(c,p)
        fun sprite(key: String, x: Float, y: Float, side: Float) {
            val a = side/2
            c.drawCenteredImage(art.getValue(key),null,x,y-a,side,side,p)
        }
        fun word(s: String, y: Float, size: Float) {
            val strip = PageStrip(c,p)
            s.forEachIndexed { i, ch ->
                val image = art.getValue(if (ch=='/') "slash" else ch.toString())
                strip.tile(image,i*size*.88f,y-size/2,size,size)
            }
            strip.draw(620f)
        }
        sprite("cherries",218f,204f,204f)
        sprite("apple",1022f,204f,204f)
        word("SCORE",136f,74f)
        word(values.getValue("score").toString(),251f,94f)
        rail(c,p,80f,352f,1080f,54f)
        word("DOTS",482f,74f)
        word("$dots/$total",600f,131f)
        val dot = art.getValue("dot")
        p.color = 0xff393755.toInt()
        val dst = RectF(0f,0f,0f,0f)
        val columns = maxOf(34, kotlin.math.ceil(kotlin.math.sqrt(total*34.0/12)).toInt())
        val rows = (total+columns-1)/columns
        val dx = 1020f/columns
        val dy = 288f/maxOf(12,rows)
        val radius = minOf(10f,dy*10/24)
        for (i in 0 until total) {
            val count = minOf(columns,total-i/columns*columns)
            val x = 620f+(i%columns-(count-1)*.5f)*dx
            val y = 850f+(i/columns-(rows-1)*.5f)*dy
            if (i<dots) {
                dst.left=x-radius
                dst.top=y-radius
                dst.right=x+radius
                dst.bottom=y+radius
                c.drawBitmap(dot,null,dst,p)
            } else c.drawCircle(x,y,radius*.7f,p)
        }
    }
}
