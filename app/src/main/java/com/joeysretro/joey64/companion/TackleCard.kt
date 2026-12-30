package com.joeysretro.joey64.companion

import android.graphics.*

internal object TackleCard {
    fun title(c:Canvas,image:Bitmap) {
        c.drawBitmap(image,null,RectF(0f,0f,1240f,1080f),Paint(Paint.FILTER_BITMAP_FLAG))
    }

    fun compose(logo:Bitmap,art:Map<String,Bitmap>):Bitmap {
        val result=Bitmap.createBitmap(620,540,Bitmap.Config.ARGB_8888)
        val c=Canvas(result)
        val p=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        for(y in 0..3) for(x in 0..4) {
            c.drawBitmap(art.getValue("water"),null,RectF(x*144f,y*144f,x*144f+144,y*144f+144),p)
        }
        p.color=0x99004370.toInt()
        c.drawRect(0f,0f,620f,540f,p)
        for(i in 0..6) {
            val x=if(i<3) 120f+190*i else 85f+150*(i-3)
            val y=if(i<3) 80f else 460f
            p.color=0x99dbffff.toInt()
            c.drawCircle(x,y,69f,p)
            p.color=0xcc006995.toInt()
            c.drawCircle(x,y,66f,p)
            p.color=0xffffffff.toInt()
            c.save()
            c.translate(x,y)
            c.scale(1f,-1f)
            c.drawBitmap(art.getValue("bubble$i"),null,RectF(-64f,-64f,64f,64f),p)
            c.restore()
            c.drawCircle(x-41,y-41,6f,p)
        }
        c.drawBitmap(logo,Rect(0,47,320,162),RectF(0f,159f,620f,381f),p)
        return result
    }

    // The last visible tile reaches the end of the card once it has slid into view.
    fun card(lastTile:Int)=when (lastTile) {
        0xd800 -> 1
        0x2900 -> 2
        0x7a00 -> 3
        0xcb00 -> 4
        else -> error("Incomplete tackle card")
    }

    fun draw(c:Canvas,art:Map<String,Bitmap>,v:Map<String,Int>) {
        val id=card(v.getValue("lastTile"))
        val p=Paint()
        for (y in 0..3) for (x in 0..3) {
            val tile=art.getValue("card${id}_${y*4+x}")
            val left=x*64
            val top=y*32
            c.drawBitmap(tile,null,RectF(left*6.2f,top*10.8f,
                (left+tile.width)*6.2f,(top+tile.height)*10.8f),p)
        }
    }
}
