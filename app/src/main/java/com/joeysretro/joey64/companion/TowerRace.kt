package com.joeysretro.joey64.companion

import android.graphics.*

internal object TowerRace {
    fun title(c:Canvas,image:Bitmap) = WidePlate.draw(c,image)

    fun draw(c:Canvas,art:Map<String,Bitmap>,values:Map<String,Int>) {
        val p=Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        val shade=0xff081120.toInt()
        val steel=0xff35536a.toInt()
        c.drawColor(shade)
        val colors=intArrayOf(0xff74aeff.toInt(),0xffff7261.toInt(),0xff89f474.toInt(),0xffffca52.toInt())
        fun box(x:Float,y:Float,w:Float,h:Float,r:Float,color:Int) {
            p.color=color
            c.drawRoundRect(x-w/2,y-h/2,x+w/2,y+h/2,r,r,p)
        }
        fun tile(key:String,x:Float,y:Float,w:Float,h:Float) {
            c.drawBitmap(art.getValue(key),null,RectF(x-w/2,y-h/2,x+w/2,y+h/2),p)
        }
        val gap=minOf(394f,c.clipBounds.width()/4f)
        repeat(4) { i ->
            val x=620+(i-1.5f)*gap
            val color=colors[i]
            box(x,438f,286f,824f,52f,steel)
            box(x,438f,272f,810f,46f,Color.BLACK)
            box(x,438f,18f,740f,9f,steel)
            for(j in -6..6) box(x,438f+j*48,if(j%3==0) 130f else 70f,7f,3f,steel)
            val y=438f+(values.getValue("y"+i)-110)*4.2f
            box(x,y,234f,210f,27f,Color.BLACK)
            tile("portrait"+i,x,y,238f,238f)
            box(x,956f,286f,178f,54f,color)
            box(x,956f,268f,160f,45f,Color.BLACK)
            val lap = PageStrip(c,p)
            lap.tile(art.getValue("@padded/L"),0f,876f,128f,160f)
            lap.tile(art.getValue("@padded/n"+values.getValue("lap"+i)),114f,876f,128f,160f)
            lap.draw(x)
        }
    }
}
