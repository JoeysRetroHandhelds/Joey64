package com.joeysretro.joey64.companion

import android.graphics.*
import java.nio.ByteBuffer

internal object DriveTime {
    // The scoreboard's letters: ten rows of 544 pixels after a table of widths and a
    // 16-color palette in little-endian words. The last row stops after the letters.
    fun decode(rom:ByteBuffer,start:Int,length:Int,size:Int):ByteBuffer {
        require(size==2752)
        val file=unpack(rom,start,length,5100)
        val out=ByteArray(size)
        for(i in 0 until 2660) {
            val v=file.get(2440+i).toInt() and 255
            out[i]=((v ushr 4) or (v shl 4)).toByte()
        }
        for(i in 0..15) {
            val v=(file.get(416+i*2).toInt() and 255) or ((file.get(417+i*2).toInt() and 255) shl 8)
            val c=((v and 31) shl 11) or ((v shr 5 and 31) shl 6) or ((v shr 10 and 31) shl 1) or (if(v==0) 0 else 1)
            out[2720+i*2]=(c shr 8).toByte()
            out[2721+i*2]=c.toByte()
        }
        return ByteBuffer.wrap(out)
    }

    // A picture file: a kind byte and a block size, then runs. A byte over 127 is
    // that many plain bytes, any other a length and a 16-bit distance back.
    fun unpack(rom:ByteBuffer,start:Int,length:Int,size:Int):ByteBuffer {
        require(length in 6..4096 && size in 1..65536 && start in 0..rom.limit()-length)
        require(rom.get(start).toInt()==1 && rom.getInt(start+1)==4096)
        val end=start+length
        var p=start+5
        val out=ByteArray(size)
        var at=0
        while(at<size) {
            require(p<end)
            val t=rom.get(p++).toInt() and 255
            val n=t and 127
            require(n>0 && at+n<=size)
            if(t>127) {
                require(p+n<=end)
                repeat(n) { out[at++]=rom.get(p++) }
            } else {
                require(p+2<=end)
                val back=(rom.get(p).toInt() and 255) or ((rom.get(p+1).toInt() and 255) shl 8)
                p+=2
                require(back in 1..at)
                repeat(n) { out[at]=out[at-back]; at++ }
            }
        }
        require(p==end)
        return ByteBuffer.wrap(out)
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
            text(values.getValue(team+"Score").toString(),x,150f,7.5f,
                art.getValue("name"+(values.getValue(if(i==0) "teamA" else "teamB")-1)))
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
            text(if(i==2 && yards == -960) "GL" else if(i==1 && value==5) "OT" else value.toString(),x,922f,16f)
        }
    }
}
