package com.joeysretro.joey64.companion

import android.graphics.*
import java.util.WeakHashMap

/** AeroGauge. Course-select photography under the live navigation display. */
internal object AeroScope {
    private val padded = WeakHashMap<Bitmap, Bitmap>()

    // Clear sampling border around the cartridge's tightly packed glyphs.
    private fun stamp(c: Canvas, p: Paint, src: Bitmap, x: Float, y: Float, scale: Float) {
        val b = padded.getOrPut(src) {
            val w = src.width+2
            val h = src.height+2
            val pixels = IntArray(w*h)
            src.getPixels(pixels,w+1,w,0,0,w-2,h-2)
            Bitmap.createBitmap(pixels,w,h,Bitmap.Config.ARGB_8888)
        }
        val w = b.width*scale/2
        val h = b.height*scale/2
        c.drawBitmap(b,null,RectF(x-w,y-h,x+w,y+h),p)
    }

    fun title(c: Canvas, art: Map<String,Bitmap>, mark: Bitmap) {
        val p = Paint(Paint.FILTER_BITMAP_FLAG)
        val w = minOf(960f,c.clipBounds.width()*.5f)
        val h = w*163/320
        c.drawColor(0xff000000.toInt())
        val bottom = 508f+h
        c.drawBitmap(mark,Rect(0,0,320,163),RectF(620-w,508-h,620+w,bottom),p)
        fun fade(x: Float, y: Float, endX: Float, endY: Float) {
            p.setShader(LinearGradient(x,y,endX,endY,0,0xff000000.toInt(),Shader.TileMode.CLAMP))
            c.drawRect(620-w,508-h,620+w,bottom+1,p)
        }
        fade(620-w*.87f,0f,620-w,0f)
        fade(620+w*.87f,0f,620+w,0f)
        fade(0f,bottom-h*.055f,0f,bottom)
    }

    fun draw(c: Canvas, art: Map<String,Bitmap>, values: Map<String,Int>) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val course = values.getValue("course")
        val photo = art.getValue("view$course")
        val w = maxOf(756f,c.clipBounds.width()*.5f)
        val h = w*80/112
        c.drawBitmap(photo,null,RectF(620-w,540-h,620+w,540+h),p)
        c.drawColor(0xc3030f21.toInt())
        fun rect(l: Float,t: Float,r: Float,b: Float,rgb: Int) {
            p.setColor(rgb)
            c.drawRect(l,t,r,b,p)
        }
        val cyan = 0xff28d9ff.toInt()
        val amber = 0xffff9d10.toInt()
        val navy = 0xff031322.toInt()
        for (i in -12..12) {
            val x = 620f+80*i
            val y = 600f+80*i
            rect(x-1,0f,x+1,1080f,0x203daedf)
            rect(620-w,y-1,620+w,y+1,0x203daedf)
        }
        rect(620-w,44f,620+w,158f,navy)
        rect(620-w,155f,620+w,159f,cyan)
        for (side in listOf(-1,1)) {
            for (i in 0..3) {
                val x = 620f+side*(478+32*i)
                c.drawPath(Path().apply {
                    moveTo(x-22,76f);lineTo(x,76f);lineTo(x+22,124f);lineTo(x,124f);close()
                },p.apply { setColor(if (i==0) amber else 0xff11648e.toInt()) })
            }
            for (i in -9..9) {
                val x = 620f+side*566
                val y = 600f+44*i
                val end = x-side*(if(i%3==0) 39 else 18)
                rect(minOf(x,end),y-2,maxOf(x,end),y+2,if(i==0) amber else cyan)
            }
        }
        p.setAlpha(255)
        stamp(c,p,art.getValue("label$course"),620f,100f,4.45f)
        // Centre the ink rather than the differently padded 80 by 102 textures.
        val (cx,cy,scale) = when(course) {
            // The same six textures have different sprite offsets in Japan.
            11320, 10212 -> Triple(42f,50f,12.5f)
            11332, 10224 -> Triple(40.5f,53f,11.5f)
            11344, 10236, 11368, 10260 -> Triple(42f,49f,11f)
            11356, 10248 -> Triple(43f,51f,7.7f)
            11380, 10272 -> Triple(41f,50f,17f)
            else -> return
        }
        val left = 620-cx*scale
        val top = 600-cy*scale
        val map = art.getValue("map$course")
        p.setColorFilter(PorterDuffColorFilter(0xff001021.toInt(),PorterDuff.Mode.SRC_IN))
        stamp(c,p,map,left+40*scale,top+51*scale+7,scale)
        p.setColorFilter(PorterDuffColorFilter(0xffecfcff.toInt(),PorterDuff.Mode.SRC_IN))
        stamp(c,p,map,left+40*scale,top+51*scale,scale)
        p.setColorFilter(null)
        // The sprite's coordinates locate its upper left, four pixels before the centre.
        val x = left+(values.getValue("x")-16)*scale
        val y = top+(values.getValue("y")-66)*scale
        val rivals = RivalMarkers(x, y, 20f, 45f)
        for (slot in 1 until (values["gridSize"] ?: 0)) {
            val color = RivalMarkers.spriteColor(values, slot) ?: continue
            val xy = values.getValue("rivalXY$slot")
            val rx = left + ((xy ushr 16) - 16) * scale
            val ry = top + ((xy and 65535) - 66) * scale
            rivals.add(rx, ry, color)
        }
        rivals.draw(c, p, 0xffe9faff.toInt())
        c.drawCircle(x,y,40f,p.apply { setColor(navy) })
        c.drawCircle(x,y,34f,p.apply { setColor(amber) })
        c.drawCircle(x,y,22f,p.apply { setColor(navy) })
        c.drawCircle(x,y,15f,p.apply { setColor(0xffffed59.toInt()) })
    }
}
