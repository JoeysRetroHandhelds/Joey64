package com.joeysretro.joey64.companion

import android.graphics.*
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.json.JSONArray

internal object BubblePress {
    // Embedded 4/8-bit indexed pictures use low nibble first, little-endian BGR555.
    fun pictures(src:ByteBuffer,rows:JSONArray,out:MutableMap<String,Bitmap>) {
        val data=src.duplicate().order(ByteOrder.LITTLE_ENDIAN)
        fun short(x:Int)=data.getShort(x).toInt() and 65535
        require(rows.length() in 1..32)
        var remaining=262144
        repeat(rows.length()) { j ->
            val row=rows.getJSONArray(j)
            val key=row.getString(0)
            val at=row.getInt(1)
            require(at in 0..data.limit()-64 && data.getInt(at)==16)
            val flags=data.getInt(at+4)
            require(flags==8 || flags==9)
            val four=flags==8
            val count=if(four) 16 else 256
            val block=at+20+count*2
            require(block<=data.limit()-12 && data.getInt(at+8)==12+count*2)
            require(short(at+16)==count && short(at+18)==1)
            val width=short(block+8)*(if(four) 4 else 2)
            val height=short(block+10)
            require(width in 1..512 && height in 1..512 && width*height<=remaining)
            remaining-=width*height
            val bytes=width*height/(if(four) 2 else 1)
            require(data.getInt(block)==12+bytes && bytes<=data.limit()-block-12)
            val colors=IntArray(count) { k ->
                val v=short(at+20+2*k)
                fun channel(s:Int)=((v shr s) and 31)*255/31
                if(v==0) 0 else Color.rgb(channel(0),channel(5),channel(10))
            }
            val pixels=IntArray(width*height) { i ->
                val v=data.get(block+12+if(four) i/2 else i).toInt() and 255
                colors[if(four) (v shr (4*(i%2))) and 15 else v]
            }
            val image=Bitmap.createBitmap(pixels,width,height,Bitmap.Config.ARGB_8888)
            if(key=="desert" || key=="logo") out[key]=image
            else {
                var left=width
                var right=-1
                var top=height
                var bottom=-1
                pixels.forEachIndexed { i,color ->
                    if(color!=0) {
                        left=minOf(left,i%width)
                        right=maxOf(right,i%width)
                        top=minOf(top,i/width)
                        bottom=maxOf(bottom,i/width)
                    }
                }
                require(right>=left)
                val padded=Bitmap.createBitmap(right-left+3,bottom-top+3,Bitmap.Config.ARGB_8888)
                Canvas(padded).drawBitmap(image,(1-left).toFloat(),(1-top).toFloat(),null)
                out[key]=padded
            }
        }
    }

    private fun backdrop(c:Canvas,im:Bitmap,shade:Int) {
        val scale=maxOf(c.clipBounds.width()/320f,1080f/232)
        c.drawBitmap(im,null,RectF(620-160*scale,540-116*scale,620+160*scale,540+124*scale),Paint(Paint.FILTER_BITMAP_FLAG))
        c.drawColor(shade)
    }

    fun title(c:Canvas,art:Map<String,Bitmap>,mark:Bitmap) {
        backdrop(c,art.getValue("@title/desert"),0x84030b18.toInt())
        val ink=Paint(Paint.FILTER_BITMAP_FLAG)
        for (side in 0..1) for (i in -5..5) {
            val bubble=art.getValue("@title/b"+(1+(i+5+side*2)%4))
            val x=620f+106*i
            val edge=90f+4*i*i
            val y=if(side==0) edge else 1080f-edge
            val scale=49f/(maxOf(bubble.width,bubble.height)-2)
            val w=bubble.width*scale
            val h=bubble.height*scale
            c.drawBitmap(bubble,null,RectF(x-w,y-h,x+w,y+h),ink)
        }
        // Leave the two arcs clear of the taller Japanese lettering.
        val radius=minOf(562f,330f*mark.width/mark.height)
        val half=radius*mark.height/mark.width
        c.drawBitmap(mark,null,RectF(620-radius,540-half,620+radius,540+half),Paint(Paint.FILTER_BITMAP_FLAG))
    }

    fun draw(c:Canvas,art:Map<String,Bitmap>,values:Map<String,Int>) {
        backdrop(c,art.getValue("desert"),0x84030b18.toInt())
        val p=Paint(Paint.ANTI_ALIAS_FLAG)
        val ink=Paint(Paint.FILTER_BITMAP_FLAG)
        fun box(x:Int,y:Int,w:Int,h:Int,r:Int,color:Int) {
            p.color=color or 0xff000000.toInt()
            c.drawRoundRect(x-w/2f,y-h/2f,x+w/2f,y+h/2f,r.toFloat(),r.toFloat(),p)
        }
        fun pic(im:Bitmap,x:Float,y:Float,k:Float) {
            val w=im.width*k/2
            val h=im.height*k/2
            c.drawBitmap(im,null,RectF(x-w,y-h,x+w,y+h),ink)
        }
        fun ball(code:Int,x:Int,y:Int,size:Int) {
            val im=art.getValue("b"+code)
            pic(im,x.toFloat(),y.toFloat(),size.toFloat()/(maxOf(im.width,im.height)-2))
        }
        for(x in listOf(42,1198)) {
            box(x,480,54,920,20,0x101325)
            box(x,480,42,910,18,0xc17a08)
            box(x-4,480,24,910,10,0xffd827)
            box(x-8,480,6,910,3,0xfff6b4)
            for(i in 0..9) {
                val y=60+i*94
                box(x,y,52,44,6,0x073d36)
                box(x-3,y,36,34,6,0x07b541)
                box(x-8,y,8,34,3,0x88ff7c)
            }
        }
        box(620,42,1150,20,8,0xffd226)
        box(620,45,1150,6,2,0xbc6509)
        repeat(13) { j ->
            val shift=4*values.getValue("shift"+j)
            repeat(17) { i ->
                val v=values.getValue("p"+(17*j+i))
                if(v!=0 && v!=255) ball(v,76+shift+64*i,102+56*j,64)
            }
        }
        box(620,969,1210,194,48,0x061929)
        box(620,964,1190,180,40,0x088442)
        box(620,964,1166,158,30,0x082339)
        val digits=buildString {
            repeat(4) { append(values.getValue("points"+it).toString(16).padStart(2,'0')) }
            append('0')
        }.trimStart('0').ifEmpty { "0" }.map { art.getValue(it.toString()) }
        val score=PageStrip(c,ink)
        var x=0f
        for(digit in digits) {
            score.tile(digit,x,964f-digit.height*2,digit.width*4f,digit.height*4f)
            x+=digit.width*4
        }
        // Between the inside of the score panel and the loaded bubble socket.
        score.draw((37f+521f)/2)
        fun socket(x:Int,r:Int,key:String) {
            for(i in 0..2) {
                p.color=when(i) { 0 -> 0xff381702.toInt(); 1 -> 0xffffb817.toInt(); else -> 0xff061929.toInt() }
                c.drawCircle(x.toFloat(),964f,r-i*8f,p)
            }
            ball(values.getValue(key),x,964,2*r-42)
        }
        socket(620,99,"loaded")
        socket(978,74,"reserve")
        for(i in 0..2) {
            val mid=792f+i*30
            p.color=0xfffcdf4c.toInt()
            c.drawPath(Path().apply { moveTo(mid-12,964f); lineTo(mid+8,942f); lineTo(mid+8,986f); close() },p)
        }
    }
}
