package com.joeysretro.joey64.companion

import android.graphics.*

internal object SoccerBadge {
    fun title(c:Canvas,image:Bitmap) {
        c.drawBitmap(image,null,RectF(0f,0f,1240f,1080f),Paint(Paint.FILTER_BITMAP_FLAG))
    }

    data class Training(val month:Int,val week:Int,val day:Int,val sky:Int)

    fun training(v:Map<String,Int>):Training? {
        fun read(list:String):Training? {
            fun tile(key:String, base:Int, stride:Int, count:Int):Int? {
                if (v["$key${list}Bank"]!=0x8037) return null
                val delta=(v["$key$list"] ?: return null)-base
                return if(delta in 0 until count*stride && delta%stride==0) delta/stride else null
            }
            val sky=(v["sky$list"] ?: return null)-0xd350
            if(v["sky${list}Bank"]!=0x8038 || sky !in 0 until 6*288 || sky%288!=0) return null
            return Training(tile("month",0x7c90,128,12) ?: return null,
                tile("week",0x7c90,128,5) ?: return null,
                tile("practice",0x75b0,192,6) ?: return null,sky/288)
        }
        val a=read("A") ?: return null
        val b=read("B") ?: return null
        // The sun and clouds each cycle through several animation frames.
        return a.takeIf { it.copy(sky=b.sky)==b && (it.sky<4)==(b.sky<4) }
    }

    fun draw(c:Canvas,art:Map<String,Bitmap>,v:Map<String,Int>) {
        val t=training(v) ?: return
        val p=Paint()
        fun tile(k:String,x:Int,y:Int,w:Int,h:Int) {
            c.drawBitmap(art.getValue(k),null,RectF(x.toFloat(),y.toFloat(),(x+w).toFloat(),(y+h).toFloat()),p)
        }
        c.drawColor(0xff101831.toInt())
        tile("band0",0,28,1240,204)
        tile("date0",158,66,512,128)
        tile("num${t.month}",30,66,128,128)
        tile("num${t.week}",414,66,128,128)
        tile("day${t.day}",670,66,192,128)
        tile("sky${t.sky}",968,30,200,200)
        tile("gym0",0,250,1240,620)
        for (i in 0..5) {
            val x=20+i*200
            if (i==t.day) {
                p.color=0xff087969.toInt()
                c.drawRect(x.toFloat(),890f,x+200f,1060f,p)
            }
            c.drawCenteredImage(art.getValue("day$i"),null,x+100f,912f,192f,128f,p)
        }
    }
}
