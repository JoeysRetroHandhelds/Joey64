package com.joeysretro.joey64.companion

import android.graphics.*

internal object StockTrack {
    private class Panel(val c:Canvas) {
        val p=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        fun box(x:Int,y:Int,w:Int,h:Int,rgb:Int) {
            p.color=Color.BLACK or rgb
            c.drawRect(x.toFloat(),y.toFloat(),(x+w).toFloat(),(y+h).toFloat(),p)
        }
        init {
            box(-400,0,2040,1080,0x121936)
            c.save()
            c.translate(620f,540f)
            c.rotate(-13f)
            for(i in -15..14)for(j in -10..9) {
                box(i*80,j*80,81,81,if((i+j)%2==0)0x202a46 else 0x141c31)
            }
            for(y in listOf(-486,428)) {
                box(-1200,y,2400,58,0x0d1020)
                box(-1200,y+4,2400,50,0xc59224)
                box(-1200,y+10,2400,6,0xffed92)
                box(-1200,y+42,2400,12,0x735017)
            }
            c.restore()
        }
        fun board(top:Int,height:Int) {
            box(30,top-14,1180,height+28,0x080b16)
            box(34,top-10,1172,height+20,0x9ca5bd)
            box(38,top-6,1164,height+12,0x384367)
            box(42,top-2,1156,height+4,0x080d20)
        }
    }

    fun title(c:Canvas,image:Bitmap)=with(Panel(c)) {
        board(202,676)
        c.drawBitmap(image,null,RectF(44f,201.6f,1196f,878.4f),p)
    }

    fun draw(c:Canvas,art:Map<String,Bitmap>,values:Map<String,Int>)=with(Panel(c)) {
        board(76,928)
        val track=art.getValue("@padded/track")
        val left=PageInk.start(track,620f,820f)
        c.drawBitmap(track,null,RectF(left,85f,left+820f,547f),p)
        box(44,563,1152,6,0xb28423)
        box(44,569,1152,3,0xffe49b)
        val font=art.getValue("@padded/font")
        // The race HUD stores three rows of italic type. Each source
        // rectangle includes the transparent gutter around that glyph.
        fun stamp(x:Int,y:Int,u:Int,v:Int,w:Int,scale:Int) {
            val src=Rect(u,v,u+w,v+12)
            val width=w*scale.toFloat()
            val start=PageInk.start(font,x.toFloat(),width,src)
            val dy=6f*scale
            repeat(2){c.drawBitmap(font,src,RectF(start,y-dy,start+width,y+dy),p)}
        }
        val label=PageStrip(c,p)
        fun letter(x:Float,u:Int,v:Int,w:Int) {
            val src=Rect(u,v,u+w,v+12)
            repeat(2){label.tile(font,x,228f,16f*w,192f,src)}
        }
        letter(0f,108,34,9)
        letter(139f,164,18,13)
        letter(342f,164,34,10)
        label.draw(620f)
        fun number(x:Int,n:Int) {
            when(n) {
                0 -> stamp(x,780,156,2,10,30)
                1 -> stamp(x,780,171,2,6,30)
                2 -> stamp(x,780,180,2,11,30)
                else -> stamp(x,780,(n-3)*12,18,10,30)
            }
        }
        number(380,values.getValue("lap"))
        c.save()
        c.translate(620f,780f)
        c.rotate(20f)
        box(-10,-132,20,264,0xf5bf46)
        c.restore()
        number(860,values.getValue("total"))
    }
}
