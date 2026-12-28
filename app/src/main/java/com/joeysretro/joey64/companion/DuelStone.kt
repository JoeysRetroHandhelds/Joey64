package com.joeysretro.joey64.companion

import android.graphics.*

internal object DuelStone {
    private class Arena(val c:Canvas) {
        val p=Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        fun block(l:Int,t:Int,r:Int,b:Int,rgb:Int) {
            p.color=Color.BLACK or rgb
            c.drawRect(l.toFloat(),t.toFloat(),r.toFloat(),b.toFloat(),p)
        }
        fun steel(top:Int,bottom:Int) {
            block(-360,top,1600,bottom,0x090e19)
            block(-360,top+6,1600,bottom-6,0x61667a)
            block(-360,top+10,1600,bottom-14,0x252d3b)
            for(i in -4..4) {
                val x=620f+i*220
                for(y in listOf(top+27,bottom-31)) {
                    p.color=Color.rgb(11,15,22)
                    c.drawCircle(x,y.toFloat(),10f,p)
                    p.color=Color.rgb(83,90,104)
                    c.drawCircle(x,y-2f,7f,p)
                }
            }
        }
        fun warehouse() {
            block(-360,0,1600,1080,0x10161d)
            for(i in -5..5) for(j in 0..9) {
                val x=535+i*182
                val y=j*112-18
                val light=if ((i*i+3*j)%7==1) 0x354e5c else 0x253946
                block(x,y,x+170,y+100,light)
                block(x,y,x+170,y+4,0x425463)
                block(x+83,y,x+87,y+100,0x17252f)
                block(x,y+48,x+170,y+52,0x17252f)
            }
            steel(58,159)
            steel(921,1022)
        }
        fun plate(l:Int,t:Int,r:Int,b:Int) {
            block(l-18,t-18,r+18,b+18,0x080a12)
            block(l-10,t-10,r+10,b+10,0x848797)
            block(l-5,t-5,r+5,b+5,0x333547)
            block(l,t,r,b,0x0a101b)
        }
    }

    fun title(c:Canvas,image:Bitmap)=with(Arena(c)) {
        warehouse()
        plate(44,270,1196,810)
        c.drawBitmap(image,null,RectF(44f,270f,1196f,810f),p)
    }

    fun draw(c:Canvas,art:Map<String,Bitmap>,values:Map<String,Int>)=with(Arena(c)) {
        warehouse()
        plate(52,235,1188,449)
        fun meter(length:Int) {
            // The HUD counts outwards from the clock in 115 units on each side.
            block(88,319,534,381,0x191926)
            val start=534-(446*length+57)/115
            if (length>0) {
                block(start,319,534,381,0x9c335a)
                block(start,319,534,369,0xc74c73)
                block(start,319,534,357,0xc27093)
                block(start,319,534,344,0x9da5ad)
                block(start,319,534,331,0x86c6b9)
            }
            c.drawBitmap(art.getValue("@padded/bezel"),null,RectF(76f,242f,596f,425f),p)
        }
        meter(values.getValue("left"))
        c.save()
        c.translate(1240f,0f)
        c.scale(-1f,1f)
        meter(values.getValue("right"))
        c.restore()
        plate(332,481,908,875)
        val seconds=values.getValue("seconds")
        for(i in 0..1) {
            val digit=if(i==0) seconds/10 else seconds%10
            val x=504f+i*232
            c.drawBitmap(art.getValue("@padded/"+digit),null,RectF(x-110f,480f,x+110f,876f),p)
        }
    }
}
