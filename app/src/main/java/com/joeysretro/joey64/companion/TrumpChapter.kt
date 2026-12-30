package com.joeysretro.joey64.companion

import android.graphics.*

internal object TrumpChapter {
    fun title(c:Canvas,image:Bitmap) {
        val p=Paint(Paint.FILTER_BITMAP_FLAG)
        c.drawColor(0xff84bdff.toInt())
        fun plant(src:Rect,x:Float,y:Float,size:Float) {
            c.save()
            c.translate(x,y+size)
            c.scale(1f,-1f)
            c.drawBitmap(image,src,RectF(0f,0f,size,size),p)
            c.restore()
        }
        val cloud=Rect(192,168,288,248)
        plant(cloud,12f,28f,230f)
        plant(cloud,912f,64f,200f)
        plant(Rect(128,168,192,232),1050f,4f,174f)
        val bush=Rect(0,168,128,296)
        for (i in 0..4) plant(bush,i*290f-188,if (i==0 || i==4) 600f else 788f,510f)
        c.drawCenteredImage(image,Rect(0,0,304,168),620f,169f,1216f,672f,p)
    }

    // The table numbers seats counterclockwise from the bottom right in its own coordinates.
    val seats = listOf(2,1,3,0)

    fun draw(c:Canvas,art:Map<String,Bitmap>,v:Map<String,Int>) {
        val p=Paint(Paint.FILTER_BITMAP_FLAG)
        fun item(key:String,x:Int,y:Int,w:Int,h:Int,flip:Boolean=false) {
            c.save()
            c.translate(x.toFloat(),if (flip) (y+h).toFloat() else y.toFloat())
            if (flip) c.scale(1f,-1f)
            c.drawBitmap(art.getValue(key),null,RectF(0f,0f,w.toFloat(),h.toFloat()),p)
            c.restore()
        }
        c.drawColor(0xff144e40.toInt())
        for (i in 0..4) item(if (i%2==0) "tree13" else "tree1",i*288-110,-56,310,310,true)
        item("tree3",20,46,220,220,true)
        item("tree3",1000,46,220,220,true)
        item("panel",166,40,908,228)
        for ((key,x) in listOf("remaining" to 336f,"time" to 904f)) {
            val label=art.getValue(key)
            c.drawCenteredImage(label,null,x,94f,PageInk.widthForInk(label,224f),104f,p)
        }
        val seconds=v.getValue("remainingTime")
        val clock=PageStrip(c,p)
        clock.tile(art.getValue("digit${seconds/10}"),0f,52f,196f,196f)
        clock.tile(art.getValue("digit${seconds%10}"),160f,52f,196f,196f)
        clock.draw(620f)
        for ((i,seat) in seats.withIndex()) {
            val x=24+i%2*608
            val y=300+i/2*388
            p.color=if (seat==v["activeSeat"]) 0xffffcd35.toInt() else 0xff21866a.toInt()
            c.drawRect(x.toFloat(),y.toFloat(),x+584f,y+362f,p)
            p.color=0xff142c42.toInt()
            c.drawRect(x+14f,y+14f,x+570f,y+348f,p)
            item("face$seat",x+30,y+58,246,246,true)
            val points=v.getValue("points$seat")
            val score=PageStrip(c,p)
            if (points>=10) score.tile(art.getValue("digit${points/10}"),-96f,y+96f,132f,164f)
            score.tile(art.getValue("digit${points%10}"),0f,y+96f,132f,164f)
            score.tile(art.getValue("point"),102f,y+146f,100f,104f)
            score.draw(x+(276+570)/2f)
        }
    }
}
