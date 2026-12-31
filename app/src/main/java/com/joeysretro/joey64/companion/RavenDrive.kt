package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF

/** Madden 2002 exhibition. The two nameplates identify the matchup, not possession. */
internal object RavenDrive {
    private fun field(c:Canvas) {
        val p = Paint()
        c.drawColor(0xff163d34.toInt())
        for (i in -5..5) {
            val x = 620f+184*i
            p.color = 0xff1b4d3c.toInt()
            c.drawRect(x-92,0f,x,1080f,p)
        }
        p.color = 0xff78a797.toInt()
        for (i in -6..5) {
            val x = 620f+184*i
            c.drawRect(x-2,0f,x+2,1080f,p)
            for (y in listOf(124f,936f)) for (j in 1..9) {
                val tick = x+j*18.4f
                c.drawRect(tick-2,y,tick+2,y+20,p)
            }
        }
        for (y in listOf(30f,1038f)) c.drawRect(-360f,y,1600f,y+12,p)
    }

    fun title(c:Canvas,mark:Bitmap) {
        field(c)
        val p = Paint(Paint.FILTER_BITMAP_FLAG)
        p.color = 0xff09162b.toInt()
        c.drawRect(20f,197f,1220f,883f,p)
        c.drawBitmap(mark,null,RectF(36f,211.5f,1204f,868.5f),p)
    }

    fun draw(c:Canvas,art:Map<String,Bitmap>,values:Map<String,Int>) {
        field(c)
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        fun strip(x:Int,y:Int,w:Int,h:Int,color:Long) {
            p.color = color.toInt()
            c.drawRect(x.toFloat(),y.toFloat(),(x+w).toFloat(),(y+h).toFloat(),p)
        }
        fun line(text:String,x:Int,y:Int,scale:Int) {
            val step = (if (text=="DOWN") 14 else 12)*scale
            val row = PageStrip(c,p)
            for ((i,ch) in text.withIndex()) {
                if (ch==' ') continue
                val key = if (ch==':') "colon" else ch.toString()
                val bitmap = art.getValue("@padded/"+key)
                row.tile(bitmap,i*step.toFloat(),y-10f*scale,16f*scale,20f*scale)
            }
            row.draw(x.toFloat())
        }
        strip(32,77,1176,926,0xff091429)
        strip(42,87,1156,906,0xffd8b05c)
        strip(49,94,1142,892,0xff0c192e)
        for (i in 0..1) {
            val x = 340+i*560
            val name = art.getValue("@padded/name"+values.getValue(if (i==0) "teamB" else "teamA"))
            strip(x-271,114,542,214,MaddenBank.panel(name).toLong() and 0xffffffff)
            c.drawBitmap(name,null,RectF(x-245f,136f,x+245f,306f),p)
        }
        val seconds = values.getValue("seconds")
        val clock = (seconds/60).toString()+":"+(seconds%60).toString().padStart(2,'0')
        line("QTR "+values.getValue("quarter"),340,467,8)
        line(clock,900,467,if (clock.length>4) 8 else 10)
        strip(78,595,1084,5,0xffd8b05c)
        strip(618,636,4,313,0xff57728d)
        line("DOWN",340,690,6)
        line("TO GO",900,690,6)
        line(values.getValue("down").toString(),340,855,10)
        line(values.getValue("yards").toString(),900,855,10)
    }
}
