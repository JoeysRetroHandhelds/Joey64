package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader

/** The wrist terminal shows the item in hand and, when the game counts it, how many are left. */
internal object Dossier {
    fun title(c:Canvas, mark:Bitmap) {
        c.drawColor(0xff000000.toInt())
        c.drawBitmap(mark,null,RectF(-100f,0f,1340f,1080f),Paint(Paint.FILTER_BITMAP_FLAG))
    }

    fun draw(c:Canvas, art:Map<String,Bitmap>, values:Map<String,Int>) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        fun rim(l:Int,t:Int,r:Int,b:Int,round:Int,top:Long,bottom:Long=top) {
            p.color = top.toInt()
            if (top!=bottom) p.shader = LinearGradient(0f,t.toFloat(),0f,b.toFloat(),top.toInt(),bottom.toInt(),Shader.TileMode.CLAMP)
            c.drawRoundRect(l.toFloat(),t.toFloat(),r.toFloat(),b.toFloat(),round.toFloat(),round.toFloat(),p)
            p.shader = null
        }
        val ink = 0xff080d19
        c.drawColor(ink.toInt())
        for (i in 0..24) {
            val y = 18+i*44
            rim(-358,y,1598,y+29,4,0xff303648,0xff161d31)
        }
        rim(32,36,1208,1044,112,0xff080c12)
        rim(42,46,1198,1034,102,0xffbbc6d8,0xff434b61)
        rim(51,55,1189,1025,94,0xff646c83,0xff252f45)
        rim(101,105,1139,975,60,0xff212639,0xffadb7c6)
        rim(109,113,1131,967,54,ink)
        rim(125,129,1115,951,42,0xff52627a,0xff121b28)
        for (x in listOf(78,1162)) {
            for (y in listOf(154,926)) {
                rim(x-16,y-16,x+16,y+16,16,ink)
                rim(x-12,y-12,x+12,y+12,12,0xffc6cfe1,0xff455067)
                rim(x-7,y-2,x+7,y+2,2,ink)
            }
        }
        // The kinds the game itself never counts.
        val kind = values.getValue("kind")
        val ammo = values.getValue("ammo")
        val counted = ammo in 1..32767 && kind !in setOf(0x19,0x26,0x36,0x34)
        c.save()
        if (!counted) c.translate(0f,136f)
        for (x in listOf(221,965)) for (i in 0..6) {
            val y = 311+i*30
            rim(x,y,x+54,y+6,3,0xff7190aa)
        }
        // The bracket corners frame the inventory tile, clear of the muzzle and grip.
        val blue = 0xff7ab5da
        for (x in listOf(355,885)) for (y in listOf(253,555)) {
            val a = if (x<620) x else x-67
            val b = if (y<400) y else y-67
            rim(a,y-4,a+67,y+4,2,blue)
            rim(x-4,b,x+4,b+67,2,blue)
        }
        val item = art.getValue("item${values.getValue("icon")}")
        val fit = minOf(14f,448f/item.width,270f/item.height)
        val left = PageInk.start(item,620f,item.width*fit)
        val top = 404f-item.height*fit/2
        c.drawBitmap(item,null,RectF(left,top,left+item.width*fit,top+item.height*fit),Paint(Paint.FILTER_BITMAP_FLAG))
        c.restore()
        if (!counted) return
        rim(195,680,1045,684,2,0xff4a6488)
        for (x in listOf(237,889)) for (j in 0..3) {
            val y = 761+j*25
            rim(x,y,x+114,y+12,5,ink)
            rim(x,y+10,x+114,y+12,1,0xff4d6476)
        }
        val digits = minOf(ammo,99).toString().map { art.getValue(it.toString()) }
        val scale = 26
        val gap = 34
        val row = PageStrip(c,p)
        var across = 0f
        for (digit in digits) {
            val width = digit.width*scale
            row.tile(digit,across,726f,width.toFloat(),156f)
            across += width+gap
        }
        row.draw(620f)
    }
}
