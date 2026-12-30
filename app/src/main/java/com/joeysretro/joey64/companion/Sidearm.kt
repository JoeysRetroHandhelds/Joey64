package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF

internal object Sidearm {
    private fun case(c: Canvas, p: Paint) {
        fun box(x: Float,y: Float,w: Float,h: Float,r: Float,color: Long) {
            p.color = color.toInt()
            c.drawRoundRect(x,y,x+w,y+h,r,r,p)
        }
        box(c.clipBounds.left.toFloat(),0f,(c.clipBounds.right-c.clipBounds.left).toFloat(),1080f,0f,0xff14171a)
        box(368f,20f,504f,194f,55f,0xff66717a)
        box(378f,32f,484f,181f,48f,0xff41474e)
        box(434f,78f,372f,136f,21f,0xff14171a)
        box(18f,143f,1204f,905f,76f,0xff313a41)
        box(18f,131f,1204f,895f,76f,0xff84929a)
        box(28f,145f,1184f,873f,67f,0xff485663)
        box(56f,174f,1128f,812f,47f,0xff1a222c)
        box(68f,186f,1104f,788f,36f,0xff313b47)
        for (j in 0..15) for (i in 0..21) {
            val x = 105f+49*i
            val y = 214f+49*j
            p.color = 0xff222d39.toInt()
            c.drawCircle(x,y,18f,p)
            p.color = 0xff38424e.toInt()
            c.drawCircle(x,y+3,16f,p)
        }
        for (x in intArrayOf(148,964)) {
            box(x.toFloat(),113f,128f,84f,11f,0xff12171c)
            box(x+9f,119f,110f,65f,8f,0xffa7b6be)
            box(x+14f,134f,100f,47f,7f,0xff657482)
            box(x+28f,146f,72f,13f,3f,0xff2b353e)
        }
    }

    fun title(c: Canvas, art: Map<String, Bitmap>, mark: Bitmap) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        case(c,p)
        val h = minOf(344f,504f*mark.height/mark.width)
        val w = h*mark.width/mark.height
        c.drawBitmap(mark,null,RectF(620-w,580-h,620+w,580+h),p)
    }

    fun draw(c: Canvas, art: Map<String, Bitmap>, values: Map<String, Int>) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        case(c,p)
        p.isFilterBitmap = false
        fun tile(key: String,x: Float,y: Float,scale: Float) {
            val a = art.getValue(key)
            val w = a.width*scale/2
            val h = a.height*scale/2
            c.drawBitmap(a,null,RectF(x-w,y-h,x+w,y+h),p)
        }
        fun slot(x: Float,y: Float,w: Float,h: Float,r: Float,color: Long) {
            p.color = color.toInt()
            c.drawRoundRect(x,y,x+w,y+h,r,r,p)
        }
        slot(110f,248f,646f,518f,31f,0xff121921)
        slot(121f,259f,624f,496f,23f,0xff708592)
        tile("pistol",444f,487f,22f)
        tile("reserve",649f,686f,12f)
        for (i in 0..8) {
            val y = 240f+60*i
            slot(795f,y,332f,55f,12f,0xff101820)
            if (i<values.getValue("ammo")) tile("round",961f,y+27.5f,8f)
        }
        slot(110f,804f,1017f,128f,20f,0xff171b23)
        tile("life",245f,868f,11f)
        val hp = values.getValue("hp")
        for (i in 0..19) {
            val x = 380f+i*36
            slot(x,839f,31f,58f,2f,0xff35404d)
            val amount = (hp-i*5).coerceIn(0,5)
            if (amount>0) slot(x,839f,31f*amount/5,58f,2f,if (hp>25) 0xff43d785 else 0xffff5741)
        }
    }
}
