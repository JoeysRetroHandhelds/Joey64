package com.joeysretro.joey64.companion

import android.graphics.*

/** The village's message window uses the same 12 by 16 kana sheet for both speakers. */
internal object VillageTalk {
    private fun pixels(image:Bitmap)=IntArray(image.width*image.height).also {
        image.getPixels(it,0,image.width,0,0,image.width,image.height)
    }

    // The six pieces occur in a different order in the display list.
    fun logo(art:Map<String,Bitmap>):Bitmap {
        val order=intArrayOf(1,5,0,4,3,2)
        val parts=order.map { art.getValue("letter$it") }
        val w=parts.sumOf { it.width }
        val out=IntArray(w*50)
        var x=0
        for(part in parts) {
            val data=pixels(part)
            val y=(50-part.height)/2
            for(i in data.indices) {
                if(data[i] ushr 24==0) continue
                val light=data[i] and 255
                out[(y+i/part.width)*w+x+i%part.width]=Color.rgb(light,48+light*184/255,0)
            }
            x+=part.width
        }
        return Bitmap.createBitmap(out,w,50,Bitmap.Config.ARGB_8888)
    }

    // The game's six quads reuse the same three I4 strips, rotated on the lower half.
    fun prepare(art:MutableMap<String,Bitmap>) {
        val out=IntArray(320*128)
        for((key,x) in listOf("left" to 0,"middle" to 64,"right" to 192)) {
            val strip=art.getValue(key)
            val data=pixels(strip)
            for(i in data.indices) {
                val a=data[i] ushr 24
                val dst=i/strip.width*320+x+i%strip.width
                val color=Color.argb(a,235,255,235)
                out[dst]=color
                out[out.lastIndex-dst]=color
            }
        }
        art["balloon"]=Bitmap.createBitmap(out,320,128,Bitmap.Config.ARGB_8888)
        fun tint(key:String,rgb:Int) {
            val src=art.getValue(key)
            val data=pixels(src)
            for(i in data.indices) data[i]=(data[i] and -0x1000000) or rgb
            art[key]=Bitmap.createBitmap(data,src.width,src.height,Bitmap.Config.ARGB_8888)
        }
        art["choice"]=art.getValue("balloon")
        tint("choice",0xfffb9b)
        tint("kana",0x323c32)
        tint("tab",0xc8ff00)
    }

    data class Message(val speaker:List<Int>,val lines:List<List<Int>>,val replies:List<List<Int>>)

    // Only bytes already revealed by the game. Delay operands and choice IDs are not glyphs.
    fun message(v:Map<String,Int>):Message? {
        val length=v.getValue("end")-v.getValue("start")
        if(length !in 1..128) return null
        val speaker=List(6){v.getValue("speaker$it")}.dropLastWhile { it==32 }
        if(speaker.isEmpty()) return null
        val lines=mutableListOf(mutableListOf<Int>())
        var i=0
        var menu=false
        while(i<length) {
            when(val code=v.getValue("byte${i++}")) {
                0xcd -> if(i<length) lines.add(mutableListOf())
                0x7f -> {
                    if(i==length) break
                    when(v.getValue("byte${i++}")) {
                        3,0x52,0x5a -> i++
                        5,9 -> i+=3
                        6,7 -> Unit
                        0x50 -> i+=4 // RGB and length before the inline player name
                        0x55 -> break
                        4 -> break
                        0x16,0x17 -> { menu=true; break }
                        else -> return null
                    }
                }
                else -> lines.last().add(code)
            }
        }
        while(lines.isNotEmpty() && lines.last().all { it==32 }) lines.removeAt(lines.lastIndex)
        if(lines.size !in 1..4 || lines.any { it.size>20 }) return null
        val replies=if(v.getValue("options")==1f.toBits()) {
            val count=v.getValue("count")
            if(!menu || count !in 2..3 || v.getValue("cursor") !in 0 until count) return null
            List(count) { row -> List(10){v.getValue("reply${row*10+it}")}.dropLastWhile { it==32 } }
        } else emptyList()
        if(replies.any { it.isEmpty() }) return null
        return Message(speaker,lines,replies)
    }

    private fun grass(c:Canvas,tile:Bitmap) {
        val p=Paint(0)
        for(y in 0..8) for(x in -3..12)
            c.drawBitmap(tile,null,RectF(x*128f,y*128f,x*128f+128,y*128f+128),p)
        p.color=0x70002d19
        c.drawRect(-384f,0f,1664f,1080f,p)
    }

    fun title(c:Canvas,art:Map<String,Bitmap>,mark:Bitmap) {
        grass(c,art.getValue("@title/grass"))
        c.drawCenteredImage(mark,null,620f,412f,1164f,256f,Paint(Paint.FILTER_BITMAP_FLAG))
    }

    fun draw(c:Canvas,art:Map<String,Bitmap>,values:Map<String,Int>) {
        val msg=message(values) ?: return
        val p=Paint(Paint.FILTER_BITMAP_FLAG)
        grass(c,art.getValue("grass"))
        fun image(key:String,l:Float,t:Float,r:Float,b:Float) {
            c.drawBitmap(art.getValue(key),null,RectF(l,t,r,b),p)
        }
        fun text(bytes:List<Int>,x:Float,y:Float,w:Float,centered:Boolean=false) {
            val row=if(centered) PageStrip(c,p) else null
            for((index,code) in bytes.withIndex()) {
                val u=code%16*12
                val v=code/16*16
                val left=x+index*w
                val src=Rect(u,v,u+12,v+16)
                val kana=art.getValue("kana")
                if(row==null) c.drawBitmap(kana,src,RectF(left,y,left+w,y+w*4/3),p)
                else row.tile(kana,left,y,w,w*4/3,src)
            }
            row?.draw(x)
        }
        val top=if(msg.replies.isEmpty()) 228f else 78f
        image("balloon",0f,top,1240f,top+638f)
        image("tab",96f,top-48f,372f,top+100f)
        c.save()
        c.translate(744f,0f)
        c.scale(-1f,1f)
        image("tab",96f,top-48f,372f,top+100f)
        c.restore()
        text(msg.speaker,372f,top-18f,66f,centered=true)
        val width=minOf(78f,974f/msg.lines.maxOf { it.size })
        val first=top+334f-msg.lines.size*56
        msg.lines.forEachIndexed { i,line -> text(line,132f,first+i*112,width) }
        if(msg.replies.isEmpty()) return
        image("choice",400f,664f,1230f,1060f)
        msg.replies.forEachIndexed { i,line ->
            val y=if(msg.replies.size==2) 762f+104*i else 730f+88*i
            if(i==values["cursor"]) {
                p.color=0xff00c3b9.toInt()
                c.drawPath(Path().apply {
                    moveTo(500f,y+12); lineTo(552f,y+40); lineTo(500f,y+68); close()
                },p)
            }
            text(line,576f,y,minOf(60f,540f/line.size))
        }
    }
}
