package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF

internal object SnowRun {
    // I8 transports the logo's IA8 or RGBA32 texels and the separate CI8 mountain bank.
    fun compose(mark:Bitmap):Bitmap {
        val sheet = IntArray(mark.width*mark.height)
        mark.getPixels(sheet,0,mark.width,0,0,mark.width,mark.height)
        fun sample(x:Int,y:Int) = sheet[y*mark.width+x] and 255
        val base = if (mark.width == 512) 264 else 72
        val palette = IntArray(256) {
            val row = base+it/128
            val v = sample(2*it%256,row)*256+sample(2*it%256+1,row)
            fun channel(shift:Int) = (v ushr shift and 31)*255/31
            0xff000000.toInt() or (channel(11) shl 16) or (channel(6) shl 8) or channel(1)
        }
        if (base == 264) {
            // Keep the mountain and the Japanese mark separate to fill taller screens.
            val layers = IntArray(256*(112+132)) { i ->
                if (i < 256*112) palette[sample(i%256,base+2+i/256)] else {
                    val start = (i-256*112)*4
                    fun byte(j:Int) = sheet[start+j] and 255
                    (byte(3) shl 24) or (byte(0) shl 16) or (byte(1) shl 8) or byte(2)
                }
            }
            return Bitmap.createBitmap(layers,256,244,Bitmap.Config.ARGB_8888)
        }
        val pixels = IntArray(512*224) { palette[sample(it%512/2,74+it/1024)] }
        for (row in 0..1) for (y in 0 until 72) for (x in 0 until 242+16*row) {
            val v = sample(x+row*242,y)
            val alpha = v and 15
            if (alpha==0) continue
            val i = (40+row*72+y)*512+135-8*row+x
            fun channel(shift:Int):Int {
                val dark = 0x19445d ushr shift and 255
                val light = (if (row==0) 0x9ecfe7 else 0xffffff) ushr shift and 255
                val ink = dark+(light-dark)*(v ushr 4)/15
                return ((pixels[i] ushr shift and 255)*(15-alpha)+ink*alpha)/15
            }
            pixels[i]=0xff000000.toInt() or (channel(16) shl 16) or (channel(8) shl 8) or channel(0)
        }
        return Bitmap.createBitmap(pixels,512,224,Bitmap.Config.ARGB_8888)
    }

    private fun slope(c:Canvas) {
        c.drawColor(0xff33618b.toInt())
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        fun bank(top:Float,color:Long) {
            val path = Path()
            path.moveTo(-350f,top+210)
            path.lineTo(1590f,top)
            path.lineTo(1590f,1080f)
            path.lineTo(-350f,1080f)
            path.close()
            p.color = color.toInt()
            c.drawPath(path,p)
        }
        bank(550f,0xff8dc3df)
        bank(594f,0xffd5eeff)
        bank(671f,0xfff7fcff)
        p.color = 0xffcfe7fa.toInt()
        for (i in 0..100) c.drawCircle(-340f+(i*113%1920),10f+(i*97%595),3f+i%6,p)
    }

    fun title(c:Canvas,mark:Bitmap) {
        val p = Paint(Paint.FILTER_BITMAP_FLAG)
        if (mark.width == 256) {
            val half = maxOf(1240f,c.clipBounds.width()/2f)
            c.drawBitmap(mark,Rect(0,0,256,112),RectF(620-half,0f,620+half,1080f),p)
            c.drawBitmap(mark,Rect(0,112,256,244),RectF(60f,251f,1180f,828.5f),p)
            return
        }
        slope(c)
        p.color=0xffe8faff.toInt()
        c.drawRect(12f,268f,1228f,812f,p)
        c.drawBitmap(mark,null,RectF(20f,277.5f,1220f,802.5f),p)
    }

    fun speed(bits: Int, metric: Boolean) =
        (Float.fromBits(bits) * (if (metric) 3.6f else 2.237f)).toInt()

    fun draw(c:Canvas,art:Map<String,Bitmap>,values:Map<String,Int>) {
        slope(c)
        val metric = "@padded/k" in art
        val speed = speed(values.getValue("speed"),metric).toString()
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        p.color=0xff192c45.toInt()
        c.drawRoundRect(54f,119f,1186f,790f,64f,64f,p)
        val digits = speed.map { art.getValue("@padded/"+it) }
        val reading = PageStrip(c,p)
        // Metric readings reach three digits. Leave the same clear margin
        // inside the panel at either end and preserve the glyph aspect ratio.
        val span = digits.sumOf { it.width-2 } + 5*(digits.size-1)
        val scale = minOf(18f,1060f/span)
        var left = 0f
        for (glyph in digits) {
            val height = glyph.height*scale
            reading.tile(glyph,left-scale,453f-height/2,glyph.width*scale,height)
            left += (glyph.width+3)*scale
        }
        reading.draw(620f)
        p.color=0xff305478.toInt()
        c.drawRoundRect(300f,820f,940f,1010f,52f,52f,p)
        val units = PageStrip(c,p)
        var x=0f
        for (ch in if (metric) "kph" else "mph") {
            val glyph=art.getValue("@padded/"+ch)
            units.tile(glyph,x,825f,glyph.width*10f,180f)
            x+=glyph.width*10+6
        }
        units.draw(620f)
    }
}
