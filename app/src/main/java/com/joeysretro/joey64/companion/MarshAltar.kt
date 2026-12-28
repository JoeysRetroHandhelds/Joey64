package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF

internal object MarshAltar {
    fun title(c: Canvas,art: Map<String, Bitmap>,mark: Bitmap) {
        val p = Paint(Paint.FILTER_BITMAP_FLAG)
        val skin = art.getValue("@title/hide")
        val s = minOf(9.8f,(620f-c.clipBounds.left)/85f)
        // The wordmark includes the exact patch of hide at (52,13).
        val dst = RectF(620-160*s,540-37*s,620+160*s,540+203*s)
        c.save()
        c.scale(1f,-1f,620f,540f)
        c.drawBitmap(skin,null,dst,p)
        c.restore()
        c.drawBitmap(skin,android.graphics.Rect(0,37,320,240),RectF(dst.left,540f,dst.right,dst.bottom),p)
        val edge = c.clipBounds.right.toFloat()
        for (side in listOf(-1,1)) {
            val y = 540f+side*(24*s+14)
            p.color = 0xff100d12.toInt()
            c.drawRect(1240-edge,y-15,edge,y+15,p)
            p.color = 0xff655058.toInt()
            p.strokeWidth = 5f
            for (i in -40..40) {
                val x = 620f+i*29
                c.drawLine(x-7,y+12,x+7,y-12,p)
            }
        }
        c.drawBitmap(mark,null,RectF(620-108*s,540-24*s,620+108*s,540+24*s),p)
    }

    fun draw(c: Canvas,art: Map<String, Bitmap>,values: Map<String,Int>) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val half = maxOf(720f,620f-c.clipBounds.left)
        c.drawBitmap(art.getValue("hide"),null,RectF(620-half,540-half*.75f,620+half,540+half*.75f),p)
        fun plate(x: Float,y: Float,w: Float,h: Float,r: Float,color: Long) {
            p.color = color.toInt()
            c.drawRoundRect(x-w,y-h,x+w,y+h,r,r,p)
        }
        fun seam(x: Float,y: Float,w: Float,h: Float) {
            plate(x,y,w,h,53f,0xff09060a)
            plate(x,y,w-6,h-6,47f,0xff675148)
            plate(x,y,w-13,h-13,40f,0xff191215)
            for (edge in listOf(x-w+11,x+w-11)) for (i in -4..4) {
                val a = y+(h-50)*i/4
                p.color = 0xff917368.toInt()
                p.strokeWidth = 7f
                c.drawLine(edge-11,a+7,edge+11,a-7,p)
            }
        }
        p.isFilterBitmap = false
        fun word(text: String,x: Float,y: Float,h: Float) {
            val tiles = text.map { art[it.toString()] ?: return }
            val gap = h*.115f
            var left = x-(tiles.sumOf { (h*it.width/it.height).toDouble() }.toFloat()+gap*(tiles.size-1))/2
            for (a in tiles) {
                val w = h*a.width/a.height
                c.drawBitmap(a,null,RectF(left,y-h/2,left+w,y+h/2),p)
                left += w+gap
            }
        }
        val region = buildString {
            for (key in listOf("char60b05c","char60b060")) for (bit in 24 downTo 0 step 8) {
                append(((values.getValue(key) ushr bit) and 255).toChar())
            }
        }.take(5).uppercase()
        for (i in 0..1) {
            val x = 322f+i*596
            seam(x,238f,282f,186f)
            word(if (i==0) region else "TOTAL",x,158f,62f)
            plate(x,228f,212f,3f,1f,0xff3e8499)
            word(if (i==0) "${values.getValue("bayou")}/${values.getValue("available")}" else "${values.getValue("souls")}/120",x,312f,84f)
        }
        for ((i,key) in listOf("orange","black","red","yellow").withIndex()) {
            val x = 173f+i*298
            seam(x,763f,133f,247f)
            p.color = 0xff6b5650.toInt()
            c.drawCircle(x,690f,105f,p)
            p.color = 0xffa89280.toInt()
            c.drawCircle(x,690f,97f,p)
            c.drawBitmap(art.getValue(key),null,RectF(x-68,622f,x+68,758f),p)
            word(values.getValue(key).toString(),x,895f,78f)
        }
    }
}
