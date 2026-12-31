package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import java.nio.ByteBuffer
import kotlin.math.sin

internal object GoldBlades {
    private class Vertex(val x: Float, val y: Float, val z: Int, val nx: Int, val ny: Int)

    // Decode the three packed display lists once, when the title art loads.
    fun emblem(bank: ByteBuffer): Bitmap {
        // US revision 2 inserts three bytes before the same three display lists.
        val start = when (bank.limit()) {
            70729 -> 0
            70732 -> 3
            else -> error("Unexpected emblem bank length")
        }
        bank.position(start)
        val data = bank.slice().order(bank.order())
        val width = 1280
        val height = 920
        val pixels = IntArray(width*height)
        val depth = FloatArray(pixels.size) { -100f }
        fun triangle(a: Vertex, b: Vertex, c: Vertex, purple: Boolean) {
            val dx = b.x-a.x
            val dy = b.y-a.y
            val ex = c.x-a.x
            val ey = c.y-a.y
            val area = dx*ey-ex*dy
            if (area==0f) return
            val x0 = minOf(a.x,b.x,c.x).toInt().coerceAtLeast(0)
            val x1 = maxOf(a.x,b.x,c.x).toInt().coerceAtMost(width-1)
            val y0 = minOf(a.y,b.y,c.y).toInt().coerceAtLeast(0)
            val y1 = maxOf(a.y,b.y,c.y).toInt().coerceAtMost(height-1)
            for (y in y0..y1) for (x in x0..x1) {
                val u = ((x-a.x)*ey-(y-a.y)*ex)/area
                val v = ((y-a.y)*dx-(x-a.x)*dy)/area
                val w = 1f-u-v
                if (minOf(u,v,w)<-.0001f) continue
                val z = a.z*w+b.z*u+c.z*v
                val i = y*width+x
                if (z<depth[i]-.001f) continue
                depth[i] = z
                val nx = a.nx*w+b.nx*u+c.nx*v
                val ny = a.ny*w+b.ny*u+c.ny*v
                val light = (128+nx*.76f+ny*.62f+58*sin(x*.023f+y*.011f)).toInt().coerceIn(0,255)
                val red = if (purple) 53+light/8 else minOf(255,70+light)
                val green = if (purple) light/24 else minOf(255,35+light)
                val blue = if (purple) 62+light/7 else 5+maxOf(0,light-148)*2
                pixels[i] = (255 shl 24) or (red shl 16) or (green shl 8) or blue
            }
        }
        fun part(start: Int, end: Int, next: Int, count: Int, x: Int, y: Int, scale: Float) {
            val src = data.duplicate().apply { limit(next); position(end+9) }
            val xyz = IntArray(3)
            val color = IntArray(4)
            val vertices = Array(count) {
                val mask = src.get().toInt() and 255
                val flags = src.get().toInt() and 255
                require(mask<16)
                for (j in 0..2) xyz[j] -= when ((flags ushr (2*j)) and 3) {
                    0 -> 0
                    2 -> src.get().toInt()
                    3 -> src.short.toInt()
                    else -> error("Invalid coordinate")
                }
                src.position(src.position()+2*Integer.bitCount(flags ushr 6))
                for (j in 0..3) if (mask and (1 shl j)!=0) color[j] = src.get().toInt()
                require(xyz.all { it in -180..180 })
                Vertex(x+xyz[0]*scale,y-xyz[1]*scale,xyz[2],color[0],color[1])
            }
            require(src.position()==next)
            src.limit(end).position(start)
            var base = 0
            var stop = 0
            var purple = false
            while (src.hasRemaining()) {
                val op = src.get().toInt() and 255
                when (op) {
                    0 -> src.position(src.position()+8)
                    64,65 -> {
                        purple = op==65
                        src.position(src.position()+3)
                    }
                    in 192..255 -> {
                        base = ((op and 63) shl 8) or (src.get().toInt() and 255)
                        require(base==stop)
                        stop += 1+((src.get().toInt() and 255) ushr 4)
                        require(stop<=count)
                    }
                    in 128..143 -> {
                        val pair = src.get().toInt() and 255
                        val a = base+(op and 15)
                        val b = base+(pair ushr 4)
                        val c = base+(pair and 15)
                        require(maxOf(a,b,c)<stop)
                        triangle(vertices[a],vertices[b],vertices[c],purple)
                    }
                    else -> error("Unknown emblem instruction")
                }
            }
            require(stop==count)
        }
        part(0x1c4b,0x1e02,0x212e,111,899,363,3.01f)
        part(0x10a4,0x13bc,0x1c4b,307,519,443,3.35f)
        part(0x212e,0x243f,0x2e69,382,640,792,3.4f)
        return Bitmap.createBitmap(pixels,width,height,Bitmap.Config.ARGB_8888)
    }

    /** The dark red ground with the title's flames along its foot, [flame] times as tall. */
    fun backdrop(c: Canvas, p: Paint, flame: Float = 1f) {
        val edges = c.clipBounds
        for (i in 0..89) {
            val tone = i*i/72
            p.color = 0xff000000.toInt() or ((20+tone) shl 16) or ((4+tone/7) shl 8) or 22
            c.drawRect(edges.left.toFloat(),12f*i,edges.right.toFloat(),12f*i+13,p)
        }
        c.save()
        c.scale(1f,flame,0f,1080f)
        for (i in -26..26) {
            val x = 620f+i*40
            val h = 86f+((i+27)*71+i*i*39)%95
            p.color = 0xffc2320c.toInt()
            c.drawPath(Path().apply {
                moveTo(x-50,1080f)
                cubicTo(x-54,1020f,x+12,1100-h,x,1080-h)
                quadTo(x+18,1050-h/3,x+40,1080f)
                close()
            },p)
        }
        for (i in -26..26) {
            val x = 620f+i*40
            val h = 36f+((i+30)*47+i*i*21)%83
            p.color = 0xffff9110.toInt()
            c.drawPath(Path().apply {
                moveTo(x-48,1080f)
                quadTo(x,1060f,x+9,1080-h)
                quadTo(x+11,1072f,x+48,1080f)
                close()
            },p)
        }
        c.restore()
    }

    fun title(c: Canvas, art: Map<String,Bitmap>, mark: Bitmap) {
        val p = Paint(Paint.FILTER_BITMAP_FLAG)
        backdrop(c,p)
        val emblem = art.getValue("@title/emblem")
        val left = PageInk.start(emblem,620f,1280f)
        c.drawBitmap(emblem,null,RectF(left,17f,left+1280f,937f),p)
        val h = 564f*mark.height/mark.width
        c.drawBitmap(mark,null,RectF(56f,472-h,1184f,472+h),p)
    }

    fun draw(c: Canvas, art: Map<String,Bitmap>, values: Map<String,Int>) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        backdrop(c,p)
        val row = PageStrip(c,p)
        fun stamp(key: String, x: Float, y: Float, h: Float) {
            val a = art.getValue("pad$key")
            val scale = h/(a.height-2)
            val w = scale*a.width
            p.color = 0xffffffff.toInt()
            row.tile(a,x-w/2,y-scale,w,h+2*scale)
        }
        val digits = listOf("tens","ones").map { values.getValue(it).toString() }
        val widths = digits.map { key ->
            val a = art.getValue("pad$key")
            161f*(a.width-2)/(a.height-2)
        }
        stamp(digits[0],606f-widths[1]/2,32f,161f)
        stamp(digits[1],634f+widths[0]/2,32f,161f)
        row.draw(620f)
        for (i in 0..1) {
            val side = if (i==0) "left" else "right"
            val y = 248f+i*385
            stamp("fighter"+values.getValue(side+"ID"),620f,y,93f)
            row.draw(620f)
            c.save()
            if (i==1) c.scale(-1f,1f,620f,0f)
            fun blade(left: Float, top: Float, right: Float, bottom: Float, color: Long) {
                p.color = color.toInt()
                c.drawPath(Path().apply {
                    moveTo(left,top)
                    lineTo(right,top)
                    lineTo(right,bottom)
                    lineTo(left-59,bottom)
                    close()
                },p)
            }
            blade(119f,y+108,1170f,y+292,0xfff4bd44)
            blade(129f,y+117,1161f,y+283,0xff251121)
            for (row in 0..1) {
                val value = values.getValue(side+if (row==0) "Green" else "Red")
                val top = y+130+row*77
                val left = 1111f-8*value
                p.color = 0xff09070e.toInt()
                c.drawRect(151f,top,1111f,top+64,p)
                if (value>0) {
                    p.color = if (row==0) 0xff8cc421.toInt() else 0xffce2421.toInt()
                    c.drawRect(left,top,1111f,top+64,p)
                    p.color = if (row==0) 0xffdcff55.toInt() else 0xffff7055.toInt()
                    c.drawRect(left,top,1111f,top+13,p)
                }
            }
            c.restore()
        }
    }
}
