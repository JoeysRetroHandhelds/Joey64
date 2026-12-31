package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF

/** The HUD pointer moves when a different stage loads. */
internal object StadiumBout {
    private fun stage(v:Map<String,Int>)="stage${v["sky"]}/${v["light"]}"
    private fun name(v:Map<String,Int>,side:String)="name${v["fighter$side"]}/${v["name$side"]}"
    fun matches(v:Map<String,Int>,pictures:Set<String>)=
        stage(v) in pictures && name(v,"A") in pictures && name(v,"B") in pictures

    fun draw(c:Canvas,art:Map<String,Bitmap>,values:Map<String,Int>) {
        val p=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        fun tile(key:String,u:Int,v:Int,w:Int,h:Int,x:Float,y:Float,width:Float,height:Float) {
            c.drawBitmap(art.getValue(key),Rect(u,v,u+w,v+h),RectF(x,y,x+width,y+height),p)
        }
        c.drawColor(0xff0b0605.toInt())
        fun picture(key:String,left:Float,top:Float,w:Float,h:Float) {
            c.drawBitmap(art.getValue(key),null,RectF(left,top,left+w,top+h),p)
        }
        picture(stage(values),-16f,470f,1272f,440f)
        picture("face${values["fighterA"]}",48f,48f,330f,462f)
        picture("face${values["fighterB"]}",862f,48f,330f,462f)
        fun digit(key:String,x:Float) {
            picture("digit${values[key]}",x,100f,192f,192f)
        }
        digit("tens",428f)
        digit("ones",620f)
        val rounds=PageStrip(c,p)
        for(i in 0..3) {
            rounds.tile(art.getValue("round${values["win$i"]}"),104f*i,344f,104f,104f)
        }
        rounds.draw(620f)
        for(side in 0..1) {
            val key=name(values,if(side==0) "A" else "B")
            val width=art.getValue(key).width*6.25f
            c.drawCenteredImage(art.getValue(key),null,213f+814*side,514f,width,100f,p)
            c.save()
            if(side==1) {
                c.translate(1240f,0f)
                c.scale(-1f,1f)
            }
            // Both gauges fill from the centre. Stretch only the repeated centre tile.
            tile("frame",0,16,16,16,12f,874f,80f,192f)
            tile("frame",16,16,16,16,92f,874f,420f,192f)
            tile("frame",32,0,16,16,512f,874f,96f,192f)
            val hp=values.getValue(if(side==0) "lifeA" else "lifeB")
            p.color=0xff40f850.toInt()
            c.drawRect(560f-hp*4.7f,910f,560f,1006f,p)
            c.restore()
        }
    }
}
