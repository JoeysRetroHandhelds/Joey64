package com.joeysretro.joey64.companion

import android.graphics.*
import java.nio.ByteBuffer

internal object DriveTime {
    // Ten rows of 544 pixels, followed by an untouched 16-color palette.
    fun decode(rom:ByteBuffer,start:Int,length:Int,size:Int):ByteBuffer {
        require(length==2752 && size==length && start in 0..rom.limit()-length)
        return ByteBuffer.wrap(ByteArray(size) { i ->
            val v=rom.get(start+i).toInt() and 255
            if(i>=2720) v.toByte() else ((v ushr 4) or (v shl 4)).toByte()
        })
    }

    fun draw(c:Canvas,art:Map<String,Bitmap>,values:Map<String,Int>) {
        val p=Paint(Paint.FILTER_BITMAP_FLAG)
        fun box(x:Float,y:Float,w:Float,h:Float)=RectF(x-w/2,y-h/2,x+w/2,y+h/2)
        fun fill(x:Float,y:Float,w:Float,h:Float,color:Int) {
            p.color=color or Color.BLACK
            c.drawRect(box(x,y,w,h),p)
        }
        val turf=art.getValue("grass")
        for(i in -4..3) for(j in 0..3) {
            val x=620f+i*288
            val y=j*288f
            c.drawBitmap(turf,null,RectF(x,y,x+288,y+288),p)
        }
        for(i in -4..4) {
            val x=620f+i*222
            fill(x,540f,5f,1080f,0xbfc7ac)
            for(j in 1..9) for(y in listOf(255f,825f)) fill(x+j*22.2f,y,3f,21f,0xbfc7ac)
        }
        fun panel(x:Float,y:Float,w:Float,h:Float) {
            fill(x,y+6,w+10,h+10,0x05050a)
            fill(x,y,w,h,0xdedfe5)
            fill(x,y+4,w-6,h-8,0x4a4852)
            fill(x,y,w-18,h-18,0x15121b)
            fill(x,y+4,w-30,h-38,0x070609)
        }
        fun text(s:String,x:Float,y:Float,k:Float,team:Bitmap?=null) {
            val row=PageStrip(c,p)
            if(team!=null) row.tile(team,-259f,100f,352f,88f)
            s.forEachIndexed { i,ch ->
                if(ch!=' ') {
                    val key=if(ch==':') "colon" else ch.toString()
                    val image=art.getValue("@padded/"+key)
                    val inset=if(ch==':') 2.5f else 0f
                    val start=if(team==null) 0f else 183f
                    val cx=start+((i-(s.length-1)*.5f)*8.7f+inset)*k
                    row.tile(image,cx-5*k,y-6*k,10*k,12*k)
                }
            }
            row.draw(x)
        }
        for(i in 0..1) {
            val x=324f+592*i
            panel(x,144f,556f,172f)
            val team=if(i==0) "away" else "home"
            text(values.getValue(team+"Score").toString(),x,150f,7.5f,art.getValue(team))
        }
        panel(620f,461f,1148f,342f)
        val t=values.getValue("seconds")
        text((t/60).toString()+":"+(t%60).toString().padStart(2,'0'),620f,474f,24f)
        val yards=values.getValue("yards")
        val scrimmage=values.getValue("down")>0 && (yards>0 || yards == -960)
        for(i in 0..2) {
            if(i!=1 && !scrimmage) continue
            val x=228f+i*392
            panel(x,852f,364f,330f)
            fill(x,757f,342f,106f,0x272431)
            text(when(i) { 0 -> "DOWN"; 1 -> "QTR"; else -> "TO GO" },x,762f,6.8f)
            val value=values.getValue(when(i) { 0 -> "down"; 1 -> "quarter"; else -> "yards" })
            text(if(i==2 && yards == -960) "GL" else value.toString(),x,922f,16f)
        }
    }
}
