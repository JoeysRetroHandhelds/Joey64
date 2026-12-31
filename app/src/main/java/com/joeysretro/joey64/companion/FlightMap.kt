package com.joeysretro.joey64.companion

import android.graphics.*

/** A built-in map and the three ammunition counts, including a round already loaded. */
internal object FlightMap {
    fun draw(c:Canvas,art:Map<String,Bitmap>,values:Map<String,Int>) {
        val p=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val width=c.clipBounds.width().toFloat()
        val w=maxOf(width,1440f)
        c.drawBitmap(art.getValue("squad"),null,RectF(620-w/2,540-w*.375f,620+w/2,540+w*.375f),p)
        fun box(x:Float,y:Float,w:Float,h:Float,r:Float,color:Int) {
            p.color=color
            c.drawRoundRect(x-w/2,y-h/2,x+w/2,y+h/2,r,r,p)
        }
        val steel=0xff748557.toInt()
        val glow=0xff9af65f.toInt()
        val black=Color.BLACK
        box(620f,413f,808f,808f,46f,black)
        box(620f,413f,794f,794f,38f,steel)
        box(620f,413f,778f,778f,30f,black)
        for (sign in intArrayOf(-1,1)) {
            val x=620f+sign*385
            box(x,413f,24f,650f,10f,black)
            for (i in -15..15) {
                val main=i%5==0
                box(x,413f+20*i,if(main)20f else 10f,4f,0f,if(main)glow else steel)
            }
        }
        c.drawBitmap(art.getValue("map"),null,RectF(268f,61f,972f,765f),p)
        for (i in 0..3) {
            c.save()
            c.rotate(90f*i,620f,413f)
            box(305f,55f,92f,8f,0f,glow)
            box(263f,97f,8f,92f,0f,glow)
            c.restore()
        }
        val x=268f+11*values.getValue("x")
        val y=61f+11*values.getValue("y")
        for ((radius,color) in listOf(24f to black,19f to glow,11f to black,6f to Color.WHITE)) {
            p.color=color
            c.drawCircle(x,y,radius,p)
        }
        for ((index,key) in listOf("a","b","c").withIndex()) {
            val cx=220f+index*400
            box(cx,941f,386f,222f,35f,black)
            box(cx,938f,372f,208f,28f,steel)
            box(cx,938f,358f,194f,21f,black)
            val row=PageStrip(c,p)
            row.tile(art.getValue(key),cx-164,866f,144f,144f)
            val digits=values.getValue(key).toString()
            digits.forEachIndexed { j,ch ->
                val center=cx+81+(2*j+1-digits.length)*40
                row.tile(art.getValue("@padded/"+ch),center-48,874f,96f,136f)
            }
            row.draw(cx)
        }
    }
}
