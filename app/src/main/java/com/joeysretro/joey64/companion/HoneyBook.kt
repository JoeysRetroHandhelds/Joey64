package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Rect

@Suppress("UNUSED_PARAMETER")
internal object HoneyBook {
    // The menu texture has sixteen columns of 32-pixel squares.
    fun compose(mark:Bitmap):Bitmap {
        val raw=IntArray(512*256)
        mark.getPixels(raw,0,512,0,0,512,256)
        val pixels=IntArray(raw.size) { i ->
            val x=i%512
            val y=i/512
            raw[(y/32*16+x/32)*1024+y%32*32+x%32]
        }
        // Keep the board intact and extend the treetops to meet its sloping rim.
        for(x in 252..408) {
            val rim=72-(x-252)*6/156
            for(y in rim-1 downTo 42) {
                val source=42+(y-42)*8/(rim-42)
                pixels[y*512+x]=pixels[source*512+x]
            }
        }
        return Bitmap.createBitmap(pixels,512,256,Bitmap.Config.ARGB_8888)
    }

    fun title(c:Canvas,art:Map<String,Bitmap>,mark:Bitmap) {
        val p=Paint(3)
        // Keep the menu's 4:3 projection, cropping only forest on wide screens.
        val w=maxOf(1440f,(c.clipBounds.right-c.clipBounds.left).toFloat())
        c.drawBitmap(mark,null,RectF(620-w/2,540-w*.375f,620+w/2,540+w*.375f),p)
    }

    private val numbers=java.util.WeakHashMap<Bitmap,Array<Bitmap>>()
    private fun glyph(sheet:Bitmap,slot:Int):Bitmap=synchronized(numbers) {
        numbers.getOrPut(sheet) {
            Array(9) { i ->
                // The original atlas has no blank row between characters.
                val data=IntArray(23*23)
                sheet.getPixels(data,24,23,i%3*21,i/3*21,21,21)
                Bitmap.createBitmap(data,23,23,Bitmap.Config.ARGB_8888)
            }
        }[slot]
    }

    fun draw(c:Canvas,art:Map<String,Bitmap>,values:Map<String,Int>) {
        val p=Paint(3)
        val count=values.getValue("pots")
        for(i in 0..23) {
            val x=-340f+i%6*320
            val y=-100f+i/6*320
            c.drawBitmap(art.getValue("woodland$i"),null,RectF(x,y,x+320,y+320),p)
        }
        fun tile(key:String,x:Float,y:Float,size:Float) {
            c.drawBitmap(art.getValue(key),null,RectF(x,y,x+size,y+size),p)
        }
        for(i in -4..3) tile("plank",620f+i*256,60f,256f)
        fun number(n:Int):Bitmap {
            val slot=if(n==9) 0 else n
            val sheet=art.getValue(if(n==9) "nine" else "digits")
            return glyph(sheet,slot)
        }
        tile("face",32f,87f,190f)
        val tries=number(values.getValue("tries"))
        c.drawBitmap(tries,null,RectF(216f,127f,334f,245f),p)
        val left=PageInk().apply { add(tries,216f,118f) }
        val right=PageInk().apply { add(art.getValue("owl"),832f,190f) }
        val strip=PageStrip(c,p)
        strip.tile(art.getValue("jar"),0f,87f,190f,190f)
        strip.tile(number(count/10),195f,127f,118f,118f)
        strip.tile(number(count%10),315f,127f,118f,118f)
        strip.draw(left.gapTo(right,583f))
        tile("owl",832f,87f,190f)
        tile("goal",1022f,87f,190f)
        for(i in 0 until 60) {
            val x=116f+112*(i%10)
            val y=396f+108*(i/10)
            p.color=0xbb452405.toInt()
            c.drawCircle(x,y,47f,p)
            p.color=-1
            if(i<count) c.drawCenteredImage(art.getValue("jar"),null,x,y-43,86f,86f,p)
        }
    }
}
