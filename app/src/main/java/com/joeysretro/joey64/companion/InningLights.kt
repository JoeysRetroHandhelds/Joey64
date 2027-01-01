package com.joeysretro.joey64.companion

import android.graphics.*
import org.json.JSONArray
import org.json.JSONObject
import java.nio.ByteBuffer

internal object InningLights {
    /** One packed file, or several put one after the other: [offset, length, size]. */
    fun unpack(rom:ByteBuffer, bank:JSONObject):ByteBuffer {
        val files=bank.optJSONArray("files") ?:
            return unpack(rom,bank.getString("offset").toInt(16),bank.getInt("length"),bank.getInt("size"))
        require(files.length() in 1..8)
        val size=(0 until files.length()).sumOf { files.getJSONArray(it).getLong(2) }
        require(size in 1..1048576)
        val out=ByteBuffer.allocate(size.toInt())
        for (i in 0 until files.length()) {
            val file=files.getJSONArray(i)
            out.put(unpack(rom,file.getInt(0),file.getInt(1),file.getInt(2)))
        }
        out.flip()
        return out
    }

    /** Packed size first, itself included; then copies, literals and runs. */
    fun unpack(rom:ByteBuffer, start:Int, length:Int, size:Int):ByteBuffer {
        require(size in 1..1048576 && length>4 && start>=0 && length<=rom.limit()-start && rom.getInt(start)==length)
        val out=ByteArray(size)
        var at=start+4
        var to=0
        fun next():Int {
            require(at<start+length)
            return rom.get(at++).toInt() and 255
        }
        fun run(value:Int, count:Int) {
            require(count<=size-to)
            out.fill(value.toByte(),to,to+count)
            to+=count
        }
        while (at<start+length) {
            val op=next()
            when {
                op<0x80 -> {
                    val back=(op and 3 shl 8) or next()
                    val count=(op ushr 2)+2
                    require(back in 1..to && count<=size-to)
                    repeat(count) { out[to]=out[to-back]; to++ }
                }
                op<0xa0 -> repeat(op and 31) { run(next(),1) }
                op<0xe0 -> run(next(),(op and 31)+2)
                op<0xff -> run(0,(op and 31)+2)
                else -> run(0,next()+2)
            }
        }
        require(to==size)
        return ByteBuffer.wrap(out)
    }

    // Some editions repeat a CI4 gradient behind the CI8 title layers.
    fun pixels(raw:ByteArray, tiles:JSONArray, colors:IntArray, gradient:Boolean, dome:Boolean):IntArray {
        val out=IntArray(320*264)
        fun byte(i:Int)=raw[i xor 3].toInt() and 255
        val skyHeight=if (gradient) tiles.getJSONArray(0).getInt(2) else 0
        if (gradient) for(y in 0 until 264) for(x in 0 until 320) {
            val v=byte(y.coerceAtMost(skyHeight-1)*16+(x%32)/2)
            out[y*320+x]=colors[if(x%2==0) v ushr 4 else v and 15]
        }
        var pos=skyHeight*16
        for(i in (if (gradient) 1 else 0) until tiles.length()) {
            val t=tiles.getJSONArray(i)
            val strip=dome && t.getInt(5)==0
            val base=t.getInt(5)*256 - if (gradient) 240 else 0
            require(base in 0..colors.size-256)
            for(y in 0 until t.getInt(2)) for(x in 0 until t.getInt(1)) {
                val pixel=colors[base+byte(pos++)]
                if(pixel ushr 24 == 0) continue
                val line=(t.getInt(4)+y)*320
                if (strip) {
                    for (col in x until 320 step 32) out[line+col]=pixel
                } else out[line+t.getInt(3)+x]=pixel
            }
        }
        if (dome) {
            for (y in 256 until 264) out.copyInto(out,y*320,255*320,256*320)
        }
        return out
    }

    fun sky(c:Canvas, image:Bitmap) {
        val p=Paint(Paint.FILTER_BITMAP_FLAG)
        c.drawBitmap(image,Rect(16,8,29,232),RectF(-720f,0f,0f,1080f),p)
        c.drawBitmap(image,Rect(300,8,304,232),RectF(1240f,0f,1960f,1080f),p)
        c.drawBitmap(image,Rect(16,8,304,232),RectF(0f,0f,1240f,1080f),p)
    }

    fun title(c:Canvas, image:Bitmap) {
        val p=Paint(Paint.FILTER_BITMAP_FLAG)
        c.drawBitmap(image,Rect(0,0,24,264),RectF(-700f,0f,1940f,1080f),p)
        c.drawBitmap(image,null,RectF(-35f,0f,1275f,1080f),p)
    }

    fun draw(c:Canvas, art:Map<String,Bitmap>, values:Map<String,Int>) {
        val p=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        fun tile(key:String,x:Float,y:Float,w:Float,h:Float,src:Rect?=null) {
            c.drawBitmap(art.getValue(key),src,RectF(x,y,x+w,y+h),p)
        }
        fun box(x:Float,y:Float,w:Float,h:Float,r:Float,color:Int) {
            p.color=color
            c.drawRoundRect(x,y,x+w,y+h,r,r,p)
        }
        val dome="roof" in art
        // The side at bat wears its own uniform: a team's home one, or the one it travels in.
        val batting=values["home"]?.let { home ->
            if (values.getValue("half")==0) "."+(values.getValue("away")+13) else ".$home"
        }.orEmpty()
        if (dome) {
            for (i in -4..10) {
                val x=i*200f
                tile("roof",x,0f,201f,357f)
                tile(if (i%3==0) "light" else "deck",x,356f,201f,137f)
                tile("wall",x,492f,201f,100f)
            }
        } else for(i in -4..12) {
            val k=(i+9)%9
            tile("sky$k",i*180f,0f,181f,331f)
            tile("low$k",i*180f,330f,181f,331f)
        }
        box(-720f,590f,2680f,490f,0f,0xff175344.toInt())
        box(-720f,623f,2680f,457f,0f,0xff359746.toInt())
        box(-720f,688f,2680f,392f,0f,0xff47aa50.toInt())
        box(-720f,769f,2680f,311f,0f,0xff387e43.toInt())
        p.color=0xffb26c45.toInt()
        c.drawOval(-1060f,797f,2260f,1710f,p)
        box(-720f,1013f,2680f,9f,0f,0xffffedcf.toInt())

        if (dome) {
            p.color=0x990e0713.toInt()
            c.drawOval(16f,891f,462f,993f,p)
            c.save()
            c.scale(1f,-1f)
            tile("shoe$batting",176f,-899f,256f,128f)
            tile("sole$batting",71f,-950f,320f,128f)
            tile("body$batting",94f,-811f,320f,192f)
            tile("helmet$batting",41f,-619f,384f,320f)
            tile("brim$batting",169f,-299f,192f,64f)
            tile("bat$batting",288f,-299f,128f,128f)
            c.restore()
        } else {
            tile("shadow",12f,886f,448f,112f)
            tile("shoe$batting",187f,781f,224f,112f)
            tile("sole$batting",138f,851f,224f,112f)
            tile("body$batting",110f,627f,350f,210f)
            tile("cap$batting",110f,137f,350f,140f)
            tile("left$batting",40f,277f,210f,350f)
            tile("right$batting",250f,277f,210f,350f)
        }

        box(484f,107f,724f,846f,54f,0xff092551.toInt())
        box(495f,118f,702f,824f,46f,0xff378fea.toInt())
        box(505f,128f,682f,804f,38f,0xff093f99.toInt())
        val header=PageStrip(c,p)
        fun side(key:String)=art.getValue(values[key]?.let { "team$it" } ?: key)
        val inning=if ("one" in art) 1 else values.getValue("inning")
        // Two digits sit in the middle of a tile twice as wide.
        val wide="inning$inning" in art && art.getValue("inning$inning").width==32
        val extra=if (wide) 22f else 0f
        header.tile(side("away"),544f,178f,118f,118f)
        header.tile(art["one"] ?: art.getValue("inning$inning"),685f,178f,118f+extra,118f,
            if (wide) Rect(6,0,25,16) else null)
        header.tile(art.getValue(if(values.getValue("half")==0) "top" else "bottom"),793f+extra,178f,236f,118f)
        header.tile(side("home"),1044f+extra,178f,118f,118f)
        header.draw(846f)
        val keys=arrayOf("strikes","balls","outs")
        val lamps=arrayOf("strike","ball","out")
        for(row in keys.indices) {
            val y=342f+row*189f
            box(537f,y,619f,164f,32f,0xff062456.toInt())
            // All three native rows start on the same lamp column.
            c.drawCenteredImage(art.getValue("labels"),Rect(0,5+8*row,7,14+8*row),619f,y+19f,98f,126f,p)
            val lit=values.getValue(keys[row])
            val count=if(row==1) 3 else 2
            for(i in 0 until count) {
                val key=if (i<lit) lamps[row] else if (dome) "labels" else "off"
                val crop=if (key=="labels") Rect(8,6,15,13) else Rect(0,0,7,7)
                c.drawCenteredImage(art.getValue(key),crop,784f+i*139f,y+20f,124f,124f,p)
            }
        }
    }
}
