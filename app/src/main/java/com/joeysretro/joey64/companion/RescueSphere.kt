package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader

internal object RescueSphere {
    private fun tunnel(c:Canvas) {
        c.drawColor(0xff08061b.toInt())
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        c.save()
        c.translate(620f,540f)
        for (i in 0..9) {
            val radius = 1260f-i*82f
            c.rotate(7f)
            val dark = if (i%2==0) 0xff180b39 else 0xff0e1538
            val light = if (i%2==0) 0xff482372 else 0xff234372
            p.shader = LinearGradient(-radius,0f,radius,radius,light.toInt(),dark.toInt(),Shader.TileMode.CLAMP)
            c.drawRoundRect(-radius,-radius,radius,radius,64f,64f,p)
            p.shader = null
            p.color = 0xff08061b.toInt()
            c.drawRoundRect(7f-radius,7f-radius,radius-7,radius-7,57f,57f,p)
        }
        c.restore()
    }

    fun title(c:Canvas,mark:Bitmap) {
        tunnel(c)
        c.drawCenteredImage(mark,null,620f,135.2f,1188f,809.6f,Paint(Paint.FILTER_BITMAP_FLAG))
    }

    fun draw(c:Canvas,art:Map<String,Bitmap>,values:Map<String,Int>) {
        val lives = values.getValue("displayed")
        if (lives != values.getValue("lives")) return
        tunnel(c)
        val p = Paint(Paint.FILTER_BITMAP_FLAG)
        c.drawCenteredImage(art.getValue("@padded/rescue"),null,620f,0f,1206f,1080f,p)
        // The opening in the slanted gold ring sits left of the lettering.
        for (i in 0..2) {
            val x = 370f+i*210f
            val alive = i<lives
            val piece = art.getValue(if (alive) "@padded/heart" else "@padded/skull")
            val y = if (alive) 634f else 620f
            c.drawBitmap(piece,null,RectF(x-119,y-112,x+119,y+(if (alive) 112f else 126f)),p)
        }
    }
}
