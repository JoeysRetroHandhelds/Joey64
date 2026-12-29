package com.joeysretro.joey64.companion

import android.graphics.*
import kotlin.math.atan2

internal object ParcelRoute {
    fun title(c:Canvas,image:Bitmap) {
        c.drawColor(0xff162d16.toInt())
        c.drawBitmap(image,null,RectF(0f,75f,1240f,1005f),Paint(Paint.FILTER_BITMAP_FLAG))
    }

    fun draw(c:Canvas,art:Map<String,Bitmap>,v:Map<String,Int>) {
        val p=Paint(Paint.FILTER_BITMAP_FLAG)
        for (i in 0..3) for (j in 0..3) {
            val x=i*310f
            val y=j*310f
            c.drawBitmap(art.getValue("water"),null,RectF(x,y,x+310f,y+310f),p)
        }
        c.drawBitmap(art.getValue("parcel"),null,RectF(398f,318f,842f,762f),p)
        // The HUD transform is in Y-up coordinates. Keep its bearing as the
        // camera turns, with the red tip facing inwards towards the parcel.
        val x=Float.fromBits(v.getValue("arrowX"))
        val y=Float.fromBits(v.getValue("arrowY"))
        c.save()
        c.translate(620f,540f)
        c.rotate(Math.toDegrees(atan2(x,y).toDouble()).toFloat())
        val marker=art.getValue("chevron")
        c.drawBitmap(marker,Rect(9,0,23,19),RectF(-49f,-511f,49f,-426f),p)
        // Crop the yellow V along its diagonal, leaving the white backing off.
        for (i in 0..15) {
            val half=8f*(16-i)
            val top=-426f+7*i
            c.drawBitmap(marker,Rect(i,24+i,32-i,25+i),RectF(-half,top,half,top+7f),p)
        }
        c.restore()
    }
}
