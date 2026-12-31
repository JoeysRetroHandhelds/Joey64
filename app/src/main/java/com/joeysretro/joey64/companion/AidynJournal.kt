package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import java.nio.ByteBuffer
import org.json.JSONArray

internal object AidynJournal {
    private const val KEY="40c827f317f340c915be2ccf12c2439e"
    // NRV2B with MSB-first control bytes. The title and scroll are complete streams.
    fun unpack(rom: ByteBuffer, start: Int, length: Int, size: Int): ByteBuffer {
        require(length in 1..1048576 && size in 1..1048576 && start in 0..rom.limit()-length)
        val end=start+length
        var pos=start
        var bits=0
        var mask=0
        fun byte(): Int {
            require(pos<end)
            return rom.get(pos++).toInt() and 255
        }
        fun bit(): Int {
            if(mask==0) {
                bits=byte()
                mask=128
            }
            val v=if(bits and mask==0) 0 else 1
            mask=mask shr 1
            return v
        }
        fun code(limit:Int):Int {
            var n=1
            do {
                n=n*2+bit()
                require(n<=limit)
            } while(bit()==0)
            return n
        }
        val dst=ByteArray(size)
        var distance=1
        var written=0
        while(true) {
            if(bit()!=0) {
                require(written<size)
                dst[written++]=byte().toByte()
                continue
            }
            val prefix=code(0x1000002)
            if(prefix==0x1000002) {
                require(byte()==255 && written==size && end-pos<=7)
                while(pos<end) require(byte()==0)
                return ByteBuffer.wrap(dst)
            }
            if(prefix!=2) {
                require(prefix-3<=size/256)
                distance=(prefix-3)*256+byte()+1
            }
            require(distance in 1..written)
            var count=bit()*2+bit()
            if(count==0) count=code(size)+2
            count+=if(distance>0xd00) 2 else 1
            require(count<=size-written)
            repeat(count) {
                dst[written]=dst[written-distance]
                written++
            }
        }
    }

    /** A list of names, each after its length and stirred with a key that starts over every time. */
    fun names(list:ByteArray):ByteArray {
        val start=IntArray(16) { KEY.substring(it*2,it*2+2).toInt(16) }
        val out=java.io.ByteArrayOutputStream()
        var pos=2
        repeat((list[0].toInt() and 255)*256+(list[1].toInt() and 255)) {
            val key=start.copyOf()
            val length=list[pos++].toInt() and 255
            for(i in 0 until length) {
                val v=list[pos++].toInt() and 255
                val next=(i+1) and 15
                val last=(i+2) and 15
                out.write((v xor key[last])+key[next]-key[i and 15])
                key[next]=key[next] xor v
                key[last]=key[last] xor i
            }
        }
        return out.toByteArray()
    }

    fun title(c:Canvas,mark:Bitmap) {
        val p=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        c.drawColor(0xff131e1c.toInt())
        for(i in -14..14) {
            val x=620f+84*i
            p.color=0xff25332a.toInt()
            c.drawRect(x-39,0f,x+39,1080f,p)
            p.color=0xff304032.toInt()
            for(y in 0..1080 step 84) c.drawCircle(x,y.toFloat(),33f,p)
        }
        for(y in intArrayOf(33,1047)) {
            p.color=0xff976340.toInt()
            c.drawRect(-360f,y-8f,1600f,y+8f,p)
            p.color=0xffefc981.toInt()
            c.drawRect(-360f,y-5f,1600f,y-2f,p)
        }
        p.color=-1
        c.drawBitmap(mark,null,RectF(103f,61.5f,1137f,1018.5f),p)
    }

    fun draw(c:Canvas,art:Map<String,Bitmap>,values:Map<String,Int>,widgets:JSONArray) {
        val p=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val pixel=Paint()
        fun box(x:Int,y:Int,w:Int,h:Int,tint:Long) {
            p.color=tint.toInt()
            c.drawRect(x.toFloat(),y.toFloat(),(x+w).toFloat(),(y+h).toFloat(),p)
        }
        fun line(text:String,x:Int,y:Int,s:Int) {
            val widths=text.map { if(it==' ') 3 else art.getValue(it.toString()).width }
            val strip=PageStrip(c,pixel)
            var left=0
            text.forEachIndexed { i,ch ->
                val right=left+widths[i]*s
                if(ch!=' ') strip.tile(art.getValue(ch.toString()),left.toFloat(),y-4.5f*s,(right-left).toFloat(),9f*s)
                left=right+s
            }
            strip.draw(x.toFloat())
        }
        fun label(index:Int)=widgets.getJSONArray(index).getString(4)
        val ink=0xff613627
        val gold=0xffdaaf69
        c.drawColor(0xff24160f.toInt())
        for(i in -5..10) {
            box(i*160,0,156,1080,0xff492819)
            box(i*160,0,5,1080,0xff673921)
            for(j in 1..11) box(i*160+13*j,0,2,1080,0xff402318)
        }
        val edge=c.clipBounds.left
        val shift=(edge+36).coerceIn(-64,0)
        c.save()
        c.translate(shift.toFloat(),0f)
        p.color=-1
        c.drawBitmap(art.getValue("scroll"),null,RectF(-36f,0f,1404f,1080f),p)
        if(edge < -100) {
            box(-36,0,13,1080,ink)
            box(-33,0,3,1080,gold)
            box(-26,0,2,1080,gold)
        }
        box(118,135,364,364,ink)
        box(124,141,352,352,gold)
        box(130,147,340,340,ink)
        c.drawBitmap(art.getValue("portrait"),null,RectF(140f,157f,460f,477f),pixel)
        line(label(1),300,579,7)
        for(i in 0..5) {
            val y=164+83*i
            line(label(i+2),730,y,5)
            line(values.getValue("stat$i").toString(),975,y,6)
        }
        for(y in intArrayOf(677,925)) {
            box(134,y,894,4,ink)
            box(134,y+5,894,2,gold)
        }
        line(label(8),505,804,7)
        line(values.getValue("potions").toString(),941,804,9)
        c.restore()
    }
}
