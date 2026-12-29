package com.joeysretro.joey64.companion

import android.graphics.*
import org.json.JSONObject

internal object RingGold {
    // Inclusive left and exclusive right ink bounds of the HUD's uppercase row.
    private val edges=intArrayOf(1,13,14,23,24,34,35,46,47,55,56,64,65,76,77,88,89,94,
        95,103,104,115,116,125,126,139,140,151,152,164,165,174,175,186,187,198,199,208,
        209,219,220,230,231,241,
        1,16,17,28,29,40,41,51)

    fun draw(c:Canvas,art:Map<String,Bitmap>,values:Map<String,Int>,spec:JSONObject) {
        val name=PageCaptions.value(spec,0,values) ?: return
        if (name.any { it != ' ' && it !in 'A'..'Z' }) return
        val ink=Paint(Paint.FILTER_BITMAP_FLAG)
        c.drawColor(0xff171722.toInt())
        for (i in -3..2) {
            val x=620+i*384f
            for (y in intArrayOf(62,1018))
                c.drawBitmap(art.getValue("bulbs"),Rect(0,26,64,42),RectF(x,y-48f,x+384,y+48f),ink)
        }
        for (i in 0..1) {
            c.save()
            if (i==1) c.scale(-1f,1f,620f,540f)
            ink.alpha=155
            c.drawBitmap(art.getValue("truss"),Rect(0,0,16,42),RectF(-243f,99f,61f,981f),ink)
            c.restore()
        }
        ink.alpha=255
        val units=name.sumOf {
            if (it == ' ') 8 else {
                val j=(it-'A')*2
                edges[j+1]-edges[j]+2
            }
        }-2
        val scale=900f/units
        var x=170f
        for (ch in name) {
            if (ch == ' ') {
                x+=8*scale
                continue
            }
            val j=(ch-'A')*2
            val w=edges[j+1]-edges[j]
            c.drawBitmap(art.getValue(if (ch < 'W') "type" else "tail"),Rect(edges[j]-1,0,edges[j+1]+1,14),
                RectF(x-scale,390-7*scale,x+(w+1)*scale,390+7*scale),ink)
            x+=(w+2)*scale
        }
        c.drawBitmap(art.getValue("frame"),null,RectF(80f,605f,1160f,785f),ink)
        val fill=values.getValue("player")*115/1000
        c.save()
        c.clipRect(103f,641f,103+fill*9f,749f)
        c.drawBitmap(art.getValue("gold"),null,RectF(103f,641f,1138f,749f),ink)
        c.restore()
    }
}
