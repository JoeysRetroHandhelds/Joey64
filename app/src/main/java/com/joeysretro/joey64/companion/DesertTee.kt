package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF

@Suppress("UNUSED_PARAMETER")
internal object DesertTee {

    // A clear one-texel gutter lets bilinear filtering taper off at the edges.
    private val sprites=java.util.WeakHashMap<Bitmap,MutableMap<Int,Bitmap>>()
    private fun padded(src: Bitmap, y: Int=0, w: Int=src.width, h: Int=src.height): Bitmap =
        synchronized(sprites) {
            sprites.getOrPut(src) { mutableMapOf() }.getOrPut(y) {
                val pixels=IntArray((w+2)*(h+2))
                src.getPixels(pixels,w+3,w+2,0,y,w,h)
                Bitmap.createBitmap(pixels,w+2,h+2,Bitmap.Config.ARGB_8888)
            }
        }

    fun title(c: Canvas, art: Map<String, Bitmap>, mark: Bitmap) {
        val p=Paint(3)
        if(c.clipBounds.left > -90) {
            c.save()
            val fit=(620f-c.clipBounds.left)/620f
            c.scale(fit,fit,620f,540f)
            c.drawBitmap(mark,null,RectF(0f,75f,1240f,1005f),p)
            for(y in listOf(75f,1005f)) {
                c.save()
                c.scale(1f,-1.6f,0f,y)
                c.drawBitmap(mark,null,RectF(0f,75f,1240f,1005f),p)
                c.restore()
            }
            c.restore()
            return
        }
        c.drawBitmap(mark,null,RectF(-100f,0f,1340f,1080f),p)
        for(edge in listOf(-100f,1340f)) {
            c.save()
            c.scale(if(edge<0) -2.6f else -3.6f,1f,edge,0f)
            c.drawBitmap(mark,null,RectF(-100f,0f,1340f,1080f),p)
            c.restore()
        }
    }

    // Club order and the three distance glyphs recorded at the Quick Start tee.
    // The profile checks the tee position and aiming state before selecting a row.
    private val yards=intArrayOf(270,250,230,230,220,210,200,185,175,160,150,135,120,110,100)
    private fun digit(n:Int)=if(n==0) 122 else 112+n

    fun draw(c: Canvas, art: Map<String, Bitmap>, values: Map<String,Int>) {
        val p=Paint(3)
        fun tile(id:Int,x:Float,y:Float,w:Float,h:Float) {
            c.drawBitmap(art.getValue("tile"+id),null,RectF(x,y,x+w,y+h),p)
        }
        fun row(y:Float,s:Float,vararg ids:Int) {
            val parts=ids.map { padded(art.getValue("tile"+it)) }
            var x=620f-(parts.sumOf { it.width }-2)*s/2
            for(a in parts) {
                val h=a.height*s/2
                c.drawBitmap(a,null,RectF(x-s,y-h,x+(a.width-1)*s,y+h),p)
                x+=a.width*s
            }
        }
        p.color=0xffdcb46d.toInt()
        c.drawRect(-340f,0f,1580f,1080f,p)
        for(i in -4..3) {
            c.save()
            if(i%2!=0) c.scale(-1f,1f,742.5f+i*245,0f)
            tile(10,620f+i*245,482f,245f,245f)
            tile(1,620f+i*245,727f,245f,355f)
            c.restore()
        }
        tile(17,-295f,125f,440f,440f)
        tile(27,1080f,125f,440f,440f)
        tile(178,-18f,45f,280f,610f)
        tile(176,946f,28f,324f,648f)
        tile(59,-260f,507f,450f,250f)
        tile(45,1130f,500f,290f,290f)
        tile(45,57f,535f,235f,235f)
        tile(65,885f,400f,370f,370f)
        val club=values.getValue("club")
        val head=when(club) {
            0 -> 79
            1,2 -> 80
            in 3..11 -> 81
            else -> 82
        }
        c.drawCenteredImage(art.getValue("tile"+head),null,620f,161f,760f,578f,p)
        when(club) {
            0 -> row(86f,9f,134)
            1,2 -> row(86f,8f,digit(2*club+1),129)
            in 3..11 -> row(86f,9f,digit(club-2),132)
            else -> row(86f,8f,listOf(133,130,131)[club-12],129)
        }
        val n=yards[club]
        row(876f,12f,digit(n/100),digit(n/10%10),digit(n%10))
        row(1012f,4f,173)
    }
}
