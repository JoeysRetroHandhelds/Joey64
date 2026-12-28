package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF

internal object VertRamp {
    private class Park(val c:Canvas) {
        val p=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        fun box(l:Int,t:Int,r:Int,b:Int,color:Long) {
            p.color=color.toInt()
            c.drawRect(l.toFloat(),t.toFloat(),r.toFloat(),b.toFloat(),p)
        }
        fun ramp(deck:Int,inset:Int,flat:Int,color:Long) {
            p.color=color.toInt()
            val edge=c.clipBounds
            c.drawPath(Path().apply {
                moveTo(edge.left.toFloat(),deck.toFloat())
                lineTo(inset.toFloat(),deck.toFloat())
                val curve=if(deck>600) 395f else 238f
                quadTo(inset.toFloat(),flat.toFloat(),curve,flat.toFloat())
                lineTo(1240f-curve,flat.toFloat())
                quadTo(1240f-inset,flat.toFloat(),1240f-inset,deck.toFloat())
                lineTo(edge.right.toFloat(),deck.toFloat())
                lineTo(edge.right.toFloat(),1080f)
                lineTo(edge.left.toFloat(),1080f)
                close()
            },p)
        }
        fun pipe(deck:Int,inset:Int,flat:Int) {
            ramp(deck,inset,flat,0xffedba73)
            ramp(deck+14,inset-14,flat+15,0xff975126)
            ramp(deck+25,inset-21,flat+25,0xffb97039)
            ramp(deck+48,inset-43,flat+47,0xff713c24)
            for(x in listOf(inset,1240-inset)) {
                p.color=0xff454754.toInt()
                c.drawCircle(x.toFloat(),deck.toFloat(),14f,p)
                p.color=0xffcdced3.toInt()
                c.drawCircle(x.toFloat(),deck-3f,9f,p)
            }
        }
    }

    fun title(c:Canvas,mark:Bitmap) = with(Park(c)) {
        c.drawColor(0xff000000.toInt())
        // The opening's 512-wide scanlines fill 304 displayed pixels.
        c.drawBitmap(mark,null,RectF(12f,205f,1228f,585f),p)
        // Fade only the ends of the horizontal streaks into the black backdrop.
        for(i in 0 until 82) {
            val shade=((82-i)*255L/82) shl 24
            box(12+i,205,13+i,585,shade)
            box(1227-i,205,1228-i,585,shade)
        }
        pipe(642,248,963)
    }

    fun draw(c:Canvas) = with(Park(c)) {
        c.drawColor(0xff131927.toInt())
        val edge=c.clipBounds
        for(x in -1400..2600 step 100) box(x,0,x+3,1080,0xff202b3c)
        box(edge.left,153,edge.right,384,0xff090d18)
        box(edge.left,150,edge.right,155,0xff708099)
        box(edge.left,382,edge.right,387,0xff708099)
        box(618,184,622,354,0xff708099)
        box(189,402,1051,982,0xff151a23)
        for(y in 402..834 step 144) box(189,y,1051,y+4,0xff37455a)
        pipe(415,104,1002)
    }
}
