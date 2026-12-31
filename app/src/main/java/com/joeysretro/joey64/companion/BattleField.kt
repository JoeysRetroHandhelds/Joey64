package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import org.json.JSONObject
import kotlin.math.abs

/** The battle's move selector above the field, with the rest of the party on the near side. */
internal object BattleField {
    fun background(c:Canvas,art:Map<String,Bitmap>) {
        val brush = Paint(Paint.FILTER_BITMAP_FLAG)
        val box = RectF()
        fun tile(key:String,x:Float,y:Float,w:Float,h:Float) {
            // At 720 high a shared edge can fall between pixels. Overlap each
            // neighbour by two physical pixels there, and do not antialias seams.
            val scale=1f+3f/minOf(w,h)
            val dx=w*(scale-1f)/2
            val dy=h*(scale-1f)/2
            box.set(x-dx,y-dy,x+w+dx,y+h+dy)
            c.drawBitmap(art.getValue(key),null,box,brush)
        }
        c.save()
        val edges=c.clipBounds
        for (y in 310 until 1080 step 110) for (x in Math.floorDiv(edges.left,208)*208 until edges.right step 208)
            tile("grass",x.toFloat(),y.toFloat(),208f,110f)
        tile("west",0f,0f,620f,310f)
        tile("east",620f,0f,620f,310f)
        c.save()
        c.scale(-1f,1f)
        tile("west",0f,0f,620f,310f)
        tile("east",-1860f,0f,620f,310f)
        c.restore()
        brush.isAntiAlias=true
        brush.color=0x37001c47
        c.drawRect(edges.left.toFloat(),0f,edges.right.toFloat(),310f,brush)
        brush.color=0x55012a27
        c.drawRect(edges.left.toFloat(),310f,edges.right.toFloat(),1080f,brush)
        brush.color=0xa5fffff5.toInt()
        brush.style=Paint.Style.STROKE
        brush.strokeWidth=15f
        c.drawOval(42f,332f,1198f,764f,brush)
        brush.strokeWidth=13f
        c.drawLine(36f,548f,1204f,548f,brush)
        brush.style=Paint.Style.FILL
        brush.color=0xff084935.toInt()
        c.drawOval(281f,370f,959f,726f,brush)
        brush.style=Paint.Style.STROKE
        brush.color=0xa5fffff5.toInt()
        c.drawOval(287f,376f,953f,720f,brush)
        brush.style=Paint.Style.FILL
        c.restore()
    }

    fun draw(
        c: Canvas, art: Map<String,Bitmap>, values: Map<String,Int>, spec: JSONObject,
        image: (String,Float,Float,Float)->Unit, text: (String,Float,Float,Float,Int)->Unit,
        centered: (Float,(Float)->Unit)->Unit
    ) {
        background(c,art)
        val brush=Paint(Paint.ANTI_ALIAS_FLAG)
        brush.color=0x69000000
        c.drawOval(467f,474f,773f,517f,brush)
        val count=values.getValue("party")
        val slots=spec.getJSONObject("allowed").getJSONArray("active")
        val active=(0 until count).first { slots.getInt(it)==values["active"] }
        val captions=spec.getJSONArray("captions")
        fun name(table:Int,key:String)=captions.getJSONObject(table).getJSONObject("decoded")
            .getString(values.getValue(key).toString())
        fun member(i:Int,x:Float,y:Float,h:Float) {
            val lead=i==active
            image("face"+values.getValue("index$i"),x,y,h)
            val line=if (lead) 560f else y+h/2+26f
            val label=name(0,"species$i")
            if (lead) {
                val level="L"+values.getValue("level$i")
                // The two runs share a centre with the HP bar, including short names.
                val width=art.getValue("0").width.toFloat()/art.getValue("0").height
                fun halfRun(s:String,size:Float)=(s.length*(size*width-1)+1)/2
                centered(x) { mid ->
                    text(label,mid-halfRun(level,38f)-15,line,46f,-1)
                    text(level,mid+halfRun(label,46f)+15,line,38f,-1)
                }
            } else text(label,x,line,30f,-1)
            val cy=line+if (lead) 53f else 42f
            val half=if (lead) 202f else 88f
            val hp=values.getValue("hp$i")
            val cap=values.getValue("cap$i")
            val ratio=hp.toFloat()/cap
            brush.color=0xff0b1822.toInt()
            c.drawRect(x-half-5,cy-12,x+half+5,cy+12,brush)
            brush.color=when {
                ratio>.5f -> 0xff6aff47.toInt()
                ratio>.2f -> 0xffffde20.toInt()
                else -> 0xffff5139.toInt()
            }
            c.drawRect(x-half,cy-7,x-half+2*half*ratio,cy+7,brush)
            text("$hp/$cap",x,cy+if (lead) 45f else 39f,if (lead) 42f else 30f,0)
        }
        member(active,620f,376f,284f)
        // The four move slots follow the C buttons clockwise from the top.
        for (j in 0..3) {
            val dx=when(j) { 1->48f; 3->-48f; else->0f }
            val dy=when(j) { 0->-46f; 2->46f; else->0f }
            image("arrow$j",620f+dx,122f+dy,52f)
            val key="$active$j"
            if (values.getValue("move$key")==0) continue
            val x=if (j in 1..2) 964f else 276f
            val y=if (j<2) 74f else 173f
            image("move",x,y,74f)
            text(name(1,"move$key"),x-65,y-6,31f,-1)
            text("PP "+values.getValue("pp$key"),x+125,y-6,29f,-1)
        }
        val step=minOf(365f,920f/maxOf(1,count-2))
        var offset=-(count-2)*step/2
        for (i in 0 until count) if (i!=active) {
            member(i,620f+offset,854f,126f)
            offset+=step
        }
    }
}
