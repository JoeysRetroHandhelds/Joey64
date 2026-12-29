package com.joeysretro.joey64.companion

import android.graphics.*

internal object Touchline {
    fun title(c: Canvas, mark: Bitmap) {
        val p=Paint(Paint.FILTER_BITMAP_FLAG)
        // The German and French cartridges supply wide wordmarks with transparent or white borders.
        if (mark.width>2*mark.height) {
            p.color=mark.getPixel(0,mark.height-1) or Color.BLACK
            c.drawRect(-341f,0f,1581f,1080f,p)
            val h=540f*mark.height/mark.width
            c.drawBitmap(mark,null,RectF(80f,540f-h,1160f,540f+h),p)
            return
        }
        p.color=Color.BLACK
        c.drawRect(-341f,0f,1581f,1080f,p)
        // The European cartridge supplies a wide signature and wordmark.
        if (mark.width > 2 * mark.height) {
            val halfWidth = minOf(620 - c.clipBounds.left, c.clipBounds.right - 620) * .95f
            val halfHeight = halfWidth * mark.height / mark.width
            c.drawBitmap(mark,null,RectF(620f-halfWidth,540f-halfHeight,620f+halfWidth,540f+halfHeight),p)
            return
        }
        val half=maxOf(684f,621f-c.clipBounds.left,c.clipBounds.right-619f)
        c.drawBitmap(mark,null,RectF(620f-half,-1f,620f+half,1081f),p)
    }

    @Suppress("UNUSED_PARAMETER")
    fun draw(c: Canvas, art: Map<String,Bitmap>, values: Map<String,Int>) {
        val p=Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        val turf=art.getValue("grass")
        for (i in -4..3) for (j in 0..4) {
            val x=620f+i*256f
            val y=j*256f
            c.drawBitmap(turf,null,RectF(x,y,x+257f,y+257f),p)
        }
        p.color=0x51396600
        c.drawRect(-341f,0f,1581f,1080f,p)
        // Match the field limits of the cartridge line path at scale 1.78.
        val end=551.6f
        val side=401.3f
        p.color=0x209be847
        for (i in 0..5) {
            val x=620f-end+i*end/3f
            c.drawRect(x,540f-side,x+end/6f,540f+side,p)
        }
        p.shader=RadialGradient(620f,540f,821f,intArrayOf(0x00000b09,0x17000b09,0xab000b09.toInt()),floatArrayOf(0f,.63f,1f),Shader.TileMode.CLAMP)
        p.alpha=255
        c.drawRect(-341f,0f,1581f,1080f,p)
        p.shader=null
        p.color=0xffdeefe5.toInt()
        p.style=Paint.Style.STROKE
        p.strokeWidth=4.63f
        c.drawCircle(620f,540f,100.4f,p)
        p.style=Paint.Style.FILL
        c.drawCircle(620f,540f,5f,p)
        for (dir in listOf(-1f,1f)) {
            c.save()
            c.translate(620f,540f)
            c.scale(dir,1f)
            c.drawCircle(end-120.4f,0f,5f,p)
            p.color=0x99cad9e8.toInt()
            for (i in 0..4) {
                val x=end+7f*i
                c.drawRect(x,-40f,x+1.6f,40f,p)
            }
            for (i in -5..5) {
                val y=8f*i
                c.drawRect(end,y,end+28f,y+1.6f,p)
            }
            p.color=0xffdeefe5.toInt()
            c.drawRect(end,-42f,end+30f,-38f,p)
            c.drawRect(end,38f,end+30f,42f,p)
            c.drawRect(end+26f,-42f,end+30f,42f,p)
            c.restore()
        }
    }
}
