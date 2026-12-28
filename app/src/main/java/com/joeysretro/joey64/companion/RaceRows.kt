package com.joeysretro.joey64.companion

import android.graphics.Canvas
import android.graphics.Paint
import org.json.JSONArray
import kotlin.math.abs

/** Logical canvas coordinates. Keep projected dots fixed when moving overlapping faces. */
internal class RaceRows(
    private val c:Canvas, private val v:Map<String,Int>,
    private val draw:(String,Float,Float,Float)->Unit,
    private val text:(String,Float,Float,Float,Int)->Unit
) {
    private val ink=Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeWidth=3f }
    private fun time(t:Int)="%02d'%02d\"%02d".format(java.util.Locale.ROOT,t/6000,t/100%60,t%100)
    fun render(row:JSONArray,x:Float,y:Float,h:Float) {
        fun value(i:Int)=v.getValue(row.getString(i))
        fun item(i:Int,j:Int)=v.getValue(row.getString(i)+j)
        fun dash(yy:Float) { repeat(3) { draw("'",x+45*(it-1),yy+h*.32f,h) } }
        when(row.getString(0)) {
            "raceMap" -> {
                val count=row.getInt(5)
                val laps=row.getInt(6)
                val length=row.getDouble(7).toFloat()
                val scale=h*row.getDouble(10).toFloat()
                val left=row.getInt(11).toFloat()
                val span=row.getInt(12).toFloat()
                draw(row.getString(4),x,y,h)
                for (i in count-1 downTo 0) {
                    fun field(key:String)=v.getValue(key+i)
                    val color=android.graphics.Color.rgb(field("red"),field("green"),field("blue"))
                    val u=x+(Float.fromBits(field("px"))-row.getInt(8))*scale
                    val z=y-(Float.fromBits(field("pz"))-row.getInt(9))*scale
                    val radius=if(i==0) 26f else 18f
                    ink.color=if(i==0) -1 else 0xff030d18.toInt()
                    c.drawCircle(u,z,radius,ink)
                    ink.color=color
                    c.drawCircle(u,z,radius-4,ink)
                    val place=field("place")
                    val cy=y+(place-(count-1)/2f)*h/count
                    if (i==0) {
                        ink.color=0xff224372.toInt()
                        c.drawRoundRect(left-68,cy-56,left+span+12,cy+56,14f,14f,ink)
                    }
                    draw((place+1).toString(),left-31,cy,58f)
                    val distance=Float.fromBits(field("distance"))
                    repeat(laps) { lap ->
                        val edge=left+lap*span/laps
                        val width=span/laps-5
                        val progress=(distance/length-lap).coerceIn(0f,1f)
                        ink.color=0xff39516a.toInt()
                        c.drawRect(edge,cy-20,edge+width,cy+20,ink)
                        ink.color=color
                        c.drawRect(edge,cy-20,edge+width*progress,cy+20,ink)
                    }
                    c.drawRect(left,cy-38,left+span-5,cy-30,ink)
                }
            }
            "clock" -> text(time(value(4)),x,y,h,1)
            "splits" -> {
                val keys=row.getJSONArray(4)
                var elapsed=value(5)
                for (i in 0 until keys.length()) {
                    val yy=y+i*row.getInt(7)
                    val split=v.getValue(keys.getString(i))
                    val t=if(split>0) split else if(i==value(6)) elapsed.coerceAtLeast(0) else 0
                    elapsed-=split
                    if(t>0) text(time(t),x,yy,h,1) else dash(yy)
                }
            }
            "standings" -> repeat(row.getInt(4)) { i ->
                val rank=item(5,i)
                val yy=y+rank*row.getInt(9)
                draw(row.getString(8)+rank,x-h,yy,h*.78f)
                draw(row.getString(7)+item(6,i),x,yy,h)
                draw("lap"+item(10,i).coerceIn(0,2),x+h,yy,h*.45f)
            }
            "markers" -> {
                val scale=row.getDouble(9).toFloat()
                fun coordinate(n:Int)=if(row.optBoolean(10)) n.toFloat() else Float.fromBits(n)
                val points=List(row.getInt(4)) { i ->
                    Triple(x+scale*coordinate(item(7,i)),y+scale*coordinate(item(8,i)),i)
                }
                val mid=points.map { it.first }.average()
                val used=mutableListOf<Pair<Float,Float>>()
                for ((a,b,i) in points.sortedBy { it.second }) {
                    var u=a
                    var z=b
                    if(points.any { it.third!=i && abs(a-it.first)<h && abs(b-it.second)<h }) {
                        u=(a+if(a>=mid) h else -h).coerceIn(273f,704f)
                        z=(b-h*1.35f).coerceIn(h,1080-h)
                        while(used.any {abs(u-it.first)<h && abs(z-it.second)<h} && z<1080-2*h) z+=h*1.08f
                        ink.color=if(i==0) 0xffff4839.toInt() else 0xffffd977.toInt()
                        c.drawLine(a,b,u,z,ink)
                        c.drawCircle(a,b,5f,ink)
                    }
                    if(i==0) {
                        ink.color=0xffffd03b.toInt()
                        c.drawCircle(u,z,h*.62f,ink)
                    }
                    draw(row.getString(6)+item(5,i),u,z,h)
                    used+=u to z
                }
            }
        }
    }
}
