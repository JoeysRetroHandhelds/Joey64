package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.LinearGradient
import android.graphics.Shader

internal object CapsuleGlass {
    fun draw(c: Canvas, art: Map<String, Bitmap>, values: Map<String, Int>) =
        bottle(c,art,values,null)

    fun title(c: Canvas, mark: Bitmap) =
        bottle(c,emptyMap(),emptyMap(),mark)

    private val edges = java.util.WeakHashMap<Bitmap,Bitmap>()
    private fun pad(src: Bitmap) = synchronized(edges) {
        edges.getOrPut(src) {
            val w = src.width+2
            val h = src.height+2
            val pixels = IntArray(w*h)
            src.getPixels(pixels,w+1,w,0,0,w-2,h-2)
            Bitmap.createBitmap(pixels,w,h,Bitmap.Config.ARGB_8888)
        }
    }

    private fun bottle(c: Canvas, art: Map<String, Bitmap>, values: Map<String, Int>, mark: Bitmap?) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val pixel = Paint()
        fun box(x: Int, y: Int, w: Int, h: Int, r: Int, color: Long) {
            p.color = color.toInt()
            c.drawRoundRect(x.toFloat(),y.toFloat(),(x+w).toFloat(),(y+h).toFloat(),r.toFloat(),r.toFloat(),p)
        }
        fun dot(x: Int, y: Int, r: Int, color: Long) {
            p.color = color.toInt()
            c.drawCircle(x.toFloat(),y.toFloat(),r.toFloat(),p)
        }
        fun pic(b: Bitmap, x: Int, y: Int, scale: Float) {
            val im = pad(b)
            val w = im.width*scale/2
            val h = im.height*scale/2
            p.color = -1
            c.drawBitmap(im,null,RectF(x-w,y-h,x+w,y+h),if (b.height<=32) pixel else p)
        }
        if (mark!=null) {
            p.shader=LinearGradient(0f,0f,0f,840f,0xff3470cf.toInt(),0xffa1f5ff.toInt(),Shader.TileMode.CLAMP)
            c.drawRect(-340f,0f,1580f,1080f,p)
            p.shader=null
            for(x in listOf(-220,294,946,1460)) {
                val y=if(x==294 || x==946) 119 else 243
                box(x-104,y-29,208,66,33,0xffefffff)
                dot(x-30,y-23,55,0xffffffff)
                dot(x+28,y-10,42,0xffffffff)
            }
            for(i in -2..6) {
                val x=67+i*246
                val y=if(i%2==0) 891 else 963
                dot(x,y,212,0xff126849)
                dot(x-15,y,202,if(i%2==0) 0xff20a452 else 0xff6dc531)
                dot(x-85,y-123,22,0x77d1fa88)
            }
            box(-340,911,1920,169,0,0xff79472e)
            box(-340,901,1920,42,0,0xffa1df3b)
            for(i in -12..12) dot(620+80*i,938,41,0xff64b328)
            c.save()
            c.translate(620f,768f)
            c.rotate(-22f)
            box(-115,-45,230,90,45,0xff8b321b)
            box(-111,-41,222,78,39,0xffffcd15)
            dot(-72,-2,39,0xfff03420)
            box(-72,-41,72,78,0,0xfff03420)
            box(-88,-28,65,13,6,0xffff9288)
            box(16,-28,62,13,6,0xfffff19a)
            c.restore()
            pic(mark,620,405,1080f/mark.width)
            return
        }
        val counts=IntArray(3)
        val tiles=arrayOfNulls<Bitmap>(128)
        for(i in tiles.indices) {
            if(values.getValue("filled$i")==0) continue
            val cell=values.getValue("tile$i")
            val shape=cell ushr 8
            val color=cell and 255
            if(color>2) return
            tiles[i]=when(shape) {
                in 0..4 -> art.getValue("c${color}_$shape")
                in 7..12,in 16..21 -> {
                    counts[color]++
                    art.getValue("v$color")
                }
                else -> return
            }
        }
        if(counts.sum()!=values.getValue("total")) return
        val ink=0xff111228
        c.drawColor(0xff38252a.toInt())
        for(j in 0..9) for(i in -3..7) {
            val x=i*212-j%2*106
            box(x,108*j,204,100,13,0xff865052)
            box(x,108*j+8,204,92,13,if((i+j)%3==0) 0xff673840 else 0xff713d43)
        }
        for (i in 0..3) {
            val color=listOf(ink,0xff6990aa,0xffd5f7fc,ink)[i]
            val n=listOf(0,7,19,27)[i]
            box(175+n,27+n,258-2*n,150,17,color)
            box(39+n,107+n,530-2*n,955-2*n,52,color)
        }
        box(203,59,202,130,8,ink)
        box(80,159,9,796,4,0xff364668)
        box(519,159,9,796,4,0xff364668)
        for(i in tiles.indices) tiles[i]?.let {
            pic(it,122+52*(i%8),181+52*(i/8),5f)
        }
        for (i in 0..2) {
            val y=200+i*340
            box(716,y-104,480,208,100,ink)
            box(733,y-92,450,184,92,0xff8bb5cd)
            box(742,y-80,428,160,80,ink)
            dot(796,y+6,154,ink)
            dot(796,y,147,0xffadc6cf)
            dot(796,y,132,0xff1c2337)
            val face=art.getValue("face$i")
            pic(face,796,y,6f)
            val glyphs=counts[i].toString().map { art.getValue(it.toString()) }
            val strip=PageStrip(c,pixel)
            var left=0f
            for (digit in glyphs) {
                val image=pad(digit)
                strip.tile(image,left,y-4f*image.height,8f*image.width,8f*image.height)
                left+=8*(digit.width+2)
            }
            strip.draw(1055f)
        }
    }
}
