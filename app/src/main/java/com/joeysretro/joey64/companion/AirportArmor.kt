package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF

@Suppress("UNUSED_PARAMETER")
internal object AirportArmor {

    fun title(c: Canvas, art: Map<String, Bitmap>, mark: Bitmap) {
        val p=Paint(1)
        p.isFilterBitmap=true
        c.drawBitmap(mark,null,RectF(-100f,0f,1340f,1080f),p)
        for(edge in listOf(-100f,1340f)) {
            c.save()
            c.scale(-2f,1f,edge,0f)
            c.drawBitmap(mark,null,RectF(-100f,0f,1340f,1080f),p)
            c.restore()
        }
    }

    fun draw(c: Canvas, art: Map<String, Bitmap>, values: Map<String,Int>) {
        val p=Paint(1)
        p.isFilterBitmap=true
        fun tile(key:String,x:Float,y:Float,w:Float,h:Float) {
            c.drawBitmap(art.getValue(key),null,RectF(x,y,x+w,y+h),p)
        }
        for(i in -3..2) for(j in 0..5)
            tile("hull",620f+i*384,j*192f,384f,192f)
        for(i in 0..1) {
            c.save()
            if(i==1) c.scale(-1f,1f,620f,0f)
            for(j in 0..6) tile("plate",-91f,j*167f,334f,167f)
            c.restore()
        }
        p.color=0xff06090d.toInt()
        c.drawRect(237f,10f,1003f,853f,p)
        p.color=0xff8e8a71.toInt()
        c.drawRect(250f,107f,990f,847f,p)
        tile("airport",256f,113f,728f,728f)
        // Origin and axes from the SF Airport minimap, 11200 units across.
        val x=677f+Float.fromBits(values.getValue("x"))*.065f
        val y=420f+Float.fromBits(values.getValue("z"))*.065f
        p.color=0xff372008.toInt()
        c.drawCircle(x,y,21f,p)
        p.color=0xffffdb42.toInt()
        c.drawCircle(x,y,18f,p)
        p.color=0xff0b0e13.toInt()
        c.drawRect(24f,878f,1216f,1048f,p)
        p.color=0xff756e5c.toInt()
        for(line in listOf(341f,782f)) c.drawRect(line,891f,line+5,1035f,p)
        p.color=0xffffffff.toInt()
        tile("@padded/kills",42f,909f,144f,102f)
        tile("@padded/round",794f,918f,155f,86f)
    }
}
