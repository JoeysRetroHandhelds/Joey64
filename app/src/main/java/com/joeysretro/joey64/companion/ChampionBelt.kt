package com.joeysretro.joey64.companion

import android.graphics.*
import kotlin.math.cos
import kotlin.math.sin

/** Match clock on the central plate. Read the HUD's own four digits, including minute carry. */
internal object ChampionBelt {
    fun title(c:Canvas,mark:Bitmap) = paint(c,emptyMap(),emptyMap(),mark)
    fun draw(c:Canvas,art:Map<String,Bitmap>,v:Map<String,Int>) = paint(c,art,v,null)

    private fun paint(c:Canvas,art:Map<String,Bitmap>,v:Map<String,Int>,mark:Bitmap?) {
        val p=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        fun color(rgb:Int) { p.color=rgb or 0xff000000.toInt() }
        fun box(x:Float,y:Float,w:Float,h:Float,r:Float,rgb:Int) {
            color(rgb)
            c.drawRoundRect(x-w/2,y-h/2,x+w/2,y+h/2,r,r,p)
        }
        fun disc(x:Float,y:Float,r:Float,rgb:Int) {
            color(rgb)
            c.drawCircle(x,y,r,p)
        }
        fun stud(x:Float,y:Float) {
            disc(x,y,12f,0x613907)
            disc(x,y-2,10f,0xe6aa34)
            disc(x-2,y-5,5f,0xfff8bc)
        }
        // Only palette index zero contains white lettering. Leave the HUD plate behind.
        fun lettering(src:Bitmap,first:Int,last:Int,top:Int,end:Int,x:Float,y:Float,k:Float) {
            color(0xffe38d)
            val l=x-(last-first)*k/2
            val t=y-(end-top)*k/2
            for(j in top until end) for(i in first until last) {
                if(src.getPixel(i,j)!=Color.WHITE) continue
                val a=l+(i-first)*k
                val b=t+(j-top)*k
                c.drawRect(a,b,a+k,b+k,p)
            }
        }
        val span=c.clipBounds.width().toFloat()+8
        c.drawColor(0xff05180e.toInt())
        for(sign in listOf(-1,1)) {
            for(i in -12..12) {
                val x=620f+80*i
                val y=540f+sign*(408+14*(i and 1))
                box(x,y,60f,6f,3f,0x115630)
                box(x,y+sign*22,38f,4f,2f,0x0e3825)
            }
        }
        box(620f,540f,span,654f,0f,0x000805)
        box(620f,540f,span,628f,0f,0x383533)
        box(620f,540f,span,618f,0f,0x171617)
        for(i in -25..25) for(y in listOf(254f,826f)) box(620f+i*40,y,24f,5f,2f,0x88602e)
        if (mark!=null) {
            box(620f,548f,1192f,692f,126f,0x78480e)
            box(620f,540f,1180f,680f,120f,0xffdc72)
            box(620f,540f,1144f,644f,106f,0xa76c1a)
            box(620f,540f,1120f,620f,94f,0)
            for (i in -5..5) for (y in listOf(272f,808f)) stud(620f+i*96,y)
            val half=526f*mark.height/mark.width
            c.drawBitmap(mark,null,RectF(94f,540-half,1146f,540+half),p)
            return
        }
        for(side in listOf(-1,1)) {
            val x=620f+side*482
            val a=side<0
            val power=v.getValue(if(a) "left" else "right")
            box(x,540f,218f,514f,60f,0x78480e)
            box(x,536f,210f,502f,56f,0xffdc72)
            box(x,536f,188f,480f,48f,0xa76c1a)
            box(x,536f,174f,466f,44f,if(a) 0x0a2844 else 0x471527)
            if(a) lettering(art.getValue("blue"),10,13,3,14,x,390f,9f)
            else lettering(art.getValue("red"),80,86,2,14,x,390f,9f)
            box(x,491f,136f,6f,2f,0xc78b23)
            RingLights.digits(c,art,p,power.toString(),x,567f,3.7f)
            box(x,662f,154f,46f,3f,0x090708)
            if(power>0) {
                val w=1.44f*power
                box(x+side*(72-w/2),662f,w,34f,0f,if(a) 0x61cfff else 0xff5952)
            }
            stud(x,730f)
        }
        disc(620f,552f,364f,0x010403)
        disc(620f,540f,362f,0x77420b)
        disc(620f,535f,356f,0xffdc73)
        disc(620f,540f,342f,0xbb7215)
        for(i in 0 until 40) {
            val angle=i*Math.PI/20
            stud(620f+322*cos(angle).toFloat(),540f+322*sin(angle).toFloat())
        }
        disc(620f,540f,302f,0xffe48a)
        disc(620f,540f,289f,0)
        val logo=art.getValue("logo")
        val half=206f*logo.height/logo.width
        p.color=Color.WHITE
        c.drawBitmap(logo,null,RectF(414f,431f-half,826f,431f+half),p)
        box(620f,541f,434f,4f,2f,0xad822d)
        val clock="${v.getValue("m10")}${v.getValue("m1")}:${v.getValue("s10")}${v.getValue("s1")}"
        RingLights.digits(c,art,p,clock,620f,621f,7.1f)
        lettering(art.getValue("blue"),57,89,1,6,620f,738f,7f)
    }
}
