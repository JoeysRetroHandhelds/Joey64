package com.joeysretro.joey64.companion

import android.graphics.*

/** The thirty cut-outs follow the HUD clockwise from the upper left. */
internal object FruitBook {
    fun draw(c: Canvas, art: Map<String, Bitmap>, values: Map<String, Int>) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        fun color(rgb: Int): Paint {
            paint.color = rgb or 0xff000000.toInt()
            return paint
        }
        fun poly(rgb: Int, vararg points: Int) {
            val p = Path()
            p.moveTo(points[0].toFloat(), points[1].toFloat())
            for (i in 2 until points.size step 2) p.lineTo(points[i].toFloat(), points[i+1].toFloat())
            p.close()
            c.drawPath(p, color(rgb))
        }
        fun picture(key: String, x: Float, y: Float, height: Float) {
            val tile = art.getValue(key)
            val w = height * tile.width / tile.height
            c.drawCenteredImage(tile,null,x,y-height/2,w,height,paint)
        }
        fun label(text: String, x: Float, y: Float, height: Float, width: Float, rgb: Int) {
            fun aspect(ch: Char) = if (ch == ' ') .45f else art.getValue(ch.toString()).run { this.width.toFloat()/this.height }
            val units = text.fold(-.06f) { sum, ch -> sum + aspect(ch) + .06f }
            val size = minOf(height, width/units)
            val strip = PageStrip(c,paint)
            var left = 0f
            paint.colorFilter = PorterDuffColorFilter(rgb or 0xff000000.toInt(), PorterDuff.Mode.SRC_IN)
            for (ch in text) {
                val w = aspect(ch)*size
                if (ch != ' ') strip.tile(art.getValue(ch.toString()),left,y-size/2,w,size)
                left += w + size*.06f
            }
            strip.draw(x)
            paint.colorFilter = null
        }

        // Checked cloth and rounded stacks of pages beneath the two leaves.
        val edge = c.clipBounds
        for (i in edge.left/54-1..edge.right/54) {
            for (j in 0..19) {
                val x = i*54f
                val y = j*54f
                c.drawRect(x,y,x+54,y+54,color(when ((i and 1)+(j and 1)) {
                    0 -> 0x27655c
                    1 -> 0x337d6e
                    else -> 0x45917b
                }))
            }
        }
        fun leaves(offset: Float, width: Float, rgb: Int) {
            for (side in listOf(-1f,1f)) {
                val x = 620 + side*width
                val p = Path()
                p.moveTo(620f, 122+offset)
                p.quadTo(620+side*260, 30+offset, x, 92+offset)
                p.lineTo(x, 958+offset)
                p.quadTo(620+side*280, 911+offset, 620f, 993+offset)
                p.close()
                c.drawPath(p, color(rgb))
            }
        }
        leaves(63f,610f,0x153b38)
        leaves(47f,608f,0x7e2531)
        leaves(34f,608f,0xd44735)
        for (i in 5 downTo 0) leaves(i*5f,584f+i*2,if (i%2==0) 0xffefbf else 0xc59761)
        poly(0xeac997,594,114,620,122,646,114,646,985,620,993,594,985)
        poly(0xbc874d,614,121,620,122,626,121,626,991,620,993,614,991)

        // Each leaf has its own clear margin inside the fruit border.
        label("FRUIT EATEN",369f,270f,37f,360f,0xa12e30)
        poly(0x96dcef,181,347,369,319,557,347,557,720,181,720)
        poly(0x67bfb8,181,530,251,455,372,551,450,419,557,532,557,720,181,720)
        poly(0x2f8b68,181,591,263,502,405,606,557,538,557,720,181,720)
        poly(0xd59743,249,622,280,491,321,490,342,622)
        poly(0x97532c,280,491,298,549,281,622,249,622)
        poly(0xc14225,209,443,267,368,341,394,380,484,313,535,225,520)
        poly(0xff8129,209,443,267,368,341,394,306,467,225,520)
        poly(0xffbd38,267,368,341,394,306,467)
        picture("tree",465f,468f,118f)
        poly(0x86bb30,181,630,347,589,557,623,557,720,181,720)
        poly(0xffdb4d,181,697,346,614,522,634,392,662,557,699,557,720,181,720)
        picture("egg",319f,611f,72f)
        picture("egg",416f,599f,89f)
        label(values.getValue("eaten").toString()+" OF 30",369f,789f,62f,356f,0xa12e30)

        label("MOOD POINTS",871f,270f,37f,360f,0xa12e30)
        val rows = listOf("FRUIT" to "fruit", "ENEMIES" to "enemies", "COINS" to "coins", "MELONS" to "melonPts")
        for ((i,row) in rows.withIndex()) {
            val y = 382f+126*i
            for (j in 0..22) c.drawCircle(684f+j*17,y+56,2.7f,color(0xc9a465))
            label(row.first,780f,y,32f,194f,0x653926)
            label(values.getValue(row.second).toString(),979f,y,47f,161f,0x27603c)
        }
        for (i in 0 until 30) {
            val x = when (i) {
                in 0..9 -> if (i < 5) 106f+102*i else 726f+102*(i-5)
                in 10..14 -> 1141f
                in 15..24 -> if (i < 20) 1134f-102*(i-15) else 514f-102*(i-20)
                else -> 99f
            }
            val y = when (i) {
                in 0..9 -> 154f
                in 10..14 -> 266f+129*(i-10)
                in 15..24 -> 884f
                else -> 782f-129*(i-25)
            }
            val filled = i < values.getValue("eaten")
            val key = if (filled) "fruit"+values.getValue("slot$i") else "empty"
            picture(key, x, y, if (filled) 76f else 65f)
        }
    }
}
