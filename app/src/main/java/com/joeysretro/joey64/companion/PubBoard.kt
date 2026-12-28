package com.joeysretro.joey64.companion

import android.graphics.*
import java.util.WeakHashMap
import kotlin.random.Random

internal object PubBoard {
    // The CI8 art uses the RDP's alternating 32-bit word order. Cache only while
    // the source is resident. The palette itself follows the tile unswapped.
    private val tiles = WeakHashMap<Bitmap, Bitmap>()
    private fun tile(source: Bitmap): Bitmap = synchronized(tiles) {
        tiles.getOrPut(source) {
            val w = source.width
            val h = source.height
            require(w in 8..64 && w%8 == 0 && h in 1..64)
            val px = IntArray(w*h)
            source.getPixels(px,0,w,0,0,w,h)
            for (row in 1 until h step 2) for (i in 0 until w step 8) {
                for (j in 0..3) {
                    val k = row*w+i+j
                    val temp = px[k]
                    px[k] = px[k+4]
                    px[k+4] = temp
                }
            }
            // The tail is a texture on a cutout. Remove its solid edge padding.
            if (h == 64 && w == 32) {
                val edge = px[0]
                for (y in 0 until h) {
                    var left = y*w
                    var right = left+w-1
                    while (left <= right && px[left] == edge) px[left++] = 0
                    while (right >= left && px[right] == edge) px[right--] = 0
                }
            }
            val rows = if (h == 43) 32 else h // the bottom strip wraps the money roll
            Bitmap.createBitmap(px,w,rows,Bitmap.Config.ARGB_8888)
        }
    }

    private val chalk = Random(64).let { r ->
        FloatArray(4400) { if (it%2==0) 108f+r.nextFloat()*1024 else 126f+r.nextFloat()*731 }
    }

    fun background(c: Canvas, art: Map<String, Bitmap>) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        fun plank(x: Float, y: Float, w: Float, h: Float) =
            c.drawBitmap(tile(art.getValue("oak")),null,RectF(x,y,x+w,y+h),p)
        fun rect(color: Int,l: Float,t: Float,r: Float,b: Float) {
            p.color = color
            c.drawRect(l,t,r,b,p)
        }
        // Keep the approved center crop. Reflect the grain at each outer edge.
        fun extend(draw: () -> Unit) {
            draw()
            for (edge in listOf(0f,1240f)) {
                c.save()
                c.translate(2*edge,0f)
                c.scale(-1f,1f)
                draw()
                c.restore()
            }
        }
        extend { repeat(4) { plank(0f,it*280f,1240f,280f) } }
        rect(0x7a190803,-340f,0f,1580f,1080f)
        c.save()
        c.translate(620f,490f)
        c.rotate(-2f)
        c.translate(-620f,-490f)
        rect(0xa0000000.toInt(),61f,84f,1201f,942f)
        p.alpha = 255
        plank(50f,54f,1140f,864f)
        rect(0xff321902.toInt(),87f,105f,1153f,876f)
        rect(0xffbe8941.toInt(),96f,114f,1144f,869f)
        rect(0xff182721.toInt(),104f,122f,1136f,861f)
        p.color = 0x18fff7cb
        p.strokeWidth = 2f
        c.drawPoints(chalk,p)
        p.alpha = 255
        for (i in 0..3) {
            c.save()
            c.translate(if (i%2==0) 53f else 1187f, if (i<2) 55f else 916f)
            c.scale(if (i%2==0) 1f else -1f,if (i<2) 1f else -1f)
            val corner = Path().apply {
                moveTo(0f,0f)
                lineTo(124f,0f)
                lineTo(0f,124f)
                close()
            }
            c.clipPath(corner)
            c.drawBitmap(art.getValue("corner"),null,RectF(0f,0f,124f,124f),p)
            c.restore()
        }
        c.restore()
        rect(0x88000000.toInt(),-340f,929f,1580f,1080f)
        p.alpha = 255
        extend { plank(0f,933f,1240f,147f) }
        rect(0x88c48f42.toInt(),-340f,933f,1580f,942f)
        p.alpha = 255
        extend { c.drawBitmap(tile(art.getValue("trim")),null,RectF(0f,996f,1240f,1080f),p) }
    }

    fun draw(c: Canvas, art: Map<String, Bitmap>, values: Map<String, Int>) {
        background(c,art)
        val pen = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        fun picture(key: String,x: Float,y: Float,h: Float,ci: Boolean=false) {
            val raw = art.getValue(key)
            val im = if (ci) tile(raw) else raw
            val w = im.width*h/im.height
            pen.alpha = 255
            c.drawBitmap(im,null,RectF(x-w/2,y-h/2,x+w/2,y+h/2),pen)
        }
        fun label(word: String,y: Float) {
            var x = 350f
            for (ch in word) {
                val im = art.getValue(ch.toString())
                val w = im.width*64f/im.height
                picture(ch.toString(),x+w/2,y,64f)
                x += w+2
            }
        }
        fun number(str: String,y: Float) {
            val h = minOf(142f,386f/(1+(str.length-1)*.84f))
            str.forEachIndexed { i,ch -> picture(ch.toString(),1090-h/2-(str.lastIndex-i)*h*.84f,y,h) }
        }
        c.save()
        c.translate(620f,490f)
        c.rotate(-2f)
        c.translate(-620f,-490f)
        picture("titleL",517f,221f,206f)
        picture("titleR",723f,221f,206f)
        label("HEALTH",371f)
        label("LIVES",555f)
        number(values.getValue("health").toString(),371f)
        number(values.getValue("spare").toString(),555f)
        // Six break-off squares, filled in pairs just like the pause meter.
        c.save()
        c.translate(239f,371f)
        c.rotate(23f)
        repeat(values.getValue("health").coerceIn(0,6)) { i ->
            val x = (i%2-1)*52f
            val y = 22f-i/2*44
            fun block(color: Int, inset: Float, offset: Float) {
                pen.color = color
                c.drawRect(x+inset,y+inset+offset,x+50-inset,y+42-inset+offset,pen)
            }
            block(0xff411a05.toInt(),0f,8f)
            block(0xffae5214.toInt(),0f,0f)
            block(0xfff89536.toInt(),5f,0f)
            block(0xff89400d.toInt(),7f,1f)
        }
        c.restore()
        c.save()
        c.translate(240f,553f)
        c.scale(1f,-1f)
        picture("tail",0f,0f,164f,true)
        c.restore()
        val amount = values.getValue("amount")
        if (amount in 0..2) {
            label("CASH",743f)
            number(if (amount==2) "$1000000" else "$"+values.getValue("cash"),743f)
            picture("noteL",202f,743f,76f,true)
            picture("noteR",278f,743f,76f,true)
        }
        c.restore()
    }
}
