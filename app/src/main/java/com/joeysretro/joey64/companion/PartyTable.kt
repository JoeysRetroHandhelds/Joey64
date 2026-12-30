package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF

/** Board illustration and game pieces from the cartridge. The edge pieces
 * decorate the table and do not represent a route or player coordinates. */
internal object PartyTable {
    fun title(c: Canvas, art: Map<String, Bitmap>, mark: Bitmap) {
        val ink = Paint(Paint.FILTER_BITMAP_FLAG)
        val group = art.getValue("@title/group")
        val edges = c.clipBounds
        ink.color = group.getPixel(0,0)
        c.drawRect(edges.left.toFloat(),0f,edges.right.toFloat(),1080f,ink)
        c.drawBitmap(group,null,RectF(-70f,45f,1310f,1080f),ink)
        val mask = art.getValue("@title/mask")
        val left = PageInk.start(mask,620f,752f)
        val target = RectF(left,20f,left+752f,316f)
        c.saveLayer(target,null)
        c.drawBitmap(mark,null,target,ink)
        ink.xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
        c.drawBitmap(mask,null,target,ink)
        c.restore()
    }

    fun draw(c: Canvas, art: Map<String, Bitmap>, values: Map<String, Int>) {
        val ink = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val edges = c.clipBounds
        fun box(x: Int, y: Int, w: Int, h: Int, radius: Int, color: Long) {
            ink.color = color.toInt()
            c.drawRoundRect(x.toFloat(),y.toFloat(),(x+w).toFloat(),(y+h).toFloat(),
                radius.toFloat(),radius.toFloat(),ink)
        }
        fun image(key: String, x: Int, y: Int, w: Int, h: Int = w) {
            c.drawCenteredImage(art.getValue(key),null,x.toFloat(),y-h*.5f,w.toFloat(),h.toFloat(),ink)
        }
        fun text(label: String, x: Int, y: Int, size: Int) {
            val strip = PageStrip(c,ink)
            var left = 0f
            for (ch in label) {
                if (ch == ' ') left += size/2
                else {
                    strip.tile(art.getValue(ch.toString()),left,y-size*.5f,size.toFloat(),size.toFloat())
                    left += size
                }
            }
            strip.draw(x.toFloat())
        }
        val width = edges.right-edges.left
        box(edges.left,0,width,1080,0,0xff542614)
        for (y in 0..1080 step 90) {
            box(edges.left,y,width,86,0,0xff99502b)
            box(edges.left,y,width,6,0,0xffca7f43)
            box(edges.left,y+76,width,10,0,0xff743b21)
        }
        box(edges.left,195,width,690,0,0xff482414)
        box(edges.left,206,width,668,0,0xffffc457)
        box(edges.left,217,width,646,0,0xff135849)
        val pieces = listOf("blue","red","blue","chance","blue","event","blue","bonus")
        val count = width / 100
        for (i in 0 until count) {
            val x = edges.left + (2*i+1)*width/(2*count)
            for (y in intArrayOf(268,812)) {
                c.save()
                c.clipPath(Path().apply { addCircle(x.toFloat(),y.toFloat(),31f,Path.Direction.CW) })
                image(pieces[if (y==268) i%8 else (count-1-i)%8],x,y,64)
                c.restore()
            }
        }
        val board = values.getValue("board")
        if (board < 6) {
            box(64,311,616,458,18,0xff5c301c)
            box(69,316,606,448,14,0xffffcc66)
            image(if (board == 0) "jungle" else "land$board",372,540,576,432)
        }
        val center = if (board < 6) 943 else 620
        image(if (board == 0) "boardName" else "name$board",center,434,460,189)
        text("TURN",center,611,64)
        text("${values.getValue("turn")} OF ${values.getValue("total")}",center,701,60)
        for (i in 0..3) {
            val x = if (i%2==0) 320 else 920
            val y = if (i<2) 98 else 982
            box(x-288,y-78,576,156,40,0xfff5b551)
            box(x-281,y-71,562,142,34,0xff3e2119)
            c.save()
            c.clipPath(Path().apply { addCircle(x-206f,y.toFloat(),60f,Path.Direction.CW) })
            image("face"+values.getValue("face$i"),x-206,y,120)
            c.restore()
            val stars = values.getValue("stars$i").toString()
            val coins = values.getValue("coins$i").toString()
            val strip = PageStrip(c,ink)
            var cursor = 0f
            fun amount(icon: String, n: String) {
                strip.tile(art.getValue(icon),cursor,y-32f,64f,64f)
                cursor += 72
                for (ch in n) {
                    strip.tile(art.getValue(ch.toString()),cursor,y-22f,44f,44f)
                    cursor += 44
                }
            }
            amount("star",stars)
            cursor += 26
            amount("coin",coins)
            strip.draw(x+65f)
        }
    }
}
