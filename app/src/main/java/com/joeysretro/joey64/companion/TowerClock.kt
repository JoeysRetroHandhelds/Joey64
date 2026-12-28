package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import kotlin.math.sqrt

/** Front view of the tower. The dial changes hourly, the outer ring every two minutes. */
internal object TowerClock {
    private val pattern=intArrayOf(2,0,1,1,0,1,1,0,1,1,0,2)
    // Twice the horizontal centre of visible ink in each 16-pixel cartridge glyph.
    private val centres=intArrayOf(10,6,9,10,10,10,9,9,9,9)

    fun draw(c:Canvas,art:Map<String,Bitmap>,values:Map<String,Int>,
             text:(String,Float,Float,Float,Int)->Unit) {
        val time=values.getValue("time")
        face(c,art,time,values.getValue("night")!=0,false)
        val minutes=time*1440/65536
        // Centre both labels in the space outside the 80-wide masks.
        val side=(620f-377f-40f)/2
        val clock=1240f-side
        fun digit(n:Int,x:Float,y:Float,h:Float) {
            text(n.toString(),x+(16-centres[n])*h/32f,y,h,0)
        }
        text("DAY",side+11f,364f,52f,-6)
        digit(values.getValue("day"),side,460f,114f)
        digit(minutes/600,clock-56,428f,44f)
        digit(minutes/60%10,clock-24,428f,44f)
        digit(minutes%60/10,clock+24,428f,44f)
        digit(minutes%10,clock+56,428f,44f)
        val pen=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        pen.color=-1
        c.drawCircle(clock,415f,3.5f,pen)
        c.drawCircle(clock,431f,3.5f,pen)
        pen.color=0xaa0a050f.toInt()
        val edges=c.clipBounds
        c.drawRect(edges.left.toFloat(),863f,edges.right.toFloat(),1080f,pen)
        for (x in Math.floorDiv(edges.left,78)*78 until edges.right step 78)
            c.drawBitmap(art.getValue("ring1"),null,RectF(x.toFloat(),855f,x+78f,874f),pen)
    }

    fun face(c:Canvas,art:Map<String,Bitmap>,time:Int,night:Boolean,title:Boolean) {
        val pen=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        fun tile(key:String,left:Float,top:Float,right:Float,bottom:Float) {
            c.drawBitmap(art.getValue(key),null,RectF(left,top,right,bottom),pen)
        }
        c.save()
        val edges=c.clipBounds
        for (y in 0 until 1080 step 160) for (x in Math.floorDiv(edges.left,160)*160 until edges.right step 160)
            tile("brick",x.toFloat(),y.toFloat(),x+160f,y+160f)
        c.drawColor(0xb3080721.toInt())
        c.translate(620f,if(title) 540f else 425f)
        val scale=(if (title) 500f else 320f)/2400f
        c.scale(scale,scale)
        pen.color=0xff1e1318.toInt()
        c.drawCircle(0f,0f,1900f,pen)
        pen.color=-1
        // The outer and inner rims are twelve-sided, with mirrored pairs of textures.
        c.save()
        c.rotate((time*720/65536%30)*12f)
        val transform=Matrix()
        val source=floatArrayOf(0f,0f,32f,0f,32f,16f,0f,16f)
        val cos30=sqrt(.75f)
        val target=floatArrayOf(0f,-2400f,1200f,-2400*cos30,945f,-1890*cos30,0f,-1890f)
        transform.setPolyToPoly(source,0,target,0,4)
        for (i in pattern.indices) {
            c.save()
            if (i==3 || i==5 || i==7 || i>=9) {
                c.rotate(30f)
                c.scale(-1f,1f)
            }
            c.drawBitmap(art.getValue("ring"+pattern[i]),transform,pen)
            c.restore()
            c.rotate(30f)
        }
        c.restore()
        c.save()
        c.rotate((time*24/65536%12)*30f)
        c.clipPath(Path().apply { addCircle(0f,0f,1800f,Path.Direction.CW) })
        repeat(2) {
            tile("lower",-1800f,-1800f,0f,0f)
            tile("upper",-1800f,0f,0f,1800f)
            c.scale(-1f,1f)
        }
        c.translate(0f,1112f)
        c.clipPath(Path().apply { addCircle(0f,0f,456f,Path.Direction.CW) })
        if (night) c.rotate(135f)
        repeat(2) {
            if (night) tile("moon",0f,-456f,456f,456f)
            else {
                tile("sun",0f,-456f,456f,0f)
                c.scale(1f,-1f)
                tile("sun",0f,-456f,456f,0f)
                c.scale(1f,-1f)
            }
            c.scale(-1f,1f)
        }
        c.restore()
        val hand=Path().apply {
            moveTo(0f,-2200f)
            lineTo(200f,-1800f)
            lineTo(0f,-1600f)
            lineTo(-200f,-1800f)
            close()
        }
        c.save()
        c.clipPath(hand)
        tile("hand",-200f,-2200f,200f,-1600f)
        c.restore()
        pen.style=Paint.Style.STROKE
        pen.color=0xff492321.toInt()
        pen.strokeWidth=24f
        c.drawPath(hand,pen)
        c.restore()
    }
}
