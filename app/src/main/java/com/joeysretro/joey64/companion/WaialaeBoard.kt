package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import java.nio.ByteBuffer
import kotlin.math.ceil
import kotlin.math.floor

/** Waialae and Masters '98. Hole layouts come from the course display lists. */
internal object WaialaeBoard {
    private const val W = 192

    fun unpack(rom: ByteBuffer, start: Int, length: Int, size: Int): ByteBuffer {
        require(size in 1..262144 && length in 7..262144 && start in 0..rom.limit()-length)
        val src = rom.duplicate().apply { position(start); limit(start+length) }
        fun next() = src.get().toInt() and 255
        require(src.int==size)
        val mode = next()
        require((mode==2 || mode==4) && next()==0)
        val mask = 255 shr mode
        val window = ByteArray(256 shl mode)
        val out = ByteArray(size)
        var cursor = window.size-mask-3
        var pos = 0
        fun put(value: Byte) {
            window[cursor++ and window.lastIndex] = value
            out[pos++] = value
        }
        while (pos<size) {
            val flags = next()
            for (bit in 0..7) {
                if (pos==size) break
                if (flags and (1 shl bit)!=0) put(src.get())
                else {
                    val low = next()
                    val high = next()
                    val offset = low+((high and mask.inv()) shl mode)
                    val count = (high and mask)+3
                    require(count<=size-pos)
                    repeat(count) { put(window[(offset+it) and window.lastIndex]) }
                }
            }
        }
        val data = ByteBuffer.wrap(out)
        return if (mode==2) data else map(data)
    }

    // One native map and a detail of its putting green, both in world X/Z.
    private fun map(data: ByteBuffer): ByteBuffer {
        fun ptr(i: Int) = data.getInt(i) and 0xffffff
        fun x(i: Int) = data.getShort(i).toInt()
        fun z(i: Int) = data.getShort(i+4).toInt()
        val targets = ptr(8)
        val sections=data.getInt(28)
        require(sections in 13..14 && data.getShort(targets).toInt()==0)
        var gx = 0
        var gz = 0
        for (i in 0..3) {
            gx += x(targets+i*8+2)
            gz += z(targets+i*8+2)
        }
        gx /= 4
        gz /= 4
        fun terrain(visit: (Int,Int,Int,Int) -> Unit) {
            repeat(sections) { section ->
                val header = 32+section*28
                val count = data.getInt(header)
                val list = ptr(header+4)
                require(count in 0..4096 && list<=data.limit()-count*8)
                var vertices = 0
                var surface = 0
                for (j in 0 until count) {
                    val at = list+8*j
                    when (data.get(at).toInt() and 255) {
                        0xb8 -> break
                        0xfd -> surface = when (ptr(at+4)) {
                            0x10 -> 6
                            0x240 -> 4
                            0xeb0 -> 5
                            0x10e0 -> 3
                            0xa50,0xc80,0x1540 -> 2
                            0x1bd0 -> 1
                            else -> 0
                        }
                        4 -> vertices = ptr(at+4)
                        0xbf -> if (surface>0) {
                            fun index(k: Int) = vertices+(data.get(at+k).toInt() and 254)*8
                            val a = index(5)
                            val b = index(6)
                            val c = index(7)
                            visit(surface,a,b,c)
                        }
                    }
                }
            }
        }
        // Include the full playing corridor, even when the fairway turns away from the tee.
        var lowX = gx
        var highX = gx
        var lowZ = gz
        var highZ = gz
        fun include(v: Int) {
            lowX = minOf(lowX,x(v))
            highX = maxOf(highX,x(v))
            lowZ = minOf(lowZ,z(v))
            highZ = maxOf(highZ,z(v))
        }
        terrain { surface,a,b,c ->
            if (surface>=3) {
                include(a)
                include(b)
                include(c)
            }
        }
        require(highZ>lowZ && highX>lowX)
        val scale = minOf((W-16f)/(highX-lowX),(W*2-32f)/(highZ-lowZ))
        val overview = Plot(W*2,(lowX+highX)/2,(lowZ+highZ)/2,scale)
        val green = Plot(W,gx,gz,W/3600f)
        terrain { surface,a,b,c ->
            overview.triangle(surface,x(a),z(a),x(b),z(b),x(c),z(c))
            green.triangle(surface,x(a),z(a),x(b),z(b),x(c),z(c))
        }
        val pixels = ByteBuffer.allocate(6*W*W)
        overview.write(pixels)
        green.write(pixels)
        pixels.rewind()
        return pixels
    }

    private class Plot(val height: Int, val cx: Int, val cz: Int, val scale: Float) {
        private val pixels = ByteArray(W*height)
        private fun x(v: Int) = W/2+(v-cx)*scale
        private fun y(v: Int) = height/2+(cz-v)*scale

        fun triangle(id: Int, ax: Int, az: Int, bx: Int, bz: Int, dx: Int, dz: Int) {
            val a = y(az)
            val b = y(bz)
            val d = y(dz)
            val top = maxOf(0,floor(minOf(a,b,d)).toInt())
            val bottom = minOf(height-1,ceil(maxOf(a,b,d)).toInt())
            for (row in top..bottom) {
                val v = row+.5f
                var left = W.toFloat()
                var right = Float.NEGATIVE_INFINITY
                fun edge(y0: Float, y1: Float, x0: Int, x1: Int) {
                    if ((v<y0)==(v<y1)) return
                    val at = x(x0)+(v-y0)/(y1-y0)*(x(x1)-x(x0))
                    left = minOf(left,at)
                    right = maxOf(right,at)
                }
                edge(a,b,ax,bx)
                edge(b,d,bx,dx)
                edge(d,a,dx,ax)
                if (right<0f || left>=W || left>=right) continue
                for (col in maxOf(0,left.toInt())..minOf(W-1,right.toInt())) {
                    val i = row*W+col
                    if (pixels[i]<id) pixels[i] = id.toByte()
                }
            }
        }

        fun write(out: ByteBuffer) {
            val colors = intArrayOf(0x124b,0x1b0b,0x2d09,0x8729,0x0581,0xf653,0xbfc9)
            for (pixel in pixels) out.putShort(colors[pixel.toInt()].toShort())
        }
    }

    private fun photo(c: Canvas, image: Bitmap, p: Paint) {
        val half = maxOf(620f,c.clipBounds.width()/2f)
        c.drawBitmap(image,null,RectF(620f-half,0f,620f+half,1080f),p)
    }

    fun title(c: Canvas, art: Map<String, Bitmap>, mark: Bitmap) {
        val p = Paint(Paint.FILTER_BITMAP_FLAG)
        photo(c,art.getValue("sky"),p)
        val box=if(mark.width>mark.height*3) RectF(98f,152f,1142f,454f) else RectF(98f,207f,1142f,698f)
        c.drawBitmap(mark,null,box,p)
    }

    // The Masters JPEG uses a black surround. Keep the lettering inside the oval intact.
    fun mastersMark(source:Bitmap):Bitmap {
        val w=source.width
        val h=source.height
        require(w==224 && h==64)
        val pixels=IntArray(w*h)
        source.getPixels(pixels,0,w,0,0,w,h)
        for(y in 0 until h) {
            fun clearEdge(range:IntProgression) {
                for(x in range) {
                    val i=y*w+x
                    val rgb=pixels[i]
                    if((rgb ushr 16 and 255)+(rgb ushr 8 and 255)+(rgb and 255)>150) break
                    pixels[i]=0
                }
            }
            clearEdge(0 until w)
            clearEdge(w-1 downTo 0)
        }
        return Bitmap.createBitmap(pixels,w,h,Bitmap.Config.ARGB_8888)
    }

    fun hole(values:Map<String,Int>):String {
        val base=if(values["sections"]==13) 0x802549b0.toInt() else 0x8024b010.toInt()
        return "hole"+(values.getValue("targets")-base)+"_"+(values.getValue("trees")-base)
    }

    private val marks = java.util.WeakHashMap<Bitmap,Bitmap>()

    fun draw(c: Canvas, art: Map<String, Bitmap>, values: Map<String, Int>) {
        val p = Paint(Paint.FILTER_BITMAP_FLAG)
        photo(c,art.getValue("palms"),p)
        val key = hole(values)
        val source = art.getValue("club")
        // Never the source as its own value: a weak map holds its values, so the picture would stay for good.
        val club = if(values["sections"]==13) source else marks.getOrPut(source) {
            val pixels = IntArray(234*111)
            source.getPixels(pixels,235,234,0,0,232,109)
            Bitmap.createBitmap(pixels,234,111,Bitmap.Config.ARGB_8888)
        }
        val map = art[key]
        if (map==null) {
            c.drawBitmap(club,null,RectF(98f,294f,1142f,786f),p)
            return
        }
        fun frame(src: Rect, box: RectF) {
            p.color = 0xfff9f1c2.toInt()
            c.drawRect(box.left-5,box.top-5,box.right+5,box.bottom+5,p)
            c.drawBitmap(map,src,box,p)
        }
        frame(Rect(0,0,W,2*W),RectF(696f,62f,1174f,1018f))
        frame(Rect(0,2*W,W,3*W),RectF(66f,436f,648f,1018f))
        val box=if(values["sections"]==13) RectF(66f,156f,648f,322f) else RectF(66f,103f,648f,376f)
        c.drawBitmap(club,null,box,p)
    }
}
