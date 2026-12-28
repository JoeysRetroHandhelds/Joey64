package com.joeysretro.joey64.companion

import android.graphics.*

internal object CollegeCourt {
    // Keep the entire photograph. Diffuse its outer edge into the spare space.
    fun compose(src:IntArray):Bitmap {
        val out=IntArray(416*300)
        for(i in out.indices) {
            val x=i%416-48
            val y=i/416-40
            val u=x.coerceIn(0,319)
            val v=y.coerceIn(0,219)
            val d=maxOf(kotlin.math.abs(x-u),kotlin.math.abs(y-v))
            if(d==0) {
                out[i]=src[v*320+u] or Color.BLACK
                continue
            }
            var red=0
            var green=0
            var blue=0
            for(k in -d..d) {
                val a=src[(v+k).coerceIn(0,219)*320+(u+k).coerceIn(0,319)]
                red+=a ushr 16 and 255
                green+=a ushr 8 and 255
                blue+=a and 255
            }
            val den=(2*d+1)*50
            fun fade(sum:Int)=sum*(50-d)/den
            out[i]=Color.rgb(fade(red),fade(green),fade(blue))
        }
        return Bitmap.createBitmap(out,416,300,Bitmap.Config.ARGB_8888)
    }

    fun title(c:Canvas,image:Bitmap) {
        val scale=minOf(c.clipBounds.width()/328f,1080f/224)
        val w=208*scale
        val h=150*scale
        c.drawBitmap(image,null,RectF(620-w,540-h,620+w,540+h),Paint(Paint.FILTER_BITMAP_FLAG))
    }

    // Each clock is a changing CI8 texture. The score numerals use two
    // coverage samples per horizontal pixel, packed high nibble first.
    private class Display(val prefix:String,val w:Int,val h:Int,val clock:Boolean) {
        val pixels=IntArray(w*h)
        val image=Bitmap.createBitmap(w+2,h+2,Bitmap.Config.ARGB_8888)
        val keys=Array(pixels.size/(if(clock) 4 else 8)) { prefix+it }
        fun render(c:Canvas,values:Map<String,Int>,cx:Float,cy:Float,scale:Float,ink:Paint) {
            var i=0
            var left=w
            var right=0
            for(key in keys) {
                val word=values.getValue(key)
                for(shift in 24 downTo 0 step 8) {
                    val v=word ushr shift and 255
                    if(clock) {
                        // 1..7 are off segments. Other palette entries are trim.
                        if(v in 8..14) {
                            left=minOf(left,i%w)
                            right=maxOf(right,i%w+1)
                        }
                        pixels[i++]=if(v in 8..14) Color.argb(90+27*(v-8),255,222,24) else 0
                    } else {
                        if(v!=0) {
                            left=minOf(left,i%w)
                            right=maxOf(right,i%w+2)
                        }
                        pixels[i++]=((v ushr 4)*17 shl 24) or 0xffffff
                        pixels[i++]=((v and 15)*17 shl 24) or 0xffffff
                    }
                }
            }
            image.setPixels(pixels,0,w,1,1,w,h)
            val dx=if(clock) scale else scale/2
            val x=cx-dx*(left+right)/2
            val y=cy-h*scale/2
            c.drawBitmap(image,null,RectF(x-dx,y-scale,x+(w+1)*dx,y+(h+1)*scale),ink)
        }
    }

    private val game=Display("m",40,14,true)
    private val shot=Display("s",16,14,true)
    private val scores=arrayOf(Display("a",32,13,false),Display("b",32,13,false))

    // The arena seats use magenta as a transparent colour.
    private val seats=java.util.WeakHashMap<Bitmap,Bitmap>()
    private fun crowd(src:Bitmap)=seats.getOrPut(src) {
        val data=IntArray(64*32)
        src.getPixels(data,0,64,0,0,64,32)
        for(i in data.indices) {
            val p=data[i]
            val edge=minOf(6,31-i/64,2*(i%64),2*(63-i%64))
            data[i]=if(Color.red(p)>235 && Color.blue(p)>235 && Color.green(p)<20) 0
                else (p and 0xffffff) or ((edge*255/6) shl 24)
        }
        Bitmap.createBitmap(data,64,32,Bitmap.Config.ARGB_8888)
    }

    fun draw(c:Canvas,art:Map<String,Bitmap>,values:Map<String,Int>) {
        val ink=Paint(Paint.FILTER_BITMAP_FLAG)
        fun layer(key:String,x:Float,y:Float,w:Float,h:Float,src:Rect?=null) {
            c.drawBitmap(art.getValue(key),src,RectF(x,y,x+w,y+h),ink)
        }
        ink.shader=LinearGradient(0f,0f,0f,1080f,
            intArrayOf(0xff090e26.toInt(),0xff263c73.toInt(),0xff06091a.toInt()),null,Shader.TileMode.CLAMP)
        c.drawPaint(ink)
        ink.shader=null
        val fans=Array(3) { crowd(art.getValue("fans$it")) }
        ink.alpha=73
        for(row in 0..6) for(col in 0..6) {
            val x=-720f+col*400+(row*173%360)
            val y=-68f+row*171
            c.drawBitmap(fans[(row+col)%3],null,RectF(x,y,x+400,y+200),ink)
        }
        ink.alpha=255
        layer("ncaa",148f,66f,1008f,105f)
        repeat(2) { row ->
            val y=211f+row*190
            layer("board",60f,y,1120f,178f,Rect(0,19*row,160,19*row+19))
            ink.colorFilter=PorterDuffColorFilter(0xff101630.toInt(),PorterDuff.Mode.SRC_IN)
            layer("names",101f,y+34,784f,132f,Rect(0,19*row,224,19*row+19))
            ink.colorFilter=null
            scores[row].render(c,values,1055f,y+86,9f,ink)
        }
        layer("half",274f,635f,432f,72f)
        ink.color=0xff020409.toInt()
        c.drawRect(841f,624f,1105f,716f,ink)
        layer("fox",841f,631f,264f,66f)
        c.drawRect(121f,738f,831f,1022f,ink)
        c.drawRect(841f,738f,1105f,1022f,ink)
        game.render(c,values,476f,880f,16f,ink)
        shot.render(c,values,973f,880f,14f,ink)
    }
}
