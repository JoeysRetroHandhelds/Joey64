package com.joeysretro.joey64.companion

import android.graphics.*
import org.json.JSONObject

/** Keep the original objective numbers as the next unfinished orders move into view. */
internal object FieldOrders {
    fun select(spec:JSONObject,raw:Map<String,Int>):Map<String,Int> {
        require(raw.getValue("actor")==raw.getValue("player")+148)
        val count=spec.getJSONArray("orderCounts").getInt(raw.getValue("stage"))
        require(count==raw.getValue("objectives"))
        return raw.toMutableMap().apply { FieldCase.selectOrders(this,count) }
    }

    private fun ground(c:Canvas) {
        c.drawColor(0xff253e26.toInt())
        val ink=Paint()
        for (j in 0..17) for (i in -8..25) {
            val seed=(i+11)*37+j*53+i*j*11
            val x=i*72f+(seed%47)
            val y=j*69f-(seed%41)
            ink.color=when ((seed and 15)%3) {
                0 -> 0xff111e18.toInt()
                1 -> 0xff39542c.toInt()
                else -> 0xff505a32.toInt()
            }
            c.drawRect(x,y,x+96,y+40,ink)
            c.drawRect(x+32,y-16,x+72,y+58,ink)
        }
        for (y in intArrayOf(34,1032)) {
            ink.color=0xff121811.toInt()
            c.drawRect(-440f,y-6f,1680f,y+20f,ink)
            ink.color=0xffb39847.toInt()
            for (x in -440 until 1680 step 58) c.drawRect(x.toFloat(),y.toFloat(),x+33f,y+14f,ink)
        }
    }

    fun title(c:Canvas,mark:Bitmap) {
        ground(c)
        val w=minOf(1536f,c.clipBounds.width()-96f)
        val box=RectF(620-w/2,540-w*.3f,620+w/2,540+w*.3f)
        val p=Paint(Paint.FILTER_BITMAP_FLAG)
        p.style=Paint.Style.STROKE
        p.strokeWidth=42f
        p.color=0xff0f160e.toInt()
        c.drawRect(box,p)
        p.strokeWidth=16f
        p.color=0xff919e61.toInt()
        c.drawRect(box,p)
        p.style=Paint.Style.FILL
        c.drawBitmap(mark,null,box,p)
    }

    fun draw(c:Canvas,art:Map<String,Bitmap>,values:Map<String,Int>,spec:JSONObject) {
        ground(c)
        val p=Paint(Paint.ANTI_ALIAS_FLAG).apply { isFilterBitmap=false }
        fun plate(x:Float,y:Float,w:Float,h:Float,color:Int) {
            p.color=color
            c.drawRoundRect(x-w/2,y-h/2,x+w/2,y+h/2,16f,16f,p)
        }
        fun label(word:String,x:Float,y:Float,size:Float,limit:Float,color:Int) {
            if (word.isBlank() || word.any { it!=' ' && it.toString() !in art }) return
            val widths=word.map { ch -> if (ch==' ') 5 else art.getValue(ch.toString()).width }
            val units=widths.sum()+word.length-1
            val scale=minOf(size/11,limit/units)
            val strip=PageStrip(c,p)
            var left=0f
            p.colorFilter=PorterDuffColorFilter(color,PorterDuff.Mode.SRC_IN)
            for ((i,ch) in word.withIndex()) {
                if (ch!=' ') {
                    val image=art.getValue("@padded/"+ch)
                    strip.tile(image,left-scale,y-6.5f*scale,(widths[i]+2)*scale,13*scale)
                }
                left+=(widths[i]+1)*scale
            }
            strip.draw(x)
            p.colorFilter=null
        }
        val black=0xff0d150e.toInt()
        val gold=0xffffd55b.toInt()
        val khaki=0xffacb475.toInt()
        plate(620f,191f,854f,206f,black)
        plate(620f,186f,836f,188f,khaki)
        plate(620f,186f,818f,170f,0xff273119.toInt())
        label(PageCaptions.value(spec,1,values).orEmpty(),620f,207f,145f,596f,gold)
        for (x in listOf(270f,970f)) for (i in 0..2) {
            val y=143f+i*32
            p.color=gold
            val path=Path()
            path.moveTo(x-42,y+17); path.lineTo(x,y); path.lineTo(x+42,y+17)
            path.lineTo(x+42,y+34); path.lineTo(x,y+17); path.lineTo(x-42,y+34)
            path.close()
            c.drawPath(path,p)
        }
        for (i in 0 until values.getValue("shown")) {
            val y=480f+350*i
            val slot=values.getValue("slot$i")
            val status=values.getValue("status$slot")
            val order=FieldCase.caption(values,slot)
            if (order.isBlank() || order.any { it!=' ' && it.toString() !in art }) continue
            val accent=when (status) {
                0 -> gold
                1 -> 0xff92e973.toInt()
                2 -> 0xffff8067.toInt()
                else -> continue
            }
            plate(620f,y+6,1156f,316f,black)
            plate(620f,y,1140f,300f,khaki)
            plate(620f,y,1124f,284f,0xff1c251a.toInt())
            plate(158f,y,134f,216f,accent)
            label((slot+1).toString(),158f,y+19,142f,92f,black)
            fun units(s:String)=s.sumOf { if (it==' ') 6 else art.getValue(it.toString()).width+1 }-1
            val split=if (units(order)*5<=858) null else order.indices.filter { order[it]==' ' }
                .minByOrNull { maxOf(units(order.take(it)),units(order.drop(it+1))) }
            if (split==null) label(order,704f,y-49,91f,858f,Color.WHITE)
            else {
                val first=order.take(split)
                val last=order.drop(split+1)
                val size=minOf(54f,858f*11/maxOf(units(first),units(last)))
                label(first,704f,y-90,size,858f,Color.WHITE)
                label(last,704f,y-28,size,858f,Color.WHITE)
            }
            plate(704f,y+5,860f,4f,0xff758158.toInt())
            label(PageCaptions.value(spec,0,mapOf("status" to status)).orEmpty(),704f,y+87,81f,814f,accent)
        }
    }
}
