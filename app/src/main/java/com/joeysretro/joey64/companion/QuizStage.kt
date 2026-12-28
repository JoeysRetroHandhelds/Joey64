package com.joeysretro.joey64.companion

import android.graphics.*
import org.json.JSONArray

internal object QuizStage {
    // The display list draws overlapping CI4 sprites in order. The last four
    // entries give the destination size and the used portion of a 64px tile.
    fun layers(raw:ByteArray, rows:JSONArray, colors:IntArray):IntArray {
        val pixels=IntArray(416*204)
        for (i in 0 until rows.length()) {
            val row=rows.getJSONArray(i)
            val left=row.getInt(3)
            val top=row.getInt(4)
            val bank=row.getInt(5)
            val w=row.getInt(6)
            val h=row.getInt(7)
            val sw=row.getInt(8)
            val sh=row.getInt(9)
            require(bank in 0..5 && sw in 1..64 && sh in 1..64)
            require(w in 1..65 && h in 1..65 && left in 0..416-w && top in 0..204-h)
            for (y in 0 until h) for (x in 0 until w) {
                val sx=(2*x+1)*sw/(2*w)
                val sy=(2*y+1)*sh/(2*h)
                val pair=raw[(i*2048+sy*32+sx/2) xor 3].toInt()
                val index=if (sx%2==0) (pair ushr 4) and 15 else pair and 15
                val color=colors[bank*16+index]
                if (color<0) pixels[(top+y)*416+left+x]=color
            }
        }
        return pixels
    }

    // Keep a mask of the red heart on the left of the title below the logo.
    // The quiz curtain itself is only resident after the title is unloaded.
    fun pack(pixels:IntArray):Bitmap {
        val packed=pixels.copyOf(416*244)
        for (y in 0 until 37) for (x in 0 until 44) {
            val color=pixels[(79+y)*416+1+x]
            if (Color.red(color)>56 && Color.green(color)<48)
                packed[(206+y)*416+1+x]=0xffa02540.toInt()
        }
        return Bitmap.createBitmap(packed,416,244,Bitmap.Config.ARGB_8888)
    }

    fun title(c:Canvas, image:Bitmap) {
        c.drawColor(0xff741328.toInt())
        val ink=Paint(Paint.FILTER_BITMAP_FLAG)
        val heart=Rect(0,205,46,244)
        for (j in 0..5) for (i in -4..4) {
            val x=520f+i*300+(j%2)*150
            val y=j*190f-12
            c.drawBitmap(image,heart,RectF(x,y,x+184,y+156),ink)
        }
        ink.color=0xff510e20.toInt()
        for (i in -3..3) c.drawRect(370f+i*300,0f,378f+i*300,1080f,ink)
        val scale=minOf(4f,(c.clipBounds.width()-88f)/416)
        c.drawBitmap(image,Rect(0,0,416,204),RectF(620-208*scale,540-102*scale,620+208*scale,540+102*scale),ink)
    }

    fun draw(c:Canvas, art:Map<String,Bitmap>, values:Map<String,Int>) {
        val p=Paint(Paint.ANTI_ALIAS_FLAG)
        c.drawColor(0xff62101f.toInt())
        for (i in -4..3) for (j in 0..3) {
            val x=620f+i*276
            val y=j*276f
            c.drawBitmap(art.getValue("wall"+(2*j+(i and 1))),null,RectF(x,y,x+276,y+276),null)
        }
        for (side in 0..1) {
            c.save()
            if (side==1) c.scale(-1f,1f,620f,540f)
            for (i in 0..1) {
                val x=30f+i*256
                c.drawBitmap(art.getValue("wall"+(16+i)),null,RectF(x,8f,x+256,264f),null)
            }
            c.restore()
        }
        p.color=0xff39101d.toInt()
        c.drawRect(46f,296f,1194f,963f,p)
        p.color=0xfff2bd15.toInt()
        c.drawRect(56f,284f,1184f,944f,p)
        p.color=0xff171717.toInt()
        c.drawRect(116f,344f,1124f,884f,p)
        for (j in 0..10) for (i in 0..18) {
            if (i in 1..17 && j in 1..9) continue
            p.color=if ((i+j)%2==0) 0xffffff00.toInt() else 0xffa18800.toInt()
            c.drawCircle(86f+i*1068f/18,314f+j*60,21f,p)
        }
        val score=values.getValue("score").toString()
        fun width(ch:Char)=when(ch) {
            '-' -> 6
            '1' -> 7
            '0','4','7' -> 9
            else -> 10
        }
        val units=score.sumOf { width(it)+2 }-2
        val scale=minOf(22f,930f/units)
        var x=620f-scale*units/2
        p.isFilterBitmap=true
        for (ch in score) {
            val glyph=art.getValue("@padded/"+ch)
            val y=614f-glyph.height*scale/2
            c.drawBitmap(glyph,null,RectF(x-scale,y,x+(glyph.width-1)*scale,y+glyph.height*scale),p)
            x+=(width(ch)+2)*scale
        }
    }
}
