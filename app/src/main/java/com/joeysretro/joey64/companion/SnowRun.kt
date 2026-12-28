package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF

internal object SnowRun {
    // I8 transports the logo's IA8 texels and the separate CI8 mountain bank.
    fun compose(mark:Bitmap):Bitmap {
        val sheet = IntArray(500*186)
        mark.getPixels(sheet,0,500,0,0,500,186)
        fun sample(x:Int,y:Int) = sheet[y*500+x] and 255
        val palette = IntArray(256) {
            val v = sample(2*it%256,72+it/128)*256+sample(2*it%256+1,72+it/128)
            fun channel(shift:Int) = (v ushr shift and 31)*255/31
            0xff000000.toInt() or (channel(11) shl 16) or (channel(6) shl 8) or channel(1)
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
        slope(c)
        val p = Paint(Paint.FILTER_BITMAP_FLAG)
        p.color=0xffe8faff.toInt()
        c.drawRect(12f,268f,1228f,812f,p)
        c.drawBitmap(mark,null,RectF(20f,277.5f,1220f,802.5f),p)
    }

    fun draw(c:Canvas,art:Map<String,Bitmap>,values:Map<String,Int>) {
        slope(c)
        val speed = (Float.fromBits(values.getValue("speed"))*2.237f).toInt().toString()
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        p.color=0xff192c45.toInt()
        c.drawRoundRect(54f,119f,1186f,790f,64f,64f,p)
        val digits = speed.map { art.getValue("@padded/"+it) }
        // The atlas is proportional. Centre the ink, keeping one clear pixel on each side.
        val width = digits.sumOf { it.width-2 }*18f+(digits.size-1)*90f
        var left = 620f-width/2+8f // compensate for the right-hand shadow
        for (glyph in digits) {
            val right = left+(glyph.width-2)*18f
            c.drawBitmap(glyph,null,RectF(left-18,147f,right+18,759f),p)
            left=right+90
        }
        p.color=0xff305478.toInt()
        c.drawRoundRect(300f,820f,940f,1010f,52f,52f,p)
        var x=404f
        for (ch in "mph") {
            val glyph=art.getValue("@padded/"+ch)
            c.drawBitmap(glyph,null,RectF(x,825f,x+glyph.width*10,1005f),p)
            x+=glyph.width*10+6
        }
    }
}
