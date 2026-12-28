package com.joeysretro.joey64.companion

import android.graphics.*

/** Two weapon windows on the dash of the Rattler. */
internal object ConvoyRadio {
    private const val black = 0xff100e10.toInt()
    private const val amber = 0xffffbe3e.toInt()
    private const val red = 0xffd53915.toInt()

    private fun stripes(c: Canvas, p: Paint) {
        p.color = black
        c.drawRect(-340f,0f,1580f,1080f,p)
        for (i in 0..2) {
            p.color = intArrayOf(amber,0xfff87812.toInt(),red)[i]
            val y = 25f+i*35f
            c.drawRect(-340f,y,1580f,y+28f,p)
            c.drawRect(-340f,1052f-y,1580f,1080f-y,p)
        }
    }

    fun title(c: Canvas, mark: Bitmap) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        stripes(c,p)
        p.color = Color.BLACK
        c.drawRect(-340f,137f,1580f,943f,p)
        val w = 400f*mark.width/mark.height
        c.drawBitmap(mark,null,RectF(620f-w,140f,620f+w,940f),p)
    }

    fun draw(c: Canvas, art: Map<String,Bitmap>, values: Map<String,Int>) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        stripes(c,p)
        fun plate(x: Float, y: Float, w: Float, h: Float, cut: Float, color: Int) {
            p.color = color
            c.drawPath(Path().apply {
                moveTo(x+cut,y)
                lineTo(x+w-cut,y)
                lineTo(x+w,y+cut)
                lineTo(x+w,y+h-cut)
                lineTo(x+w-cut,y+h)
                lineTo(x+cut,y+h)
                lineTo(x,y+h-cut)
                lineTo(x,y+cut)
                close()
            },p)
        }
        p.shader = LinearGradient(0f,150f,0f,930f,0xffb7b0a3.toInt(),0xff51463f.toInt(),Shader.TileMode.CLAMP)
        plate(34f,150f,1172f,780f,60f,Color.WHITE)
        p.shader = null
        plate(49f,165f,1142f,750f,49f,black)
        plate(58f,174f,1124f,732f,44f,0xff382e2b.toInt())
        for (x in listOf(102f,1138f)) for (y in listOf(219f,861f)) {
            p.color = black
            c.drawCircle(x,y,24f,p)
            p.color = 0xffada69a.toInt()
            c.drawCircle(x,y,18f,p)
            p.color = black
            c.drawRect(x-14,y-3,x+14,y+3,p)
        }
        fun window(y: Float, key: String, count: Int) {
            plate(142f,y-141,956f,282f,29f,0xff756156.toInt())
            plate(147f,y-137,946f,270f,25f,black)
            plate(164f,y-120,912f,228f,19f,0xff25182a.toInt())
            p.color = Color.WHITE
            // The second sprite has one extra empty column on the left.
            val left = if (key=="tube") 196f else 180f
            c.drawBitmap(art.getValue(key),null,RectF(left,y-110,left+512,y+82),p)
            p.color = black
            c.drawRect(740f,y-120,758f,y+108,p)
            val digits = count.toString().map { art.getValue("@padded/"+it) }
            val scale = 15f
            var x = 917f-(digits.sumOf { it.width-2 }+digits.size-1)*scale/2
            p.color = Color.WHITE
            for (b in digits) {
                c.drawBitmap(b,null,RectF(x-scale,y-111,x+(b.width-1)*scale,y+99),p)
                x += (b.width-1)*scale
            }
        }
        // The game compacts the object list when the launcher is discarded.
        if (values.getValue("weapon")==0x03000006) {
            window(380f,"tube",values.getValue("ammo"))
            window(700f,"shell",values.getValue("reserve"))
        } else {
            window(540f,"shell",values.getValue("ammo"))
            for (y in listOf(290f,790f)) for (i in 0..16) {
                plate(231f+i*46,y-45,42f,90f,8f,black)
            }
        }
    }
}
