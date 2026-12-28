package com.joeysretro.joey64.companion

import android.graphics.*

/** The flight school's three instruments. All scales start at lower left. */
internal object FlightDeck {
    private const val INK = 0xff0a2038.toInt()
    private const val SILVER = 0xffbdd5e3.toInt()
    private const val GOLD = 0xffffd95c.toInt()

    private class Panel(val c: Canvas, val art: Map<String,Bitmap>, val prefix: String) {
        val p = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        fun sprite(key: String) = art.getValue(prefix+key)
        fun image(b: Bitmap, x: Float, y: Float, w: Float, h: Float) {
            c.drawBitmap(b,null,RectF(x-w/2,y-h/2,x+w/2,y+h/2),p)
        }
        fun sky() {
            val edges = c.clipBounds
            val w = maxOf(1448f, (edges.right-edges.left).toFloat())
            image(sprite("sky"),620f,540f,w,w*239/320)
        }
        fun word(text: String, y: Float, h: Float, gap: Float = h*.08f) {
            // The font strips include a blank column and extra padding around I and 1.
            val cell = h / if (text.first().isDigit()) 12f else 14f
            val widths = text.map {
                if (it==' ') h*.32f else cell*((if (it.isDigit()) 10 else 8) - (if (it=='I' || it=='1') 2 else 0))
            }
            var x = -(widths.sum()+gap*(text.length-1))/2
            text.forEachIndexed { i,ch ->
                val w = widths[i]
                if (ch!=' ') {
                    val glyph = sprite(ch.toString())
                    val left = if (ch=='I' || ch=='1') x-cell else x
                    val right = left+glyph.width*cell
                    c.drawBitmap(glyph,null,RectF(left,y-h/2,right,y-h/2+glyph.height*cell),p)
                }
                x += w+gap
            }
        }
        fun wings(span: Float, base: Float) {
            for (side in listOf(-1f,1f)) {
                c.save()
                c.scale(side,1f)
                repeat(4) { i ->
                    val x = span-40*i
                    val y = base+i*29
                    val wing = Path()
                    wing.moveTo(0f,y)
                    wing.lineTo(x,y-68f)
                    wing.lineTo(x-36f,y-34f)
                    wing.lineTo(0f,y+32f)
                    wing.close()
                    p.color = if (i%2==0) 0xff92ebfc.toInt() else 0xffe0ffff.toInt()
                    c.drawPath(wing,p)
                }
                c.restore()
            }
        }
        fun dial(x: Float, y: Float, label: String, number: Int, plane: Bitmap? = null) {
            c.save()
            c.translate(x,y)
            fun disc(r: Float, color: Int) {
                p.color = color
                c.drawCircle(0f,0f,r,p)
            }
            disc(261f,INK)
            disc(255f,SILVER)
            disc(243f,0xff425770.toInt())
            disc(237f,INK)
            disc(231f,0xff133653.toInt())
            val limit = if (plane==null) 1000 else 400
            c.save()
            c.rotate(-125f)
            repeat(51) { i ->
                val major = i%5==0
                p.color = if (major) Color.WHITE else SILVER
                val w = if (major) 4f else 2f
                c.drawRect(-w,-222f,w,if (major) -200f else -211f,p)
                c.rotate(5f)
            }
            c.restore()
            c.save()
            c.rotate(250f*number/limit-125f)
            val needle = Path()
            needle.moveTo(0f,-226f)
            needle.lineTo(17f,-181f)
            needle.lineTo(-17f,-181f)
            needle.close()
            p.color = 0xffff5037.toInt()
            c.drawPath(needle,p)
            c.restore()
            if (plane!=null) {
                image(plane,0f,-105f,132f,90f)
                word(label,-22f,42f)
                word(number.toString(),59f,84f)
                image(sprite("kmh"),0f,147f,126f,56f)
            } else {
                word(label,-78f,41f)
                word(number.toString(),21f,96f)
                image(sprite("metre"),0f,121f,40f,35f)
            }
            c.restore()
        }
    }

    fun title(c: Canvas, art: Map<String,Bitmap>, mark: Bitmap) {
        val panel = Panel(c,art,if ("@title/sky" in art) "@title/" else "")
        with(panel) {
            sky()
            c.save()
            c.translate(620f,0f)
            wings(583f,338f)
            word("PILOTWINGS",126f,136f)
            p.color = INK
            c.drawCircle(0f,350f,124f,p)
            p.color = GOLD
            c.drawCircle(0f,350f,117f,p)
            p.color = INK
            c.drawCircle(0f,350f,110f,p)
            word("64",350f,99f)
            val w = 1110f
            val h = w*mark.height/mark.width
            image(mark,0f,1080f-h/2,w,h)
            c.restore()
        }
    }

    fun draw(c: Canvas, art: Map<String,Bitmap>, values: Map<String,Int>) {
        val plane = when (values.getValue("flying")) {
            0x20000 -> "air0"
            0x40000 -> "air1"
            0x80000 -> "air2"
            else -> return
        }
        with(Panel(c,art,"")) {
            sky()
            c.save()
            c.translate(620f,0f)
            wings(572f,254f)
            c.restore()
            dial(620f,298f,"SPEED",values.getValue("speed"),sprite(plane))
            dial(307f,774f,"SEA LEVEL",values.getValue("sea"))
            dial(933f,774f,"GROUND",values.getValue("ground"))
        }
    }
}
