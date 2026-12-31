package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF

import java.nio.ByteBuffer
import java.util.WeakHashMap

internal object FieldCase {
    internal data class Marker(val x: Float, val y: Float) {
        private fun clear(other: Marker, gap: Float): Boolean {
            val dx = x-other.x
            val dy = y-other.y
            return dx*dx+dy*dy >= gap*gap
        }

        fun label(player: Marker, other: Marker, first: Marker? = null): Marker {
            // Keep both numbers visible even when the objectives share a location.
            for (dy in intArrayOf(-56,56,-156,156,-256,256)) {
                if (y+dy !in 48f..848f) continue
                for (dx in intArrayOf(-72,72)) {
                    val tag = Marker(x+dx,y+dy)
                    if (tag.clear(player,72f) && tag.clear(other,60f) &&
                        (first == null || tag.clear(first,88f))) return tag
                }
            }
            return Marker(x-72,(y-56).coerceIn(48f,848f))
        }
    }

    private val glyphs = WeakHashMap<Bitmap,PageInk.Edges?>()

    private fun ink(glyph: Bitmap) = synchronized(glyphs) {
        glyphs.getOrPut(glyph) {
            PageInk.measure(glyph.width,glyph.height) { u,v ->
                if (glyph.getPixel(u,v) ushr 24 >= 112) -1 else 0
            }
        }
    }

    // Wrapper art is LZARI. Both distributions run in reverse symbol order.
    fun decode(rom: ByteBuffer, start: Int, length: Int, size: Int): ByteBuffer {
        require(size in 1..262144 && length in 7..262144 && start in 0..rom.limit()-length)
        require(Integer.reverseBytes(rom.getInt(start))==size)
        var bit = 32
        fun read(): Int {
            val i = bit++
            if (i>=length*8) {
                // The arithmetic decoder retains up to two bytes of lookahead.
                require(i<length*8+16)
                return 0
            }
            return (rom.get(start+i/8).toInt() ushr (7-i%8)) and 1
        }
        var low = 0
        var high = 131072
        var code = 0
        repeat(17) { code = code*2+read() }
        fun symbol(cumulative: IntArray): Int {
            val total = cumulative.last()
            val span = (high-low).toLong()
            val value = ((code-low+1)*total.toLong()-1)/span
            var a = 0
            var b = cumulative.lastIndex
            while (a+1<b) {
                val m = (a+b)/2
                if (cumulative[m]<=value) a=m else b=m
            }
            high = low+(span*cumulative[b]/total).toInt()
            low += (span*cumulative[a]/total).toInt()
            while (true) {
                val offset = when {
                    low>=65536 -> 65536
                    high<=65536 -> 0
                    low>=32768 && high<=98304 -> 32768
                    else -> break
                }
                low = (low-offset)*2
                high = (high-offset)*2
                code = (code-offset)*2+read()
            }
            return a
        }
        val distances = IntArray(4097)
        for (i in 0..4095) distances[i+1] = distances[i]+10000/(4296-i)
        val alphabet = IntArray(314) { 313-it }
        val freq = IntArray(314) { 1 }
        val sums = IntArray(315) { it }
        val output = ByteArray(size)
        var at = 0
        while (at<size) {
            val index = symbol(sums)
            val token = alphabet[index]
            if (sums.last()>=32767) {
                for (i in freq.indices) {
                    freq[i] = (freq[i]+1)/2
                    sums[i+1] = sums[i]+freq[i]
                }
            }
            var j = index
            while (j<313 && freq[j+1]==freq[index]) j++
            alphabet[index] = alphabet[j]
            alphabet[j] = token
            freq[j]++
            for (i in j+1..314) sums[i]++
            if (token<256) output[at++] = token.toByte()
            else {
                val distance = 4096-symbol(distances)
                val count = token-253
                require(count<=size-at)
                repeat(count) {
                    output[at] = if (at<distance) 32 else output[at-distance]
                    at++
                }
            }
        }
        require(bit>=length*8)
        return ByteBuffer.wrap(output)
    }

    private fun shell(c: Canvas, p: Paint) {
        val edges = c.clipBounds
        fun strip(y: Float,h: Float,color: Long) {
            p.color = color.toInt()
            c.drawRect(edges.left.toFloat(),y,edges.right.toFloat(),y+h,p)
        }
        strip(0f,1080f,0xff36442a)
        for (j in 0..10) {
            strip(24f+j*100,38f,0xff243019)
            strip(29f+j*100,39f,0xff546039)
            strip(35f+j*100,33f,0xff414e2d)
        }
        for (side in intArrayOf(-1,1)) {
            val u = 620f+side*552
            p.color = 0xff1c2515.toInt()
            c.drawRect(u-48,0f,u+48,1080f,p)
            p.color = 0xff606440.toInt()
            c.drawRect(u-38,0f,u+38,1080f,p)
            for (j in 0..18) {
                p.color = 0xffc5bb77.toInt()
                c.drawRect(u-29,6f+j*59,u-25,36f+j*59,p)
                c.drawRect(u+25,6f+j*59,u+29,36f+j*59,p)
            }
        }
    }

    fun title(c: Canvas, art: Map<String,Bitmap>, mark: Bitmap) {
        val p = Paint(Paint.FILTER_BITMAP_FLAG)
        shell(c,p)
        p.color = 0xff172012.toInt()
        c.drawRect(32f,91f,1208f,989f,p)
        c.drawBitmap(mark,null,RectF(52f,114f,1188f,966f),p)
    }

    fun draw(c: Canvas, art: Map<String,Bitmap>, values: Map<String,Int>) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        shell(c,p)
        fun box(x: Float,y: Float,w: Float,h: Float,color: Long) {
            p.color = color.toInt()
            c.drawRoundRect(x-w/2,y,x+w/2,y+h,12f,12f,p)
        }
        box(620f,16f,872f,872f,0xff20220e)
        box(620f,22f,860f,860f,0xffc7af76)
        c.drawBitmap(art.getValue("map"),null,RectF(206f,38f,1034f,866f),p)
        fun line(s: String, x: Float, y: Float, scale: Float, color: Long) {
            val widths = s.map { if (it==' ') 4 else art.getValue(it.toString()).width }
            val bounds = PageInk()
            var advance = 0f
            for ((index,ch) in s.withIndex()) {
                if (ch!=' ') {
                    val glyph = art.getValue(ch.toString())
                    ink(glyph)?.let { bounds.add(advance,glyph.width*scale,it) }
                }
                advance += widths[index]*scale
            }
            // The cells below overlap by 0.3 to prevent hairline gaps.
            var left = bounds.shift(x)-.15f
            for ((index,ch) in s.withIndex()) {
                if (ch!=' ') {
                    val glyph = art.getValue(ch.toString())
                    p.color = color.toInt()
                    for (j in 0 until glyph.height) for (i in 0 until glyph.width) {
                        if (glyph.getPixel(i,j) ushr 24 < 112) continue
                        val u = left+i*scale
                        val v = y+j*scale
                        c.drawRect(u,v,u+scale+.3f,v+scale+.3f,p)
                    }
                }
                left += widths[index]*scale
            }
        }
        fun pin(x: Float, y: Float, radius: Float, color: Long) {
            p.color = 0xff11170d.toInt()
            c.drawCircle(x,y,radius+5,p)
            p.color = color.toInt()
            c.drawCircle(x,y,radius,p)
        }
        val playerX = 401.5f+values.getValue("px")*23/24f
        val playerY = 854.5f+values.getValue("pz")*23/24f
        val player = Marker(playerX,playerY)
        val objectives = List(2) { i ->
            Marker(401.5f+values.getValue("mx$i")*23/24f,854.5f+values.getValue("mz$i")*23/24f)
        }
        val first = objectives[0].label(player,objectives[1])
        val labels = listOf(first,objectives[1].label(player,objectives[0],first))
        p.color = 0xff11170d.toInt()
        p.strokeWidth = 9f
        for ((i,tag) in labels.withIndex()) {
            c.drawLine(tag.x,tag.y,objectives[i].x,objectives[i].y,p)
        }
        for (i in 0..1) {
            val status = values.getValue("status$i")
            val color = when (status) {
                0 -> 0xffffda66
                1 -> 0xff98df87
                else -> 0xffff8769
            }
            val tag = labels[i]
            pin(objectives[i].x,objectives[i].y,10f,color)
            pin(tag.x,tag.y,35f,color)
            val number = (i+1).toString()
            line(number,tag.x,tag.y-29,6.5f,0xff171811)
            val center = 327f+i*586
            box(center,897f,574f,171f,0xff18200e)
            box(center,903f,562f,159f,0xff333d23)
            box(center,982f,540f,72f,0xff191e12)
            // The cartridge stores each mission order in six big-endian words.
            val raw = buildString {
                val base = if (i==0) 0x74a3f4 else 0x74a428
                for (j in 0..5) {
                    val word = values.getValue("char"+(base+4*j).toString(16))
                    for (shift in 24 downTo 0 step 8) append(((word ushr shift) and 255).toChar())
                }
            }
            val caption = if (i==0) raw.take(4)+" "+raw.substring(16,21)
                else raw.take(6)+" "+raw.substring(13,23)
            if (caption.all { it==' ' || art.containsKey(it.toString()) }) {
                line(listOf(number,caption).joinToString(" "),center,911f,5.0f,0xfffff6cf)
            }
            val state = when (status) {
                0 -> "Incomplete"
                1 -> "Complete"
                else -> "Failed"
            }
            line(state,center,987f,6.2f,color)
        }
        pin(playerX,playerY,21f,0xff65ff67)
        pin(playerX,playerY,6f,0xffecffd5)
    }
}
