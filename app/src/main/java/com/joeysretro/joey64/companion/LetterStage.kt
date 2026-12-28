package com.joeysretro.joey64.companion

import android.graphics.*

internal object LetterStage {
    private val used=ColorMatrixColorFilter(floatArrayOf(
        2.6f,0f,0f,0f,0f,
        0f,2.6f,0f,0f,0f,
        0f,0f,2.6f,0f,0f,
        0f,0f,0f,1f,0f
    ))

    private class Studio(val c:Canvas) {
        val p=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        fun box(l:Int,t:Int,r:Int,b:Int,color:Int) {
            p.color=Color.BLACK or color
            c.drawRect(l.toFloat(),t.toFloat(),r.toFloat(),b.toFloat(),p)
        }
        fun disc(x:Int,y:Int,r:Int,color:Int) {
            p.color=Color.BLACK or color
            c.drawCircle(x.toFloat(),y.toFloat(),r.toFloat(),p)
        }
        fun stage() {
            box(-360,0,1600,1080,0x101332)
            for(i in -12..12) {
                val x=620+i*81
                box(x,0,x+71,1080,0x20205b)
                box(x,0,x+6,1080,0x303879)
            }
            c.save()
            c.translate(620f,540f)
            disc(0,0,508,0x08071a)
            disc(0,0,496,0xe2b145)
            disc(0,0,488,0x713907)
            disc(0,0,478,0xffedaa)
            disc(0,0,468,0x160f21)
            val colors=intArrayOf(0xc03930,0xebc037,0x40859a,0xbf6584,0x442571,0x2d9870)
            val wedge=Path().apply {
                moveTo(0f,0f)
                lineTo(-57f,-455f)
                lineTo(0f,-459f)
                lineTo(57f,-455f)
                close()
            }
            repeat(24) {
                p.color=Color.BLACK or colors[it%6]
                c.drawPath(wedge,p)
                disc(0,-479,10,0xa66615)
                disc(0,-481,7,0xfffecc)
                c.rotate(15f)
            }
            disc(0,0,202,0x533008)
            disc(0,0,194,0xfbe681)
            disc(0,0,181,0x141238)
            c.restore()
        }
    }

    fun title(c:Canvas,image:Bitmap)=with(Studio(c)) {
        stage()
        // Tiles are laid out in cartridge header order, with a gap between words.
        for (row in 0..2) {
            val half=listOf(360,144,504)[row]
            val top=316+row*160
            box(620-half,top-5,620+half,top+142,0x0b0922)
        }
        c.drawBitmap(image,null,RectF(44f,284f,1196f,796f),p)
    }

    fun draw(c:Canvas,art:Map<String,Bitmap>,values:Map<String,Int>)=with(Studio(c)) {
        stage()
        box(46,164,1194,916,0x100b25)
        box(54,172,1186,908,0x94601e)
        box(60,178,1180,902,0xffec8d)
        box(64,182,1176,898,0x965e1f)
        box(78,196,1162,884,0x091529)
        for(i in 0..24) for(y in listOf(186,894)) disc(92+i*44,y,6,0xffffda)
        for(i in 0..25) {
            val x=92+(i%7)*152+if(i>=21)152 else 0
            val y=228+(i/7)*160
            val code=values.getValue("tile"+i)
            if(code!=32 && code!=65+i) continue
            p.colorFilter=if(code==32) used else null
            val index=if(code==32) i+26 else i
            c.drawBitmap(art.getValue("@padded/"+index),null,
                RectF(x-9f,y-9f,x+153f,y+153f),p)
        }
    }
}
