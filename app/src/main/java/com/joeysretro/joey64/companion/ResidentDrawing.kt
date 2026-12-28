package com.joeysretro.joey64.companion

import android.graphics.*

internal object ResidentDrawing {
    private val config = Bitmap.Config.ARGB_8888

    /** Keep the sky separate from its mark, so only the sky is cropped by wider windows. */
    fun bitmap(title:ResidentTitle, raw:ByteArray):Bitmap {
        val pixels = title.pixels(raw)
        val w = title.width
        val h = title.height
        if (title.scene == "scroll") {
            val ink = pixels.indices.filter { pixels[it] ushr 24 != 0 }
            val left = ink.minOf { it%w }
            val right = ink.maxOf { it%w }
            return Bitmap.createBitmap(pixels,ink.first()/w*w+left,w,right-left+1,ink.last()/w-ink.first()/w+1,config)
        }
        if (title.scene == "gate") {
            // Blur the upper edge once on the decoder thread, for narrow, standard and wide screens.
            val packed = IntArray(412*(260+3*64))
            for (y in 0 until h) pixels.copyInto(packed,y*412,y*w,y*w+412)
            for ((band,radius) in listOf(23,12,3).withIndex()) for (i in 0 until 64) {
                val sigma = maxOf(.25,radius*(63-i)/63.0)
                val weights = DoubleArray((sigma*3).toInt()+1) { kotlin.math.exp(-it*it/(2*sigma*sigma)) }
                for (x in 0..411) {
                    var red=0.0; var green=0.0; var blue=0.0; var sum=0.0
                    for (j in -weights.lastIndex..weights.lastIndex) {
                        val weight = weights[kotlin.math.abs(j)]
                        val color = pixels[(x+j).coerceIn(0,411)]
                        red += Color.red(color)*weight
                        green += Color.green(color)*weight
                        blue += Color.blue(color)*weight
                        sum += weight
                    }
                    packed[(260+band*64+i)*412+x] = Color.rgb((red/sum).toInt(),(green/sum).toInt(),(blue/sum).toInt())
                }
            }
            return Bitmap.createBitmap(packed,412,452,config)
        }
        if (title.scene != "sky") return Bitmap.createBitmap(pixels,w,h,config)
        val packed = Bitmap.createBitmap(320,338,config)
        val c = Canvas(packed)
        val paint = Paint(Paint.FILTER_BITMAP_FLAG)
        fun layer(y:Int,width:Int,height:Int) = Bitmap.createBitmap(pixels,y*w,w,width,height,config)
        paint.color = 0xff512100.toInt()
        c.drawRect(0f,0f,320f,240f,paint)
        c.drawBitmap(layer(0,320,106),null,RectF(-72f,0f,392f,154f),paint)
        val hills = layer(106,320,160)
        c.drawBitmap(hills,0f,80f,paint)
        paint.color = Color.BLACK
        c.drawRect(0f,160f,180f,240f,paint)
        c.drawBitmap(hills,Rect(0,80,320,160),Rect(0,160,320,240),paint)
        c.drawBitmap(layer(266,200,112),0f,128f,paint)
        for (y in 0..93) for (x in 0..259) {
            val i = (378+y)*w+x
            val a = (pixels[i] ushr 24)*minOf(1f,(259-x)/4f,(93-y)/2f)
            pixels[i] = (pixels[i] and 0xffffff) or (a.toInt() shl 24)
        }
        c.drawBitmap(layer(378,260,94),2f,242f,paint)
        return packed
    }

    fun draw(c:Canvas, scene:String, image:Bitmap) {
        val ink = Paint(Paint.FILTER_BITMAP_FLAG)
        val width = c.clipBounds.width().toFloat()
        fun center(w:Float,h:Float,y:Float=540f) = RectF(620-w/2,y-h/2,620+w/2,y+h/2)
        when (scene) {
            "scroll" -> {
                TownScroll.background(c)
                c.drawBitmap(image,null,center(920f,920f*image.height/image.width),ink)
            }
            "sky" -> {
                val w = maxOf(1440f,width)
                c.drawBitmap(image,Rect(0,0,320,240),center(w,w*.75f),ink)
                val size = minOf(width*.86f,1080f*1.12f)
                c.drawBitmap(image,Rect(0,240,264,338),center(size,size*98/264,1080f*.38f),ink)
            }
            "jungle" -> {
                val w = maxOf(width,1620f)
                val x = 620f-width/2-(w-width)*.595f
                c.drawBitmap(image,null,RectF(x,0f,x+w,w*2/3),ink)
            }
            "islands" -> {
                // The side clouds may leave the picture, the lettering never does.
                val s = minOf(width/268f,maxOf(width/320f,1080f/192f))
                c.drawBitmap(image,null,center(320f*s,maxOf(1080f,192f*s)),ink)
            }
            "gate" -> {
                val night = 0xff080d17.toInt()
                c.drawColor(night)
                val w = minOf(width,1080f*1.53f)
                val box = center(w,w*260/412)
                val l = box.left
                val r = box.right
                val y = box.top
                val edge = 75f * 1080 / (c.height.coerceAtLeast(1))
                val band = 260 + when {
                    width < 1340f -> 0
                    width < 1550f -> 64
                    else -> 128
                }
                val wash = Paint()
                c.drawBitmap(image,Rect(0,band,412,band+64),RectF(l,0f,r,y),ink)
                c.drawBitmap(image,Rect(0,0,412,260),box,ink)
                fun fade(x1:Float,y1:Float,x2:Float,y2:Float) {
                    wash.shader = LinearGradient(x1,y1,x2,y2,night,night and 0xffffff,Shader.TileMode.CLAMP)
                    c.drawRect(l,0f,r,box.bottom,wash)
                }
                fade(l,0f,l,y)
                fade(l,box.bottom,l,box.bottom-edge)
                if (w < width) {
                    fade(l,0f,l+edge,0f)
                    fade(r,0f,r-edge,0f)
                }
            }
        }
    }
}
