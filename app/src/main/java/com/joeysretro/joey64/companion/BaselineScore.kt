package com.joeysretro.joey64.companion

import android.graphics.*

internal object BaselineScore {
    fun title(c:Canvas,image:Bitmap) {
        c.drawBitmap(image,null,RectF(-180f,0f,1420f,1080f),Paint(Paint.FILTER_BITMAP_FLAG))
    }

    fun points(value:Int)=when(value) {
        0 -> 0
        1 -> 15
        2 -> 30
        3 -> 40
        else -> error("Unknown tennis point")
    }

    fun draw(c:Canvas,art:Map<String,Bitmap>,v:Map<String,Int>) {
        val p=Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        fun tile(key:String,x:Int,y:Int,w:Int,h:Int) {
            c.drawBitmap(art.getValue(key),null,RectF(x.toFloat(),y.toFloat(),(x+w).toFloat(),(y+h).toFloat()),p)
        }
        tile("sky",0,0,1240,176)
        for (i in 0..3) tile("fans",310*i,110,311,156)
        tile("court",0,262,1240,818)
        c.drawColor(0x59032321)
        fun line(x:Int,y:Int,w:Int,h:Int) {
            p.color=0xffe6eee1.toInt()
            c.drawRect(x.toFloat(),y.toFloat(),(x+w).toFloat(),(y+h).toFloat(),p)
        }
        for (x in intArrayOf(52,123,1107,1178)) line(x,302,10,732)
        for (y in intArrayOf(302,1024)) line(52,y,1136,10)
        line(615,302,10,732)
        for (i in 0..9) tile("net",20+120*i,628,121,96)
        line(19,622,1202,10)
        tile("post",0,606,52,133)
        tile("post",1188,606,52,133)
        // Keep the scoreboard order even as the players change ends.
        p.typeface=Typeface.DEFAULT_BOLD
        p.textAlign=Paint.Align.CENTER
        for (i in 0..1) {
            val x=351f+i*538f
            val score=points(v.getValue("points$i")).toString()
            val games=v.getValue("games$i").toString()
            p.textSize=252f
            p.color=0xff071a29.toInt()
            c.drawText(score,x+6f,565f,p)
            p.color=-1
            c.drawText(score,x,556f,p)
            p.textSize=216f
            p.color=0xff071a29.toInt()
            c.drawText(games,x+6f,957f,p)
            p.color=0xffffdc47.toInt()
            c.drawText(games,x,949f,p)
        }
        tile("racket",481,6,278,278)
    }
}
