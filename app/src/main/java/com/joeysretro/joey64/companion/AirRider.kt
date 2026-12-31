package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import java.nio.ByteBuffer

internal object AirRider {
    // LH5 blocks preceded by the big-endian output length.
    fun unpack(rom:ByteBuffer, start:Int, length:Int, size:Int):ByteBuffer {
        require(size in 1..101008 && length >= 6 && start in 0..rom.limit()-length)
        val input=rom.duplicate()
        input.position(start)
        input.limit(start+length)
        require(input.int==size)
        val out=ByteArray(size)
        var pos=0
        var bits=0
        var count=0
        fun take(n:Int):Int {
            while(count<n) {
                bits=(bits shl 8) or (input.get().toInt() and 255)
                count+=8
            }
            count-=n
            return (bits ushr count) and ((1 shl n)-1)
        }
        // Canonical codes in ascending symbol order within each length.
        fun table(width:IntArray):()->Int {
            val symbols=IntArray(width.size)
            val first=IntArray(17)
            val base=IntArray(18)
            var total=0
            for (k in 1..16) {
                first[k]=(first[k-1]+total-base[k-1])*2
                base[k]=total
                for(i in width.indices) if(width[i]==k) symbols[total++]=i
            }
            base[17]=total
            require(first[16]+total-base[16]==65536)
            return read@{
                var code=0
                for (k in 1..16) {
                    code=code*2+take(1)
                    val index=base[k]+code-first[k]
                    if(index in base[k] until base[k+1]) return@read symbols[index]
                }
                error("Invalid LH5 code")
            }
        }
        fun tree(n:Int, special:Boolean=false):()->Int {
            val entries=take(n)
            if(entries==0) {
                val sym=take(n)
                return {sym}
            }
            val widths=IntArray(entries)
            var i=0
            while(i<entries) {
                var w=take(3)
                if(w==7) while(take(1)==1) require(++w<=16)
                widths[i++]=w
                if(special && i==3) i+=take(2)
            }
            return table(widths)
        }
        fun literals():()->Int {
            val code=tree(5,true)
            val entries=take(9)
            if(entries==0) {
                val sym=take(9)
                return {sym}
            }
            val widths=IntArray(entries)
            var i=0
            while(i<entries) {
                when(val n=code()) {
                    0 -> i++
                    1 -> i+=3+take(4)
                    2 -> i+=20+take(9)
                    else -> widths[i++]=n-2
                }
                require(i<=entries)
            }
            return table(widths)
        }
        while(pos<size) {
            val tokens=take(16)
            require(tokens in 1..size-pos)
            val symbol=literals()
            val distance=tree(4)
            repeat(tokens) {
                val s=symbol()
                if(s<256) {
                    out[pos++]=s.toByte()
                } else {
                    val k=distance()
                    val back=if(k==0) 1 else 1+(1 shl (k-1))+take(k-1)
                    require(back in 1..pos && s-253<=size-pos)
                    repeat(s-253) {
                        out[pos]=out[pos-back]
                        pos++
                    }
                }
            }
        }
        return ByteBuffer.wrap(out)
    }

    fun title(c:Canvas, mark:Bitmap) {
        park(c)
        val h=552f*mark.height/mark.width
        c.drawBitmap(mark,null,RectF(68f,504-h,1172f,504+h),Paint(Paint.FILTER_BITMAP_FLAG))
    }

    private fun park(c:Canvas) {
        val p=Paint(Paint.ANTI_ALIAS_FLAG)
        fun rect(x:Int,y:Int,w:Int,h:Int,tint:Long) {
            p.color=tint.toInt()
            c.drawRect(x.toFloat(),y.toFloat(),(x+w).toFloat(),(y+h).toFloat(),p)
        }
        c.drawColor(0xff2278c3.toInt())
        for(i in 0..38) rect(-500,i*22,2240,24,0xff2278c3L+0x030301*i)
        for (i in -6..6) {
            val x=i*164+620
            val y=838-(i*i*67%119)/2
            rect(x-82,y,162,166,0xff48839e)
            rect(x-82,y,36,166,0xff31628b)
            for(j in 0..3) rect(x-34,y+12+j*24,98,8,0xff94d4de)
        }
        rect(-500,845,2240,236,0xff253644)
        for(i in -7..7) rect(i*144+611,831,18,208,0xff122336)
        rect(-500,857,2240,13,0xff789397)
        for(i in 0..3) for(j in -8..8) {
            val x=620+j*152+(i%2)*76
            rect(x,902+i*48,147,43,0xff8e412d)
            rect(x,902+i*48,147,6,0xffcd7046)
            rect(x,940+i*48,147,5,0xff612c2c)
        }
        rect(-500,882,2240,15,0xffffbf3b)
    }

    fun draw(c:Canvas, art:Map<String,Bitmap>, values:Map<String,Int>) {
        park(c)
        val p=Paint(Paint.ANTI_ALIAS_FLAG)
        val pixel=Paint()
        fun poly(tint:Long,vararg coords:Int):Path {
            val path=Path()
            path.moveTo(coords[0].toFloat(),coords[1].toFloat())
            for(i in 2 until coords.size step 2) path.lineTo(coords[i].toFloat(),coords[i+1].toFloat())
            path.close()
            p.color=tint.toInt()
            c.drawPath(path,p)
            return path
        }
        val row=PageStrip(c,pixel)
        fun sprite(key:String,x:Int,y:Int,m:Int) {
            val b=art.getValue(key)
            val w=b.width*m/2f
            val h=b.height*m/2f
            row.tile(b,x-w,y-h,w*2,h*2)
        }
        val ink=0xff0c162d
        c.save()
        c.translate(620f,419f)
        c.scale(0.92f,0.92f)
        c.rotate(-12f)
        poly(ink,-576,-198,-472,-265,332,-265,510,-195,588,-90,588,138,480,238,237,302,-451,302,-576,206)
        poly(0xff516887,-568,97,576,77,576,130,472,221,230,287,-440,287,-568,198)
        poly(0xffccedff,-568,120,574,44,574,78,460,198,218,257,-441,257,-568,177)
        poly(ink,-576,-198,-472,-265,332,-265,505,-184,588,-90,588,76,478,182,225,257,-464,257,-576,173)
        c.save()
        c.clipPath(poly(ink,-562,-192,-467,-249,329,-249,498,-171,572,-83,572,69,470,168,223,241,-459,241,-562,165))
        // Three decks share a palette prefix. Match a texture word as well.
        val deck = "deck${values.getValue("board")}_${values.getValue("pattern")}"
        art[deck]?.let { c.drawBitmap(it,null,RectF(-562f,-249f,572f,241f),pixel) }
        c.restore()
        poly(ink,-425,-145,-344,-206,282,-206,440,-113,382,67,184,107,-437,107)
        poly(0xff384658,-407,-137,-338,-193,274,-193,421,-105,367,57,180,94,-420,94)
        poly(0xff101b2c,-393,-123,-329,-177,272,-177,401,-98,349,40,176,78,-404,78)
        val digits=values.getValue("speed").toString()
        val widths=digits.map { art.getValue(it.toString()).width*10 }
        var left=-(widths.sum()+6*(digits.length-1)+180)/2
        for((i,digit) in digits.withIndex()) {
            sprite(digit.toString(),left+widths[i]/2,-50,10)
            left+=widths[i]+6
        }
        sprite("unit",left+85,-2,5)
        row.draw(0f)
        poly(ink,-222,118,194,118,158,226,-256,226)
        sprite("t"+values.getValue("turboCount"),-163,172,5)
        sprite("turbo",-5,172,5)
        row.draw((-222f+194f+158f-256f)/4)
        c.restore()
    }
}
