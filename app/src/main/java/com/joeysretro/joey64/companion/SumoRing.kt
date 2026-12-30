package com.joeysretro.joey64.companion

import android.graphics.*

internal object SumoRing {
    fun title(c:Canvas,image:Bitmap) {
        c.drawBitmap(image,null,RectF(0f,0f,1240f,1080f),Paint(Paint.FILTER_BITMAP_FLAG))
    }

    // The original stores strain, which rises as the meter empties. A knockout
    // leaves the last values in memory even after the gauges disappear.
    fun meters(v:Map<String,Int>):Pair<Int,Int>? {
        fun remaining(key:String):Int? {
            val strain=Float.fromBits(v[key] ?: return null)
            if (strain !in 0f..40f || strain==40f) return null
            return ((40f-strain)*2.5f).toInt()
        }
        return (remaining("strainLeft") ?: return null) to (remaining("strainRight") ?: return null)
    }

    fun draw(c:Canvas,art:Map<String,Bitmap>,v:Map<String,Int>) {
        board(c,art,meters(v) ?: return)
    }

    fun board(c:Canvas,art:Map<String,Bitmap>,levels:Pair<Int,Int>,tints:Pair<Int,Int>?=null) {
        val p=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        fun tile(k:String,x:Int,y:Int,w:Int,h:Int) {
            c.drawBitmap(art.getValue(k),null,RectF(x.toFloat(),y.toFloat(),(x+w).toFloat(),(y+h).toFloat()),p)
        }
        c.drawColor(0xff141021.toInt())
        if (tints==null) {
            val labels=PageStrip(c,p)
            for (i in 0..2) labels.tile(art.getValue("legend$i"),i*228f,12f,304f,304f)
            labels.draw(620f)
        } else {
            c.drawCenteredImage(art.getValue("caption"),null,620f,48f,720f,240f,p)
            for (i in 0..7) tile("stand",i*160,744,160,160)
        }
        p.typeface=Typeface.DEFAULT_BOLD
        p.textSize=208f
        for (side in 0..1) {
            val x=56f+side*592
            val amount=if (side==0) levels.first else levels.second
            p.color=Color.WHITE
            c.drawCenteredText(amount.toString(),x+268f,516f,p)
            c.drawRect(x,582f,x+536,712f,p)
            p.color=0xff403e48.toInt()
            c.drawRect(x+8,590f,x+528,704f,p)
            val width=amount*5.2f
            val start=if (side==0) x+528-width else x+8
            if (tints==null) {
                p.color=Color.rgb((32+4*(100-amount)).coerceAtMost(232),(32+4*amount).coerceAtMost(232),32)
                c.drawRect(start,590f,start+width,704f,p)
            } else {
                val id=if (side==0) tints.first else tints.second
                c.drawBitmap(art.getValue("bar$id"),null,RectF(start,590f,start+width,704f),p)
            }
        }
        p.color=if (tints==null) 0xff366374.toInt() else 0xff312041.toInt()
        c.drawRect(0f,886f,1240f,1080f,p)
        val crowd=PageStrip(c,p)
        for (i in 0..5) crowd.tile(art.getValue("fan$i"),i*204f,778f,244f,292f)
        crowd.draw(620f)
    }
}
