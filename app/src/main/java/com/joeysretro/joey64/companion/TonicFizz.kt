package com.joeysretro.joey64.companion

import android.graphics.*

internal object TonicFizz {
    private const val purple = 0xff34104a.toInt()
    private const val ink = 0xff1a092a.toInt()
    private const val lime = 0xffbaec43.toInt()

    /** The level running by the first four letters of its own name, in the order of the game's totals. */
    private val levels = listOf("tota","sud0","cave","caro","nort","leca","cock","pyra","marm")
        .map { it.fold(0) { word,ch -> word*256+ch.code } }

    private fun soda(c: Canvas,p: Paint) {
        p.shader = LinearGradient(0f,0f,0f,1080f,0xfffdce32.toInt(),0xfff74828.toInt(),Shader.TileMode.CLAMP)
        c.drawRect(-340f,0f,1580f,1080f,p)
        p.shader = null
        val rng = kotlin.random.Random(95)
        repeat(175) {
            val x = rng.nextFloat()*1920f-340f
            val y = rng.nextFloat()*1080f
            val r = 6f+rng.nextFloat()*43f
            p.color = 0x35ffffff
            c.drawCircle(x,y,r,p)
            p.style = Paint.Style.STROKE
            p.strokeWidth = r*.07f
            p.color = 0x99fff9ab.toInt()
            c.drawCircle(x,y,r,p)
            p.style = Paint.Style.FILL
            p.color = 0xcaffffeb.toInt()
            c.drawCircle(x-r*.42f,y-r*.45f,r*.17f,p)
        }
    }

    private fun rim(c: Canvas,p: Paint,y: Float,w: Float) {
        p.color = ink
        c.drawRect(610f-w,y-37f,630f+w,y+37f,p)
        p.shader = LinearGradient(0f,y-29f,0f,y+29f,Color.WHITE,0xff55517f.toInt(),Shader.TileMode.CLAMP)
        c.drawRect(620f-w,y-29f,620f+w,y+29f,p)
        p.shader = null
        p.color = 0xffbaf0ff.toInt()
        c.drawRect(620f-w,y+16f,620f+w,y+21f,p)
    }

    fun title(c: Canvas,mark: Bitmap) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        soda(c,p)
        p.color = ink
        c.drawRect(28f,89f,1212f,991f,p)
        p.color = Color.WHITE
        c.drawBitmap(mark,null,RectF(40f,105f,1200f,975f),p)
        rim(c,p,68f,596f)
        rim(c,p,1012f,596f)
    }

    fun draw(c: Canvas,art: Map<String,Bitmap>,values: Map<String,Int>) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        soda(c,p)
        p.color = ink
        c.drawRect(79f,75f,1161f,1005f,p)
        p.shader = RadialGradient(620f,402f,710f,
            intArrayOf(0xff98257d.toInt(),0xff641688.toInt(),purple),
            floatArrayOf(0f,.63f,1f),Shader.TileMode.CLAMP)
        c.drawRect(92f,75f,1148f,1005f,p)
        p.shader = null
        rim(c,p,63f,559f)
        rim(c,p,1017f,559f)

        fun numeral(value: Int,x: Float,y: Float,h: Float,pair: Boolean=false) {
            val digits = value.toString().padStart(if (pair) 2 else 1,'0')
            p.color = Color.WHITE
            val row = PageStrip(c,p)
            for ((i,ch) in digits.withIndex()) {
                row.tile(art.getValue(ch.toString()),i*h*.87f,y-h/2,h,h)
            }
            row.draw(x)
        }
        fun disk(x: Float,y: Float,r: Float) {
            p.color = ink
            c.drawCircle(x,y,r,p)
            p.color = lime
            c.drawCircle(x,y,r-10f,p)
            p.color = purple
            c.drawCircle(x,y,r-21f,p)
        }
        val level = levels.indexOf(values.getValue("level"))
        // Only the slope is raced against a clock; the other levels have the two counters in the middle.
        val race = level==0 && values.getValue("target")==95000
        c.save()
        if (!race) c.scale(1.1f,1.1f,620f,-1572f)
        for ((x,key) in listOf(372f to "life",868f to "swirl")) {
            disk(x,285f,164f)
            val w = if (key=="life") 71f else 132f
            p.color = Color.WHITE
            val icon = art.getValue(key)
            val start = PageInk.start(icon,x,2*w)
            c.drawBitmap(icon,null,RectF(start,153f,start+2*w,417f),p)
        }
        numeral(values.getValue("lives"),372f,520f,123f)
        val found = values.getValue("swirls$level")
        val fraction = PageStrip(c,p)
        var offset = 0f
        fun append(value: Int) {
            for (digit in value.toString()) {
                fraction.tile(art.getValue(digit.toString()),offset,473f,95f,95f)
                offset += 82.65f
            }
        }
        append(found)
        val slash = offset + 39f
        offset += 67f
        append(20)
        val shift = fraction.shift(868f) // before the row is drawn: drawing empties it
        fraction.draw(868f)
        c.save()
        c.translate(shift+slash-869f,0f)
        p.color = lime
        c.drawPath(Path().apply {
            moveTo(840f,561f)
            lineTo(881f,476f)
            lineTo(898f,476f)
            lineTo(857f,561f)
            close()
        },p)

        c.restore()
        c.restore()
        if (!race) return

        fun clock(y: Float,t: Int) {
            p.color = ink
            c.drawRect(227f,y-79f,1102f,y+79f,p)
            disk(224f,y,86f)
            if (y<800f) {
                c.save()
                c.translate(224f,y)
                c.scale(.84f,.84f)
                c.translate(-224f,-y)
                p.color = Color.WHITE
                c.drawRect(185f,y-49f,194f,y+50f,p)
                for (i in 0..3) for (j in 0..2) {
                    p.color = if ((i+j)%2==0) Color.WHITE else Color.BLACK
                    c.drawRect(194f+i*17,y-49f+j*17,211f+i*17,y-32f+j*17,p)
                }
                c.restore()
            } else {
                p.color = lime
                c.drawRect(208f,y-58f,240f,y-39f,p)
                c.drawCircle(224f,y+6f,48f,p)
                p.color = ink
                c.drawCircle(224f,y+6f,39f,p)
                p.color = Color.WHITE
                c.drawRect(220f,y-23f,228f,y+9f,p)
                c.drawRect(224f,y+1f,247f,y+9f,p)
            }
            numeral(t/6000,451f,y,122f,true)
            numeral(t/100%60,711f,y,122f,true)
            numeral(t%100,971f,y,122f,true)
            p.color = lime
            c.drawCircle(581f,y-25f,10f,p)
            c.drawCircle(581f,y+20f,10f,p)
            c.drawCircle(841f,y+30f,10f,p)
        }
        clock(681f,values.getValue("goal"))
        clock(871f,values.getValue("time"))
    }
}




