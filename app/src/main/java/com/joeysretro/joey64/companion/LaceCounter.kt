package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF

internal object LaceCounter {
    // The HUD issues a texture load every 48 bytes. The digits are stored in
    // descending order. Require the end of the strip before accepting a count.
    fun digits(row:Map<String,Int>):String? {
        val load = 0xfd100000.toInt()
        if (row["laceIcon"]!=load || row["iconTile"]!=0x020176f8 ||
            row["cross"]!=load || row["crossTile"]!=0x020180f8) return null
        val digits = StringBuilder()
        for (i in 0..2) {
            if (row["load$i"]!=load) return null
            val tile = row["tile$i"] ?: return null
            val offset = 0x0201e2f8-tile
            if (offset !in 0..9*512 || offset%512!=0) return null
            digits.append(offset/512)
            if (row["end$i"]==0xde000000.toInt() && row["return$i"]==0x02008cf0)
                return digits.toString()
            if (row["end$i"]!=0xe7000000.toInt()) return null
        }
        return null
    }

    private fun border(c:Canvas,art:Map<String,Bitmap>,top:Float,height:Float,paint:Paint) {
        for (i in -4..3) {
            val x=620f+i*310f
            c.drawBitmap(art.getValue("lace"),null,RectF(x,top,x+310,top+height),paint)
        }
    }

    fun title(c:Canvas,art:Map<String,Bitmap>,mark:Bitmap) {
        val paint=Paint(Paint.FILTER_BITMAP_FLAG)
        c.drawBitmap(art.getValue("sky"),null,RectF(-340f,0f,1580f,1080f),paint)
        val cloud=art.getValue("cloud")
        paint.alpha=38
        for (i in -4..3) {
            val x=620f+i*310f
            c.drawBitmap(cloud,Rect(0,24,64,64),RectF(x,104f,x+310,280f),paint)
        }
        paint.alpha=255
        border(c,art,976f,104f,paint)
        c.save()
        c.scale(1f,-1f)
        border(c,art,-104f,104f,paint)
        c.restore()
        c.drawCenteredImage(mark,null,620f,350f,mark.width*5.625f,mark.height*5.625f,paint)
    }

    fun backdrop(c:Canvas,art:Map<String,Bitmap>) {
        val paint=Paint(Paint.FILTER_BITMAP_FLAG)
        val portrait=art.getValue("portrait")
        if (c.clipBounds.width()>1240) {
            c.save()
            c.scale(-1f,1f,620f,0f)
            for (x in listOf(-1240f,1240f))
                c.drawBitmap(portrait,null,RectF(x,0f,x+1240,865f),paint)
            c.restore()
        }
        c.drawBitmap(portrait,null,RectF(0f,0f,1240f,865f),paint)
        border(c,art,1003f,77f,paint)
    }
}
