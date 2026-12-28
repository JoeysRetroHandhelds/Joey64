package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF

internal object PartyPopUp {
    fun title(c: Canvas, art: Map<String,Bitmap>, mark: Bitmap) {
        val ink = Paint(Paint.FILTER_BITMAP_FLAG)
        val edges = c.clipBounds
        val half = minOf(720f,620f-edges.left)
        val group = art.getValue("group")
        // Extend the clear sky instead of stretching the cast after trimming the footer.
        c.drawBitmap(group,Rect(0,0,2,1),RectF(620-half,0f,620+half,126f),ink)
        c.drawBitmap(group,Rect(0,0,320,212),RectF(620-half,126f,620+half,1080f),ink)
        if (half==720f) {
            c.drawBitmap(group,Rect(0,0,2,1),RectF(edges.left.toFloat(),0f,-100f,126f),ink)
            c.drawBitmap(group,Rect(0,0,2,212),RectF(edges.left.toFloat(),126f,-100f,1080f),ink)
            c.drawBitmap(group,Rect(318,0,320,1),RectF(1340f,0f,edges.right.toFloat(),126f),ink)
            c.drawBitmap(group,Rect(318,0,320,212),RectF(1340f,126f,edges.right.toFloat(),1080f),ink)
        }
        // Blend the cropped tops of the distant figures into the sky.
        val sky = group.getPixel(0,0) and 0xffffff
        for (i in 0 until 38) {
            ink.color = ((255-i*255/38) shl 24) or sky
            c.drawRect(620-half,126f+i,620+half,127f+i,ink)
        }
        ink.alpha = 255
        c.drawBitmap(mark,null,RectF(58f,333f,1182f,333+1124f*mark.height/mark.width),ink)
    }

    fun draw(c: Canvas, art: Map<String,Bitmap>, values: Map<String,Int>) {
        val ink = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        fun panel(x: Float,y: Float,w: Float,h: Float,r: Float,color: Long) {
            ink.color = color.toInt()
            c.drawRoundRect(x-w/2,y,x+w/2,y+h,r,r,ink)
        }
        val edge = c.clipBounds
        panel(620f,0f,(edge.right-edge.left).toFloat(),1080f,0f,0xff151444)
        val star = art.getValue("millennium")
        for (side in intArrayOf(-1,1)) {
            val x = 620f+side*473
            c.drawBitmap(star,null,RectF(x-37,18f,x+37,92f),ink)
            for (i in 0..7) {
                val u = 620f+side*(670+(i%2)*29)
                val v = 140f+i*121
                if (u-24>=edge.left && u+24<=edge.right) {
                    c.drawBitmap(star,null,RectF(u-24,v-24,u+24,v+24),ink)
                }
            }
        }
        panel(620f,128f,1218f,925f,52f,0xff891c43)
        panel(620f,118f,1198f,913f,38f,0xffda8850)
        for (side in 0..1) {
            val x = 326f+588*side
            for (layer in 3 downTo 0) {
                panel(x,101f+layer*8,578f,884f,31f,if (layer%2==0) 0xffffefb9 else 0xffbc995e)
            }
        }
        panel(620f,24f,722f,113f,53f,0xffd88d28)
        panel(620f,30f,710f,99f,47f,0xffffde55)
        panel(620f,39f,682f,81f,42f,0xff302056)
        for ((i,x) in floatArrayOf(191f,461f,779f,1049f).withIndex()) {
            val ribbon = Path().apply {
                moveTo(x-122,157f)
                lineTo(x+122,157f)
                lineTo(x+122,1033f)
                lineTo(x,984f)
                lineTo(x-122,1033f)
                close()
            }
            c.save()
            c.clipPath(ribbon)
            c.drawBitmap(art.getValue("cloth$i"),Rect(0,4,42,38),RectF(x-122,157f,x+122,1033f),ink)
            panel(x,156f,244f,880f,0f,0x330e0325)
            c.restore()
            panel(x,151f,184f,177f,24f,0xfff7d570)
            panel(x,158f,170f,163f,18f,0xff130f26)
            for (j in 0..2) {
                val u = x+(j-1)*76
                panel(u,342f,71f,71f,14f,0xfff6da8d)
                panel(u,347f,61f,61f,10f,0xff34284a)
                val item = values.getValue("slot$i$j")
                if (item>=0) c.drawBitmap(art.getValue("item$item"),null,RectF(u-28,350f,u+28,406f),ink)
            }
            panel(x,426f,220f,360f,24f,0xea241838)
            panel(x,800f,220f,156f,20f,0xea241838)
        }
    }
}
