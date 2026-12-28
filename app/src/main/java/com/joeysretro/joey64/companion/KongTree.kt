package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF

/** Shared tree for the still title and the five inventory perches. */
internal object KongTree {
    fun background(c: Canvas, art: Map<String, Bitmap>) = tree(c,art,true)

    private fun tree(c: Canvas, art: Map<String, Bitmap>, title: Boolean) {
        val ink = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        fun tile(key: String, x: Int, y: Int, w: Int, h: Int) {
            c.drawBitmap(art.getValue(key), null,
                RectF(x.toFloat(), y.toFloat(), (x+w).toFloat(), (y+h).toFloat()), ink)
        }
        ink.color = 0xff173d30.toInt()
        val edges = c.clipBounds
        c.drawRect(edges.left.toFloat(),0f,edges.right.toFloat(),1080f,ink)
        ink.alpha = 110
        for (y in -100..990 step 240) {
            for (x in -640..edges.right step 245) {
                tile("canopy",x + y % 91,y,410,350)
            }
        }
        ink.alpha = 255
        for (x in intArrayOf(-255, -119, 1256, 1393)) {
            if (title) {
                for (i in 0..7) {
                    c.save()
                    if (i%2==1) c.scale(1f,-1f,0f,37.5f+i*155)
                    tile("vine",x,i*155-40,103,155)
                    c.restore()
                }
            } else {
                for (y in -40..1080 step 145) tile("vine",x,y,103,155)
            }
        }
        val trunk = Path().apply {
            moveTo(310f,1080f)
            cubicTo(645f,880f,460f,490f,580f,152f)
            if (title) {
                lineTo(598f,0f)
                lineTo(697f,0f)
            }
            lineTo(675f,152f)
            cubicTo(630f,515f,822f,810f,689f,924f)
            quadTo(773f,1028f,967f,1080f)
            close()
        }
        c.save()
        c.clipPath(trunk)
        if (title) {
            // Reflect adjacent patches along their common edge in both axes.
            for (row in 0..2) for (col in 0..1) {
                c.save()
                c.scale(if (col==0) 1f else -1f, if (row==1) -1f else 1f,
                    643f,180f+row*360)
                tile("bark",305,row*360,338,360)
                c.restore()
            }
        } else {
            for (y in 130..1070 step 236) {
                tile("bark",305,y,339,238)
                tile("bark",643,y,330,238)
            }
        }
        c.restore()
        // Left and right limbs join the trunk at different heights.
        fun limb(y: Int, reach: Int) {
            c.save()
            c.translate(0f,y.toFloat())
            val branch = Path().apply {
                moveTo(0f,6f)
                quadTo(reach*.45f,-13f,reach.toFloat(),6f)
                lineTo(reach.toFloat(),126f)
                cubicTo(reach*.84f,18f,reach*.24f,130f,0f,6f)
                close()
            }
            c.save()
            c.clipPath(branch)
            tile("timber",0,-6,reach,136)
            c.restore()
            tile("fronds",22,23,143,80)
            tile("fronds",reach-161,38,121,74)
            c.restore()
        }
        for (side in 0..1) {
            c.save()
            if (side==1) c.scale(-1f,1f,620f,0f)
            c.save()
            c.scale(1f,.75f,0f,486f + side*51)
            limb(486 + side*51,628)
            c.restore()
            limb(804 + side*48,643)
            c.translate(333f,0f)
            c.scale(1f,.32f,0f,260f)
            if (!title) limb(260,287)
            c.restore()
        }
        for (x in -503..edges.right step 137) {
            tile("canopy",x,-87,258,217)
            tile("canopy",x,945 + x % 43,250,210)
        }
    }

    fun draw(c: Canvas, art: Map<String, Bitmap>, values: Map<String, Int>) {
        tree(c,art,false)
        val slot = values.getValue("kong")
        val x = when (slot) { 0 -> 384f; 1,3 -> 109f; else -> 1131f }
        val y = when (slot) { 0 -> 163f; 1 -> 380f; 2 -> 431f; 3 -> 698f; else -> 746f }
        val ink = Paint(Paint.ANTI_ALIAS_FLAG)
        ink.color = 0xff74390c.toInt()
        c.drawCircle(x,y,95f,ink)
        ink.color = 0xffffd140.toInt()
        c.drawCircle(x,y,89f,ink)
        ink.color = 0xff392012.toInt()
        c.drawCircle(x,y,78f,ink)
    }
}
