package com.joeysretro.joey64.companion

import android.graphics.*

internal object RainbowOps {
    private fun frame(c: Canvas, p: Paint, left: Float, top: Float, right: Float, bottom: Float, color: Int) {
        p.color = color
        c.drawRect(left,top,right,top+4f,p)
        c.drawRect(left,bottom-4f,right,bottom,p)
        c.drawRect(left,top,left+4f,bottom,p)
        c.drawRect(right-4f,top,right,bottom,p)
    }

    fun title(c: Canvas, mark: Bitmap) {
        val p = Paint(Paint.FILTER_BITMAP_FLAG)
        val left = c.clipBounds.left-1f
        val right = c.clipBounds.right+1f
        p.shader = LinearGradient(0f,0f,0f,1080f,0xff091635.toInt(),0xff000108.toInt(),Shader.TileMode.CLAMP)
        c.drawRect(left,0f,right,1080f,p)
        p.shader = null
        val half = (620f-left).coerceIn(620f,740f)
        val h = half*mark.height/mark.width
        for (i in -8..8) {
            p.color = 0xff213256.toInt()
            c.drawRect(left,538f+i*64,right,541f+i*64,p)
        }
        frame(c,p,615f-half,535f-h,625f+half,545f+h,0xff5c1828.toInt())
        p.color = Color.WHITE
        c.drawBitmap(mark,null,RectF(620f-half,540f-h,620f+half,540f+h),p)
    }

    fun draw(c: Canvas, art: Map<String,Bitmap>, values: Map<String,Int>) {
        val p = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        val half = maxOf(810f,621f-c.clipBounds.left,c.clipBounds.right-619f)
        val height = half*404f/600f
        c.drawBitmap(art.getValue("panel"),null,RectF(620f-half,540f-height,620f+half,540f+height),p)
        val cyan = 0xff57dafa.toInt()
        val dim = 0xff286380.toInt()
        frame(c,p,70f,108f,1170f,491f,0xff9a2631.toInt())
        p.color = Color.BLACK
        c.drawRect(76f,114f,1164f,485f,p)
        p.color = Color.WHITE
        // The 52-pixel HUD silhouette uses very dark palette entries.
        p.colorFilter = ColorMatrixColorFilter(floatArrayOf(
            2.5f,0f,0f,0f,-20f,
            0f,2.5f,0f,0f,-20f,
            0f,0f,2.5f,0f,-20f,
            0f,0f,0f,1f,0f
        ))
        // The gun in hand: the first or second place of whoever is being played.
        val hand = values.getValue("hand")
        c.drawBitmap(art.getValue("@padded/gun"+values.getValue("gun"+hand)),null,RectF(134f,165f,1106f,435f),p)
        p.colorFilter = null

        val clips = values.getValue("clips"+hand)
        val capacity = values.getValue("capacity"+hand)
        // Keep the gun's physical slots in inventory order. Reload can select
        // a partially used magazine, so each meter reads its own remaining count.
        for (slot in 0 until clips) {
            val x = 620f+280f*(slot-(clips-1)*.5f)
            val active = values.getValue("active"+hand) == slot
            val count = values.getValue("rounds"+(hand*4+slot))
            val tint = if (active) cyan else dim
            p.color = if (active) 0xff0d3459.toInt() else 0xea010519.toInt()
            c.drawRect(x-125f,577f,x+125f,969f,p)
            frame(c,p,x-125f,577f,x+125f,969f,tint)
            if (active) {
                frame(c,p,x-134f,568f,x+134f,978f,Color.WHITE)
                p.color = cyan
                c.drawPath(Path().apply {
                    moveTo(x-29f,514f)
                    lineTo(x+29f,514f)
                    lineTo(x,551f)
                    close()
                },p)
            }
            val digits = count.toString().map { art.getValue("@padded/"+it) }
            var cursor = x-(digits.sumOf { it.width-1 }-1)*6f
            p.color = Color.WHITE
            for (digit in digits) {
                c.drawBitmap(digit,null,RectF(cursor-12f,625f,cursor+(digit.width-1)*12f,829f),p)
                cursor += (digit.width-1)*12f
            }
            for (i in 0 until capacity) {
                p.color = if (i < count) tint else 0xff19283e.toInt()
                val step = 210f/capacity
                val start = x-104f+i*step
                c.drawRect(start,862f,start+step-2f,922f,p)
            }
        }
    }
}
