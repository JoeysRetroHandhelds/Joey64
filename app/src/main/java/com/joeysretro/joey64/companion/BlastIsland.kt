package com.joeysretro.joey64.companion

import android.graphics.*

internal object BlastIsland {
    fun title(c: Canvas, mark: Bitmap) {
        val p = Paint(Paint.FILTER_BITMAP_FLAG)
        p.shader = RadialGradient(620f,540f,770f,intArrayOf(0xff03103a.toInt(),0xff010414.toInt(),Color.BLACK),floatArrayOf(0f,.64f,1f),Shader.TileMode.CLAMP)
        c.drawRect(-342f,0f,1582f,1080f,p)
        p.shader = null
        val h = 570f*mark.height/mark.width
        c.drawBitmap(mark,null,RectF(50f,540f-h,1190f,540f+h),p)
    }

    fun draw(c: Canvas, art: Map<String,Bitmap>, values: Map<String,Int>) {
        val p = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        p.shader = LinearGradient(0f,0f,0f,1080f,0xff58b6fa.toInt(),0xff003796.toInt(),Shader.TileMode.CLAMP)
        c.drawRect(-342f,0f,1582f,1080f,p)
        p.shader = null
        for (i in 0..125) {
            val x = ((i*401)%2000)-370f
            val y = ((i*89)%1080).toFloat()
            p.color = if (i%3==0) 0x1433fbff else 0x10001b76
            c.drawOval(RectF(x,y,x+58f+i%7*13f,y+9f+i%11),p)
        }
        fun image(key: String, x: Float, y: Float, w: Float, h: Float) {
            c.drawBitmap(art.getValue(key),null,RectF(x-w/2,y-h/2,x+w/2,y+h/2),p)
        }
        p.alpha = 255
        // Five columns, with the outer flower pots one row beyond the island.
        for (i in 0..4) {
            val bottom = if (i==4) 1000f else 864f
            c.drawBitmap(art.getValue("shore"),Rect(0,11,32,32),
                RectF(70f+136*i,bottom-1f,207f+136*i,bottom+44f),p)
        }
        image("board",410f,524f,680f,952f)
        fun x(key: String) = 478f + Float.fromBits(values.getValue(key))*.68f
        fun y(key: String) = 456f - Float.fromBits(values.getValue(key))*.68f
        for (i in 0..2) {
            val cx=x("bx"+i)
            val cy=y("bz"+i)
            p.color = 0x660c0821
            c.drawOval(RectF(cx-53f,cy+20f,cx+53f,cy+59f),p)
            p.color = 0xff130d24.toInt()
            c.drawCircle(cx,cy,54f,p)
            c.save()
            c.clipPath(Path().apply { addCircle(cx,cy,50f,Path.Direction.CW) })
            image(if (i==1) "red" else "blue",cx,cy,104f,104f)
            c.restore()
        }
        val cx=x("x")
        val cy=y("z")
        p.color = 0xff16234c.toInt()
        c.drawCircle(cx,cy,39f,p)
        p.color = 0xffffea43.toInt()
        c.drawCircle(cx,cy,31f,p)
        p.color = 0xffed4011.toInt()
        c.drawCircle(cx,cy,17f,p)
        fun word(text: String, y: Float, h: Float) {
            val strip = PageStrip(c,p)
            for ((i,ch) in text.withIndex()) {
                val key = "@padded/"+ch
                val im = art.getValue(key)
                val width = h*im.width/im.height
                strip.tile(im,i*h*.77f-width/2,y-h/2,width,h)
            }
            strip.draw(984f)
        }
        val fuse=values.getValue("fuse")
        val top=if (fuse>0) 303f else 445f
        image("@padded/banner",984f,top,427f,112f)
        word(values.getValue("seconds").toString().padStart(3,'0'),top+150f,143f)
        if (fuse>0) {
            word("FUSE",648f,85f)
            word(((fuse+29)/30).toString(),784f,148f)
        }
    }
}
