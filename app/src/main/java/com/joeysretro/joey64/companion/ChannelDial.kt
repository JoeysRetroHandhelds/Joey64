package com.joeysretro.joey64.companion

import android.graphics.*

internal object ChannelDial {
    private const val ink = 0xff0e0a19.toInt()
    private const val blue = 0xff21188c.toInt()

    private fun cabinet(c: Canvas, screen: Int): Paint {
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        p.shader = RadialGradient(620f,490f,1020f,intArrayOf(0xff973db2.toInt(),0xff452664.toInt(),ink),
            floatArrayOf(0f,.5f,1f),Shader.TileMode.CLAMP)
        c.drawRect(-340f,0f,1580f,1080f,p)
        p.shader = null
        fun case(left: Float, top: Float, bottom: Float, radius: Float, color: Int) {
            p.color = color
            val right = 1240f-left
            c.drawRect(left+radius,top,right-radius,bottom,p)
            c.drawRect(left,top+radius,right,bottom-radius,p)
            for (x in listOf(left+radius,right-radius)) for (y in listOf(top+radius,bottom-radius)) {
                c.drawCircle(x,y,radius,p)
            }
        }
        for (side in listOf(-1f,1f)) {
            c.save()
            c.translate(620f,156f)
            c.rotate(side*65f)
            p.color = 0xffc6c0ce.toInt()
            c.drawRect(-6f,-292f,6f,0f,p)
            c.drawCircle(0f,-292f,16f,p)
            c.restore()
        }
        p.color = ink
        c.drawOval(RectF(500f,86f,740f,226f),p)
        case(30f,121f,1054f,91f,ink)
        case(44f,135f,1036f,79f,0xfff5ac2d.toInt())
        case(44f,154f,1036f,79f,0xffcc471b.toInt())
        case(44f,154f,1007f,79f,0xffef7221.toInt())
        case(76f,184f,877f,78f,ink)
        case(90f,198f,863f,65f,0xff514261.toInt())
        case(106f,214f,847f,52f,screen)
        for (x in listOf(170f,1070f)) {
            p.color = ink
            c.drawCircle(x,941f,50f,p)
            p.color = 0xffbcb3ba.toInt()
            c.drawCircle(x,941f,40f,p)
            p.color = 0xff433850.toInt()
            c.drawCircle(x,941f,32f,p)
            c.save()
            c.translate(x,941f)
            c.rotate(if(x<620f) 35f else -55f)
            p.color = Color.WHITE
            c.drawRect(-4f,-29f,4f,-5f,p)
            c.restore()
        }
        for (j in -8..8) {
            p.color = ink
            c.drawRect(612f+38*j,913f,628f+38*j,969f,p)
        }
        return p
    }

    fun title(c: Canvas, mark: Bitmap) {
        val p = cabinet(c,blue)
        p.color = Color.WHITE
        // The title model spans 550 by 297 game units.
        c.drawBitmap(mark,null,RectF(146f,274.5f,1094f,786.5f),p)
    }

    fun draw(c: Canvas, art: Map<String,Bitmap>, values: Map<String,Int>) {
        val p = cabinet(c,0xff0c1029.toInt())
        fun count(key: String, center: Float, y: Float, scale: Float, face: Boolean = false) {
            val digits = values.getValue(key).toString().map { art.getValue("@padded/"+it) }
            val width = (digits.sumOf { it.width-2 }+digits.size-1)*scale
            var x = center-width/2
            p.color = Color.WHITE
            if (face) {
                x += 97f
                c.drawBitmap(art.getValue("life"),null,RectF(x-194,y-67.5f,x-44,y+67.5f),p)
            }
            for (b in digits) {
                val h = b.height*scale/2
                c.drawBitmap(b,null,RectF(x-scale,y-h,x+(b.width-1)*scale,y+h),p)
                x += (b.width-1)*scale
            }
        }
        count("lives",620f,313f,11f,true)
        p.color = 0xff453d78.toInt()
        c.drawRect(144f,409f,1096f,415f,p)
        for (x in listOf(460f,780f)) c.drawRect(x-3,445f,x+3,793f,p)
        for ((i,key) in listOf("red","silver","gold").withIndex()) {
            val x = 300f+320*i
            val b = art.getValue("@padded/"+key)
            p.color = Color.WHITE
            c.drawBitmap(b,null,RectF(x-52.5f,441f,x+52.5f,679f),p)
            count(key,x,754f,10f)
        }
    }
}
