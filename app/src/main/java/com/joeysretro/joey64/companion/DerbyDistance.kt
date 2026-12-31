package com.joeysretro.joey64.companion

import android.graphics.*

internal object DerbyDistance {
    fun title(c:Canvas,image:Bitmap) {
        c.drawBitmap(image,Rect(0,0,312,240),RectF(0f,0f,1240f,1080f),Paint(Paint.FILTER_BITMAP_FLAG))
    }

    // The two portraits take different numbers of commands before the distance line.
    fun matches(v:Map<String,Int>):Boolean {
        val first=v["studField"]==0x294b90
        if (!first && v["studField"]!=0x294030) return false
        if (v["studHorse"]!=(if (first) 0x260930 else 0x25f970)) return false
        val digits=if (first) "1800  2400" else "1600  2000"
        val key=if (first) "long" else "short"
        return digits.indices.all { i ->
            val ch=digits[i]
            v["$key$i"]==(if (ch==' ') 0x99f8 else 0x9a10+4*(ch-'0'))
        }
    }

    fun draw(c:Canvas,art:Map<String,Bitmap>,v:Map<String,Int>) {
        val p=Paint(Paint.FILTER_BITMAP_FLAG)
        fun tile(name:String,x:Int,y:Int,w:Int,h:Int,src:Rect?=null) {
            c.drawBitmap(art.getValue(name),src,RectF(x.toFloat(),y.toFloat(),(x+w).toFloat(),(y+h).toFloat()),p)
        }
        val first=v.getValue("studField")==0x294b90
        val key=if (first) "long" else "short"
        tile(key+"Field",0,0,1240,880)
        tile(key+"Horse",83,80,1074,800)
        if (first) tile("tail",827,560,248,320)
        tile("paper",0,880,1240,200,Rect(24,4,148,22))
        for (start in listOf(0,6)) {
            val distance=PageStrip(c,p)
            for (i in start until start+4) {
                val x=(v.getValue("$key$i")-0x9a10)*2
                distance.tile(art.getValue("digits"),(i-start)*75f,923f,75f,120f,Rect(x,0,x+8,12))
            }
            distance.draw(425f+start*75)
        }
    }
}
