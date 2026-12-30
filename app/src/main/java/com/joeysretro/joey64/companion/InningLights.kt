package com.joeysretro.joey64.companion

import android.graphics.*
import org.json.JSONArray

internal object InningLights {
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
            tile("shoe",176f,-899f,256f,128f)
            tile("sole",71f,-950f,320f,128f)
            tile("body",94f,-811f,320f,192f)
            tile("helmet",41f,-619f,384f,320f)
            tile("brim",169f,-299f,192f,64f)
            tile("bat",288f,-299f,128f,128f)
            c.restore()
        } else {
            tile("shadow",12f,886f,448f,112f)
            tile("shoe",187f,781f,224f,112f)
            tile("sole",138f,851f,224f,112f)
            tile("body",110f,627f,350f,210f)
            tile("cap",110f,137f,350f,140f)
            tile("left",40f,277f,210f,350f)
            tile("right",250f,277f,210f,350f)
        }

        box(484f,107f,724f,846f,54f,0xff092551.toInt())
        box(495f,118f,702f,824f,46f,0xff378fea.toInt())
        box(505f,128f,682f,804f,38f,0xff093f99.toInt())
        val header=PageStrip(c,p)
        header.tile(art.getValue("away"),544f,178f,118f,118f)
        header.tile(art.getValue("one"),685f,178f,118f,118f)
        header.tile(art.getValue(if(values.getValue("half")==0) "top" else "bottom"),793f,178f,236f,118f)
        header.tile(art.getValue("home"),1044f,178f,118f,118f)
        header.draw(846f)
        val keys=arrayOf("strikes","balls","outs")
        val lamps=arrayOf("strike","ball","out")
        for(row in keys.indices) {
            val y=342f+row*189f
            box(537f,y,619f,164f,32f,0xff062456.toInt())
            val strip=PageStrip(c,p)
            strip.tile(art.getValue("labels"),576f,y+19f,98f,126f,Rect(0,5+8*row,7,14+8*row))
            val lit=values.getValue(keys[row])
            // Keep S/B/O in one column and use the same outer lamp positions.
            val count=if(row==1) 3 else 2
            for(i in 0 until count) {
                val key=if (i<lit) lamps[row] else if (dome) "labels" else "off"
                val crop=if (key=="labels") Rect(8,6,15,13) else Rect(0,0,7,7)
                strip.tile(art.getValue(key),728f+i*278f/(count-1),y+20f,124f,124f,crop)
            }
            strip.draw(846.5f)
        }
    }
}
