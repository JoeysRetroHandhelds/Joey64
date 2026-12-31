package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader

/** The four progress meters share the game's start-to-finish direction. */
internal object SkiLift {
    private class Slope(val c:Canvas, val art:Map<String,Bitmap>) {
        val p=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val navy=0x14335d

        private fun ink(rgb:Int):Paint {
            p.color=rgb or -0x1000000
            return p
        }

        fun bar(x:Int,y:Int,w:Int,h:Int,rgb:Int) {
            c.drawRect(x.toFloat(),y.toFloat(),(x+w).toFloat(),(y+h).toFloat(),ink(rgb))
        }

        fun disc(x:Int,y:Int,r:Int,rgb:Int) {
            c.drawOval((x-r).toFloat(),(y-r).toFloat(),(x+r).toFloat(),(y+r).toFloat(),ink(rgb))
        }

        fun poly(rgb:Int,vararg v:Int) {
            val path=Path()
            path.moveTo(v[0].toFloat(),v[1].toFloat())
            for (i in 2 until v.size step 2) path.lineTo(v[i].toFloat(),v[i+1].toFloat())
            path.close()
            c.drawPath(path,ink(rgb))
        }

        fun sprite(key:String,x:Int,y:Int,h:Int,strip:PageStrip?=null) {
            val src=art.getValue(key)
            val image=art["@padded/"+key] ?: src
            val scale=h*.5f/src.height
            val w2=image.width*scale
            val h2=image.height*scale
            if (strip == null) c.drawCenteredImage(image,null,x.toFloat(),y-h2,2*w2,2*h2,ink(0xffffff))
            else strip.tile(image,x-w2,y-h2,2*w2,2*h2)
        }

        fun digits(value:String,x:Int,y:Int,strip:PageStrip) {
            val step=if ('/' in value) 56 else 54
            value.forEachIndexed { i,ch -> sprite(ch.toString(),x+step*i-step*(value.length-1)/2,y,88,strip) }
        }

        private fun spruce(x:Int,y:Int,s:Int) {
            bar(x-s/10,y-s,s/5,s,navy)
            for (i in 2 downTo 0) {
                val a=y-3*s+i*s*3/4
                val d=s*(i+2)/5
                poly(0x15537b,x,a,x-d,a+s*5/4,x+d,a+s*5/4)
                poly(0x268da9,x,a,x-d,a+s*5/4,x,a+s)
                poly(0xd6f8ff,x,a-8,x-d,a+s,x,a+3*s/4,x+d,a+s)
            }
        }

        fun mountain() {
            p.shader=LinearGradient(0f,0f,0f,770f,0xff1374dd.toInt(),0xffccfaff.toInt(),Shader.TileMode.CLAMP)
            bar(-340,0,1920,1080,0xffffff)
            p.shader=null
            disc(740,120,86,0x8de6ff)
            disc(740,120,73,0xfffaba)
            for (i in -2..3) {
                val x=430*i+180
                val y=460+(i and 1)*98
                poly(0x6698d8,x-480,910,x,y,x+460,910)
                poly(0x9acff4,x-480,910,x,y,x-74,y+206,x+11,y+163,x-71,910)
                poly(0xffffff,x-178,y+167,x,y,x+185,y+181,x+50,y+105,x+58,y+142,x-35,y+70)
                poly(0xc5e2ff,x,y,x+185,y+181,x+50,y+105)
            }
            for (i in -7..27) spruce(i*61,886,24+(i*i%13)*2)
            poly(0xb9ddfa,-340,755,620,946,1580,755,1580,1080,-340,1080)
            poly(0xf8ffff,-340,966,1230,813,1580,830,1580,1080,-340,1080)
            poly(0xd9efff,-340,850,1580,1060,1580,1080,-340,1080)
            for (i in 0..3) for (edge in intArrayOf(-1,1)) {
                spruce(620+edge*(530+i*136),947-(i%3)*31,118+i*28)
            }
        }

        fun chair(x:Int,y:Int,accent:Int) {
            bar(x-8,y-134,16,40,navy)
            bar(x-3,y-132,5,36,0xd3eaf7)
            for (d in intArrayOf(-1,1)) {
                poly(navy,x-12*d,y-106,x+6*d,y-117,x+88*d,y-56,x+88*d,y+68,x+69*d,y+68,x+69*d,y-48)
                bar(x+79*d-3,y-48,6,109,0xb6d0ea)
            }
            bar(x-97,y+48,194,34,navy)
            bar(x-90,y+55,180,14,accent)
            disc(x,y-131,23,navy)
            disc(x,y-131,14,accent)
            disc(x,y-131,6,navy)
        }

        fun counters(v:Map<String,Int>) {
            bar(54,72,1132,194,navy)
            bar(64,92,1112,164,0x9d4433)
            for (x in 84..1070 step 556) {
                bar(x-6,98,528,142,0x632639)
                bar(x,104,516,130,0xffba46)
                bar(x+6,110,504,118,0xffffd8)
            }
            poly(navy,78,34,1162,34,1216,98,24,98)
            poly(0xda3546,83,44,1157,44,1199,90,41,90)
            poly(0xceefff,83,24,1157,24,1198,65,42,65)
            poly(0xffffff,83,24,1157,24,1186,52,54,52)
            val lap=PageStrip(c,ink(0xffffff))
            sprite("lap",250,169,96,lap)
            digits("${v.getValue("lap")}/${v.getValue("laps")}",428,169,lap)
            lap.draw(342f)
            val gold=v.getValue("gold").toString()
            val cash=PageStrip(c,ink(0xffffff))
            digits(gold,850,169,cash)
            sprite("cash",919+27*gold.length,169,94,cash)
            cash.draw(898f)
        }
    }

    fun background(c:Canvas,art:Map<String,Bitmap>) = with(Slope(c,art)) {
        mountain()
        poly(navy,-340,887,1580,597,1580,606,-340,896)
        chair(300,926,0xff4657)
        chair(940,829,0xffc32a)
    }

    fun draw(c:Canvas,art:Map<String,Bitmap>,values:Map<String,Int>) = with(Slope(c,art)) {
        mountain()
        for (i in 0..3) {
            val x=206+276*i
            val y=454+values.getValue("pos"+i)*455/129
            val accent=if (i==0) 0xff4c42 else 0xffbf22
            for ((top,bottom) in listOf(252 to y-128,y+80 to 1080)) {
                bar(x-7,top,14,bottom-top,navy)
                bar(x-2,top,4,bottom-top,0xc0e9ff)
            }
            chair(x,y,accent)
            sprite("face"+values.getValue("id"+i),x,y-13,92)
            disc(x+83,y+78,54,navy)
            disc(x+83,y+78,47,0xffffee)
            sprite("ABCD"[values.getValue("rank"+i)].toString(),x+83,y+78,71)
        }
        counters(values)
    }
}
