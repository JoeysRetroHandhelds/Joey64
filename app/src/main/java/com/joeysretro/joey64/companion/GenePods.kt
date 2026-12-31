package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF

internal object GenePods {
    // Two IA8 layers. The foreground starts 16 pixels below the halo.
    fun compose(mark: Bitmap): Bitmap {
        require(mark.width==272 && mark.height==160)
        val result = IntArray(272*96)
        for (y in 0 until 96) for (x in 0 until 272) {
            val back = if (x<256) mark.getPixel(x,y) and 255 else 0
            val face = if (y in 16..79) mark.getPixel(x,y+80) and 255 else 0
            val front = (face and 15)*17
            val glow = (back and 15)*(255-front)/15
            val alpha = front+glow
            if (alpha==0) continue
            fun mix(lo: Int, hi: Int, under: Int): Int {
                val color = lo+(hi-lo)*(face shr 4)/15
                return (color*front+under*glow)/alpha
            }
            result[y*272+x] = (alpha shl 24) or (mix(32,217,0) shl 16) or
                (mix(112,235,122*(back shr 4)/15) shl 8) or 255
        }
        return Bitmap.createBitmap(result,272,96,Bitmap.Config.ARGB_8888)
    }

    private fun chamber(c: Canvas,p: Paint) {
        val left = c.clipBounds.left.toFloat()
        val right = c.clipBounds.right.toFloat()
        p.color = 0xff090a0c.toInt()
        c.drawRect(left,0f,right,1080f,p)
        for (j in 0..32) {
            val f = j/32f
            val w = 1240f-1224f*f
            val h = w*.65f
            p.color = if (j%2==0) 0xff292527.toInt() else 0xff151417.toInt()
            c.drawRoundRect(620-w,540-h,620+w,540+h,w*.52f,w*.52f,p)
        }
        for (x in listOf(600f,640f)) {
            p.color = 0xff400408.toInt()
            c.drawRect(x-16,0f,x+16,1080f,p)
            p.color = 0xff940914.toInt()
            c.drawRect(x-5,0f,x+6,1080f,p)
        }
    }

    fun title(c: Canvas, art: Map<String, Bitmap>, mark: Bitmap) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        chamber(c,p)
        val w = minOf(800f,564f-c.clipBounds.left*.72f)
        val h = w*mark.height/mark.width
        c.drawCenteredImage(mark,null,620f,540f-h,2*w,2*h,p)
    }

    fun draw(c: Canvas,art: Map<String,Bitmap>,values: Map<String,Int>) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        chamber(c,p)
        p.isFilterBitmap = false
        fun tile(key: String,x: Float,y: Float,scale: Float,row: PageStrip?=null) {
            val a = art.getValue(key)
            val w = a.width*scale/2
            val h = a.height*scale/2
            if (row==null) c.drawCenteredImage(a,null,x,y-h,2*w,2*h,p)
            else row.tile(a,x-w,y-h,2*w,2*h)
        }
        for (i in 0..1) {
            val x = 300f+640*i
            val light = if (i==0) 0xff47a6ff.toInt() else 0xffff6547.toInt()
            p.color = 0xff7c8088.toInt()
            c.drawRoundRect(x-264,30f,x+264,1050f,254f,254f,p)
            p.color = 0xff000000.toInt()
            c.drawRoundRect(x-254,40f,x+254,1040f,245f,245f,p)
            p.color = light
            c.drawCircle(x,165f,106f,p)
            p.color = 0xff020509.toInt()
            c.drawCircle(x,165f,100f,p)
            tile("orb$i",x,165f,6f)
            tile("ring",x,165f,6f)
            for ((j,key) in listOf("life","charge","energy").withIndex()) {
                val y = 330f+222*j
                val v = values.getValue("$key$i")
                val cap = values.getValue("$key${i}Max")
                tile(listOf("hp","power","stamina")[j],x,y,10f)
                val s = v.toString()
                val row=PageStrip(c,p)
                s.forEachIndexed { n,ch -> tile(ch.toString(),100f*n,y+91,12f,row) }
                row.draw(x)
                for (k in 0..19) {
                    val l = x-179+18*k
                    p.color = 0xff323844.toInt()
                    c.drawRect(l,y+150,l+16,y+172,p)
                    val fraction = (20f*v/cap-k).coerceIn(0f,1f)
                    p.color = light
                    if (fraction>0f) c.drawRect(l,y+150,l+16*fraction,y+172,p)
                }
            }
        }
    }
}
