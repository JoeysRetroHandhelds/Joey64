package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF

internal object AdiaDock {
    private fun hide(c: Canvas, p: Paint) {
        val clip = c.clipBounds
        p.color = 0xff100f0c.toInt()
        c.drawRect(clip.left.toFloat(),0f,clip.right.toFloat(),1080f,p)
        for (j in -1..17) for (i in -6..21) {
            val x = i*80f + (j and 1)*40f
            val y = j*66f
            val shade = (i*i + 3*j*j + i*j)%5 * 0x020202
            p.color = 0xff414438.toInt()+shade
            c.drawRoundRect(x,y,x+76,y+80,35f,35f,p)
            p.color = 0xff222722.toInt()+shade
            c.drawRoundRect(x+2,y+6,x+76,y+84,35f,35f,p)
        }
    }

    fun title(c: Canvas, art: Map<String, Bitmap>, mark: Bitmap) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        hide(c,p)
        val w = minOf(620f-c.clipBounds.left,540f*mark.width/mark.height)
        val h = w*mark.height/mark.width
        p.color = 0xff100d09.toInt()
        c.drawRect(612f-w,532f-h,628f+w,548f+h,p)
        c.drawBitmap(mark,null,RectF(620f-w,540f-h,620f+w,540f+h),p)
    }

    fun draw(c: Canvas, art: Map<String, Bitmap>, values: Map<String, Int>) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        hide(c,p)
        fun line(x: Float,y: Float,u: Float,v: Float,width: Float,color: Long) {
            p.color = color.toInt()
            p.strokeWidth = width
            c.drawLine(x,y,u,v,p)
        }
        // Carved timbers bound to the two uprights.
        for (x in floatArrayOf(145f,1095f)) {
            line(x,8f,x,1072f,102f,0xff21140e)
            line(x,13f,x,1067f,86f,0xff653e24)
            line(x-22,13f,x-22,1067f,19f,0xff8a5d33)
        }
        for (i in 0..2) {
            val y = 210f+i*330
            line(42f,y+10,1198f,y+10,302f,0xff160e09)
            line(44f,y,1196f,y,290f,0xffa86c37)
            line(44f,y+5,1196f,y+5,277f,0xff58341d)
            for (j in 0..23) {
                val x = 48f + (i*217+j*313)%827
                val v = y-128+j*11
                line(x,v,x+130+(j*43)%172,v+3,4f,0xff693f23)
            }
            for (x in floatArrayOf(145f,1095f)) for (j in -2..2) {
                val a = x+j*17
                line(a-18,y-153,a+18,y+153,19f,0xff342111)
                line(a-18,y-153,a+18,y+153,14f,0xffbe9656)
                line(a-21,y-153,a+15,y+153,4f,0xffebc57a)
            }
        }
        p.isFilterBitmap = false
        fun row(keys: List<String>,cx: Float,y: Float,scale: Float) {
            val tiles = keys.map { art.getValue(it) }
            var x = cx-(tiles.sumOf { it.width } + tiles.size-1)*scale/2
            for (a in tiles) {
                val h = a.height*scale/2
                c.drawBitmap(a,null,RectF(x,y-h,x+a.width*scale,y+h),p)
                x += (a.width+1)*scale
            }
        }
        row(listOf("face"),431f,210f,8f)
        row(listOf("health"),431f,540f,9f)
        row("PISTOL".map { it.toString() },431f,811f,2.6f)
        row("BULLETS".map { it.toString() },431f,918f,2.6f)
        for ((i,key) in listOf("lives","hp","bullets").withIndex()) {
            row(values.getValue(key).toString().map { it.toString() },824f,210f+i*330,9.5f)
        }
    }
}
