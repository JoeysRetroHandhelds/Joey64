package com.joeysretro.joey64.companion

import android.graphics.*
import kotlin.math.*

internal object CircusOrbit {
    private fun space(c: Canvas, y: Float): Paint {
        val p = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        p.shader = RadialGradient(620f,y,910f,intArrayOf(0xff473287.toInt(),0xff182664.toInt(),0xff03051e.toInt()),floatArrayOf(0f,.52f,1f),Shader.TileMode.CLAMP)
        c.drawRect(-342f,0f,1582f,1080f,p)
        p.shader=null
        var seed=37291
        repeat(325) { i ->
            seed=seed*1664525+1013904223
            val x=(seed ushr 16)%1920-340f
            val sy=(seed and 65535)%1080f
            p.color=if (i%5==0) 0xddffe1ab.toInt() else 0x998acaff.toInt()
            c.drawCircle(x,sy,1f+i%4*.68f,p)
        }
        p.color=Color.WHITE
        return p
    }

    fun title(c: Canvas, mark: Bitmap) {
        val p = space(c,540f)
        c.save()
        c.clipPath(Path().apply { addCircle(620f,540f,459f,Path.Direction.CW) })
        // The four texture pieces meet slightly left of the sheet's midpoint.
        c.drawBitmap(mark,null,RectF(156f,12f,1132f,1036f),p)
        c.restore()
        p.shader=RadialGradient(620f,540f,460f,intArrayOf(0x00000000,0x00000000,0x9a5b0010.toInt()),floatArrayOf(0f,.66f,1f),Shader.TileMode.CLAMP)
        c.drawCircle(620f,540f,460f,p)
    }

    fun draw(c: Canvas, art: Map<String,Bitmap>, values: Map<String,Int>) {
        val p=space(c,586f)
        val shots=values.getValue("shots")
        fun sprite(key: String, x: Float, y: Float, h: Float, row: PageStrip?=null) {
            val im=art.getValue("@padded/"+key)
            val w=h*im.width/im.height
            if (row==null) c.drawCenteredImage(im,null,x,y-h/2,w,h,p)
            else row.tile(im,x-w/2,y-h/2,w,h)
        }
        sprite("word",620f,136f,208f)
        p.color=0xff0d1047.toInt()
        c.drawCircle(620f,631f,362f,p)
        p.style=Paint.Style.STROKE
        p.strokeWidth=20f
        p.color=0xff070f33.toInt()
        c.drawCircle(620f,631f,334f,p)
        p.style=Paint.Style.FILL
        // Each light corresponds to one available shot, starting at twelve o'clock.
        val capacity=values.getValue("limit")
        repeat(capacity) { i ->
            val angle=2*PI*i/capacity-PI/2
            p.color=if (i<shots) 0xff70eaff.toInt() else 0xff354a91.toInt()
            c.drawCircle(620f+334f*cos(angle).toFloat(),631f+334f*sin(angle).toFloat(),13f,p)
        }
        p.color=Color.WHITE
        sprite("star",620f,510f,339f)
        val digits=shots.toString()
        val row=PageStrip(c,p)
        for ((i,ch) in digits.withIndex()) {
            sprite(ch.toString(),i*165f,796f,195f,row)
        }
        row.draw(620f)
    }
}
