package com.joeysretro.joey64.companion

import android.graphics.*

internal object RunnerPage {
    private fun space(c:Canvas,art:Map<String,Bitmap>,p:Paint,center:Float) {
        p.color=0xff000000.toInt()
        c.drawRect(-340f,0f,1580f,1080f,p)
        for(i in 0..269) {
            val x=(i*613%1920)-340f
            val y=(i*937+i*i*91)%1080f
            val radius=when {
                i%11==0 -> 28f
                i%3==0 -> 16f
                else -> 9f
            }
            if(x in -10f..1250f && kotlin.math.abs(y-center)<172f+radius) continue
            if(center==250f && x in 40f..1200f && y in 500f..970f) p.alpha=88
            c.drawBitmap(art.getValue("star"),null,RectF(x-radius,y-radius,x+radius,y+radius),p)
            p.alpha=255
        }
    }
    private fun logo(c:Canvas,mark:Bitmap,y:Float,p:Paint) {
        c.save()
        c.translate(620f,y)
        c.scale(1f,-1f)
        c.drawBitmap(mark,null,RectF(-600f,-160f,600f,160f),p)
        c.restore()
    }
    fun title(c:Canvas,art:Map<String,Bitmap>,mark:Bitmap) {
        val p=Paint(Paint.FILTER_BITMAP_FLAG)
        space(c,art,p,540f)
        logo(c,mark,540f,p)
    }
    // The raw HUD tile is already in TMEM order. Odd rows swap pairs.
    private var cached:Pair<Bitmap,Bitmap>?=null
    private fun coin(src:Bitmap):Bitmap {
        cached?.let { if(it.first===src) return it.second }
        val pixels=IntArray(24*23)
        src.getPixels(pixels,0,24,0,0,24,23)
        for(y in 1..21 step 2) for(x in 0..23 step 4) for(i in 0..1) {
            val a=y*24+x+i
            val v=pixels[a]
            pixels[a]=pixels[a+2]
            pixels[a+2]=v
        }
        val tile=Bitmap.createBitmap(pixels,24,23,Bitmap.Config.ARGB_8888)
        cached=src to tile
        return tile
    }
    fun draw(c:Canvas,art:Map<String,Bitmap>,values:Map<String,Int>) {
        val p=Paint(Paint.FILTER_BITMAP_FLAG)
        space(c,art,p,250f)
        logo(c,art.getValue("logo"),250f,p)
        val count=values.getValue("gold").toString()
        val width=if(count.length>1) 320f else 393f
        var x=620f-(480+width*count.length)/2
        c.drawBitmap(coin(art.getValue("coin")),null,RectF(x,505f,x+460,965f),p)
        x+=480
        for(ch in count) {
            c.drawBitmap(art.getValue(ch.toString()),null,RectF(x,735-width/2,x+width,735+width/2),p)
            x+=width
        }
    }
}