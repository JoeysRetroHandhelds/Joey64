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
        val gun = values.getValue("gun")
        fun number(text: String,y: Float) {
            // The game's own spacing: digits six pixels apart, the cross between the two numbers.
            val wide = 10f
            val letters = text.map { it.toString() }
            val total = letters.sumOf { art.getValue(it).width }+2*(letters.size-1)
            var x = 433f-total*wide/2
            for (letter in letters) {
                val a = art.getValue(letter)
                tile(letter,x+a.width*wide/2,y,wide)
                x += (a.width+2)*wide
            }
        }
        val spare = if (values.getValue("endless")==1) null else when (gun) {
            1 -> "30x"+values.getValue("clips")
            2 -> values.getValue("boxes").toString()
            else -> null
        }
        when (gun) {
            1 -> tile("smg",433f,463f,20f)
            2 -> tile("shotgun",433f,480f,22f)
            3 -> {
                tile("launcher",433f,507f,16f)
                for (i in 4-values.getValue("rockets").coerceIn(0,4) until 4)
                    tile("rocket",433f+(if (i%2==0) -104 else 104),507f+(if (i<2) -104 else 104),16f)
            }
            20 -> tile("quiet",433f,487f,22f)
            else -> tile("pistol",444f,487f,22f)
        }
        if (spare!=null) number(spare,714f)
        else if (gun==0 || values.getValue("endless")==1) tile("reserve",649f,686f,12f)
        val rows = when (gun) { 1 -> 15; 2 -> 8; 3 -> 4; else -> 9 }
        val round = when (gun) { 1 -> "smgRound"; 2 -> "shell"; 3 -> "rocket"; 20 -> "quietRound"; else -> "round" }
        val left = values.getValue(when (gun) { 1 -> "smgAmmo"; 2 -> "shells"; 3 -> "rockets"; 20 -> "quietAmmo"; else -> "ammo" })
        if (gun==1) for (i in 0..29) {
            val x = 795f+(i%2)*169
            val y = 240f+36*(i/2)
            slot(x,y,163f,31f,9f,0xff101820)
            if (i<left) tile(round,x+81.5f,y+15.5f,6f)
        } else for (i in 0 until rows) {
            val y = 240f+60*i+30*(9-rows)
            slot(795f,y,332f,55f,12f,0xff101820)
            if (i<left) tile(round,961f,y+27.5f,if (gun==3) 6f else 8f)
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
