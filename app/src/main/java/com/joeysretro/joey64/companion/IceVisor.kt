package com.joeysretro.joey64.companion

import android.graphics.*
import org.json.JSONObject

/** Mission briefing, with the ammunition value the HUD actually displays. */
internal object IceVisor {
    // Rooms share the hundreds digit of the area within a campaign. Check
    // the HUD's mission independently so a load cannot mix two briefings.
    fun select(missions:JSONObject,row:MutableMap<String,Int>) {
        val entry=missions.getJSONArray((row.getValue("area")/100).toString())
        require(entry.getInt(0)==row.getValue("stage"))
        val slots=1 until entry.length()
        val open=slots.filter { row.getValue("flag"+entry.getInt(it))!=2 }
        val shown=(open+slots.filterNot { it in open }).take(2).sorted()
        row["shown"]=shown.size
        shown.forEachIndexed { i,slot ->
            row["slot$i"]=slot-1
            row["goal$i"]=entry.getInt(slot)
        }
    }

    /** Break long compounds only at their own hyphen. Keep the lettering at full height. */
    fun lines(body:String):List<String> {
        if (body.length<=20) return listOf(body)
        val cuts=body.indices.filter { body[it]==' ' || body[it]=='-' }
        fun parts(at:Int)=body.take(at+1).trimEnd() to body.drop(at+1)
        val pairs=cuts.map(::parts)
        val pair=pairs.minBy { maxOf(it.first.length,it.second.length) }
        if (maxOf(pair.first.length,pair.second.length)<=20) return pair.toList()
        return pairs.filter { it.first.length<=20 }.map { (first,rest) ->
            listOf(first)+lines(rest)
        }.minWith(compareBy({ it.size },{ group -> group.maxOf { it.length } }))
    }

    private val cyan=0xff56f7f2.toInt()
    private val gold=0xffffdb58.toInt()
    private val teal=0xff125462.toInt()
    private fun ground(c:Canvas) {
        val p=Paint(Paint.ANTI_ALIAS_FLAG)
        c.drawColor(0xff031420.toInt())
        p.color=0xff083b48.toInt()
        for (i in 0..1080 step 8) c.drawRect(-400f,i.toFloat(),1640f,i+2f,p)
        p.style=Paint.Style.STROKE
        p.color=teal
        for (i in 0..8) {
            p.strokeWidth=if(i%3==0) 10f else 2f
            c.drawCircle(620f,540f,155f+103*i,p)
        }
        for (i in 0..35) {
            c.save()
            c.rotate(10f*i,620f,540f)
            p.strokeWidth=4f
            c.drawLine(1283f,540f,1330f,540f,p)
            c.restore()
        }
    }

    fun title(c:Canvas,mark:Bitmap) {
        ground(c)
        val w=minOf(1344f,c.clipBounds.width()-104f)
        val area=RectF(620-w/2,540-w*.375f,620+w/2,540+w*.375f)
        val p=Paint(Paint.FILTER_BITMAP_FLAG)
        p.style=Paint.Style.STROKE
        p.color=teal
        p.strokeWidth=44f
        c.drawRect(area,p)
        p.color=cyan
        p.strokeWidth=9f
        c.drawRect(area,p)
        p.style=Paint.Style.FILL
        c.drawBitmap(mark,null,area,p)
    }

    fun draw(c:Canvas,art:Map<String,Bitmap>,values:Map<String,Int>,spec:JSONObject) {
        ground(c)
        val p=Paint(Paint.ANTI_ALIAS_FLAG).apply { isFilterBitmap=false }
        fun strip(y:Int,h:Int,color:Int,left:Int=52,right:Int=1188) {
            p.color=color
            c.drawRect(left.toFloat(),y.toFloat(),right.toFloat(),y+h.toFloat(),p)
        }
        fun label(text:String,y:Int,height:Int,width:Int,color:Int) {
            val size=minOf(height.toFloat(),width.toFloat()/text.length)
            val r=size*.625f
            val bounds=PageInk()
            text.forEachIndexed { j,ch ->
                if (ch!=' ') bounds.add(art.getValue("@padded/"+ch),j*size-r,2*r)
            }
            val x=bounds.shift(620f)
            p.colorFilter=PorterDuffColorFilter(color,PorterDuff.Mode.SRC_IN)
            for ((j,ch) in text.withIndex()) {
                if (ch==' ') continue
                val center=x+j*size
                c.drawBitmap(art.getValue("@padded/"+ch),null,RectF(center-r,y-r,center+r,y+r),p)
            }
            p.colorFilter=null
        }
        fun caption(i:Int)=requireNotNull(PageCaptions.value(spec,i,values))
        strip(40,134,0xff032530.toInt())
        strip(40,6,cyan)
        strip(168,6,cyan)
        label(caption(0),108,65,1105,Color.WHITE)
        val count=values.getValue("shown")
        for (i in 0 until count) {
            val y=if (count==1) 364 else 207+314*i
            strip(y,286,0xff032530.toInt())
            strip(y,86,teal)
            strip(y,286,cyan,52,60)
            strip(y,286,cyan,1180,1188)
            label(caption(1+2*i),y+43,51,1050,cyan)
            val rows=lines(caption(2+2*i))
            val halfStep=if (rows.size==3) 31 else 35
            rows.forEachIndexed { j,line ->
                label(line,y+185+(2*j+1-rows.size)*halfStep,51,1064,Color.WHITE)
            }
        }
        strip(842,194,0xff031824.toInt())
        val ammo=values.getValue("ammo")
        val color=if (ammo<=3) 0xffff7056.toInt() else gold
        label(caption(5)+" "+ammo,915,97,1067,color)
        for (i in 0 until 20) {
            val x=104+52*i
            strip(987,28,if(i<ammo) color else teal,x,x+44)
        }
    }
}
