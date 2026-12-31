package com.joeysretro.joey64.companion

import android.graphics.*
import java.nio.ByteBuffer
import java.nio.ByteOrder

internal object SmashStage {
    // The Japanese title projects a bottom-up I4 texture on a tilted quad.
    // Keep it in the same coordinate system as the other title sprites.
    fun titleSeal(source: Bitmap): Bitmap {
        require(source.width == 80 && source.height == 37)
        val output = Bitmap.createBitmap(86, 54, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        canvas.translate(43f, 27f)
        canvas.rotate(-16f)
        canvas.scale(1f, -1f)
        canvas.drawBitmap(source, null, RectF(-39f,-15f,39f,15f), Paint(Paint.FILTER_BITMAP_FLAG))
        return output
    }

    const val STAGE_BYTES = 158928

    /** 44 RGBA16 strips. The extra scanline in each full strip overlaps the next strip. */
    fun stage(decodedBank: ByteBuffer): Bitmap {
        val bank = decodedBank.duplicate().order(ByteOrder.BIG_ENDIAN)
        require(bank.limit() == STAGE_BYTES)
        val pixels = IntArray(300*220)
        for (y in 0 until 220) {
            val row = y % 5
            val start = 8 + (y/5)*3608 + row*600
            for (x in 0 until 300) {
                val raw = bank.getShort(start + 2*(x xor ((row and 1)*2))).toInt()
                val rgb = ((raw and 0xf800) shl 8) or ((raw and 0x7c0) shl 5) or ((raw and 62) shl 2)
                pixels[y*300+x] = -0x1000000 or rgb or ((rgb ushr 5) and 0x070707)
            }
        }
        return Bitmap.createBitmap(pixels, 300, 220, Bitmap.Config.ARGB_8888)
    }

    // The two fire frames used together by the title and its watermark.
    fun background(c: Canvas, art: Map<String, Bitmap>) {
        val pen = Paint(Paint.FILTER_BITMAP_FLAG)
        pen.shader = LinearGradient(0f, 0f, 0f, 1080f, 0xffad4a39.toInt(), 0xffffdaa0.toInt(), Shader.TileMode.CLAMP)
        c.drawRect(-340f, 0f, 1580f, 1080f, pen)
        pen.shader = null
        for (frame in listOf("fire25", "fire13")) {
            c.drawBitmap(art.getValue(frame), null, RectF(-340f, -504f, 1580f, 1416f), pen)
        }
        pen.alpha = 68
        c.drawBitmap(art.getValue("cross"), null, RectF(764f, -80f, 1276f, 416f), pen)
    }

    // Only the target practice courses use stage 17 + fighter slot. Other
    // matches reuse the same RAM for unrelated data, so validate it here.
    fun validTargets(v: Map<String,Int>): Boolean =
        v["scene"] == 53 && v["battle"] == 2 && v["rule"] == 5 &&
            v["stage"] in 17..28 && v["id0"] == v.getValue("stage")-17 &&
            v["type0"] == 0 && v["cpus"] == 0 && v["targetCount"] in 0..10 &&
            v["targetTicks"] in 0 until 360000

    fun validPlatforms(v: Map<String,Int>): Boolean =
        v["scene"] == 53 && v["battle"] == 2 && v["rule"] == 5 &&
            v["stage"] in 29..40 && v["id0"] == v.getValue("stage")-29 &&
            v["type0"] == 0 && v["cpus"] == 0 && v["platformCount"] in 0..10 &&
            when (v["minutes"]) {
                2 -> v["ticks"] in 0..7200 && v["targetTicks"] == 7200-v.getValue("ticks")
                100 -> v["targetTicks"] in 0 until 360000
                else -> false
            }

    // The fighter object moves between characters, but the first model slot
    // points back to its owner. Never follow these pointers in another scene.
    fun validRace(v: Map<String,Int>): Boolean {
        if (v["scene"] != 1 || v["battle"] != 5 || v["rule"] != 9 || v["stage"] != 15 ||
            v["type0"] != 0 || v["cpus"] != 3 || v["minutes"] != 1 ||
            v["ticks"] !in 0..3600 || v["targetTicks"] != 3600-v.getValue("ticks")) return false
        val fighter = v["fighter"] ?: return false
        if (fighter !in 0x80000000.toInt()..0x807ffff8.toInt() || fighter and 7 != 0 ||
            fighter != v["modelOwner"]) return false
        val x = Float.fromBits(v["raceX"] ?: return false)
        val y = Float.fromBits(v["raceY"] ?: return false)
        return x in -7500f..7200f && y in -7200f..7200f
    }

    fun raceTime(ticks: Int) = targetTime((ticks+59)/60*60).take(5)

    // Course collision surfaces in world coordinates. Leave the gaps open
    // so jumps and falls can be drawn directly, even between two floors.
    private fun mapX(x: Float) = 682f+x*.061f
    private fun mapY(y: Float) = 607f-y*.047f
    private val floors = listOf(
        intArrayOf(-7500,4650,4500,4650,4500,5550,4800,5550),
        intArrayOf(-4800,2400,6900,1814),
        intArrayOf(-7500,-1200,4500,-1200,4500,-300,4800,-300),
        intArrayOf(-5100,-3000,-4800,-3000,-4800,-3900,7200,-3900),
        intArrayOf(-7200,-7200,6900,-7200)
    )

    fun race(c: Canvas, art: Map<String,Bitmap>, values: Map<String,Int>) {
        val pen = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        fun tile(name: String, x: Float, y: Float, w: Float, h: Float) {
            c.drawBitmap(art.getValue(name), null, RectF(x,y,x+w,y+h), pen)
        }
        for (i in -3..2) {
            val x = 620f+384*i
            for (j in 0..2) tile("raceWall",x,384f*j,384f,384f)
            tile("raceTrim",x,-56f,384f,192f)
            tile("raceTrim",x,928f,384f,192f)
        }
        pen.color = 0x9e060516.toInt()
        c.drawRect(-340f,0f,1580f,1080f,pen)
        pen.color = Color.WHITE
        var at = 0f
        val clock = PageStrip(c,pen)
        val scale = 138f/art.getValue("0").width
        for (ch in raceTime(values.getValue("ticks"))) {
            val digit = art.getValue(ch.toString())
            val span = if (ch == ':') 72f else 138f
            val w = digit.width*scale
            val h = digit.height*scale
            clock.tile(digit,at+(span-w)/2,209f-h/2,w,h)
            at += span+15
        }
        clock.draw(620f)
        for (floor in floors) {
            val line = Path()
            line.moveTo(mapX(floor[0].toFloat()),mapY(floor[1].toFloat()))
            for (i in 2 until floor.size step 2)
                line.lineTo(mapX(floor[i].toFloat()),mapY(floor[i+1].toFloat()))
            pen.style = Paint.Style.STROKE
            pen.strokeCap = Paint.Cap.SQUARE
            pen.strokeWidth = 23f
            pen.color = 0xff0a0819.toInt()
            c.drawPath(line,pen)
            pen.strokeWidth = 11f
            pen.color = 0xff45ffe6.toInt()
            c.drawPath(line,pen)
        }
        pen.style = Paint.Style.FILL
        c.save()
        c.scale(1f,-1f)
        for (i in 0..4) tile("floor"+(i+1),61f,-961f+i*138,91f,91f)
        c.restore()
        tile("raceExit",1000f,830f,106f,106f)
        val x = mapX(Float.fromBits(values.getValue("raceX")))
        val y = mapY(Float.fromBits(values.getValue("raceY")))-27f
        pen.color = Color.BLACK
        c.drawCircle(x,y,33f,pen)
        pen.color = Color.WHITE
        c.drawCircle(x,y,27f,pen)
        pen.color = 0xffff2820.toInt()
        c.drawCircle(x,y,20f,pen)
    }


    fun targetTime(ticks: Int): String {
        fun pair(n: Int) = n.toString().padStart(2,'0')
        return pair(ticks/3600)+":"+pair(ticks/60%60)+":"+pair(ticks%60*100/60)
    }

    fun targets(c: Canvas, art: Map<String,Bitmap>, values: Map<String,Int>, platforms: Boolean = false) {
        val pen = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val backdrop = art.getValue("targetsBackdrop")
        val scale = maxOf(c.clipBounds.width().toFloat()/backdrop.width,1080f/backdrop.height)
        val w = backdrop.width*scale/2
        val h = backdrop.height*scale/2
        c.drawBitmap(backdrop,null,RectF(620f-w,540f-h,620f+w,540f+h),pen)
        val target = art.getValue(if (platforms) "platform" else "target")
        val count = values.getValue(if (platforms) "platformCount" else "targetCount")
        repeat(count) { i ->
            val x = 620f+(i%5-2)*222f
            val y = 207f+i/5*237f
            c.drawCenteredImage(target,null,x,y-93f,186f,186f,pen)
        }
        var x = 0f
        val strip = PageStrip(c,pen)
        val clock = if (platforms && values["minutes"] == 2) "ticks" else "targetTicks"
        targetTime(values.getValue(clock)).forEachIndexed { i, ch ->
            val digit = art.getValue(ch.toString())
            val width = when {
                ch==':' -> 72f
                i>5 -> 108f
                else -> 145f
            }
            val unit = width / (if (ch==':') 6f else 12f)
            val half = unit*digit.height/2
            val inset = (width-unit*digit.width)/2
            strip.tile(digit,x+inset,803f-half,unit*digit.width,half*2)
            x += width+12f
        }
        strip.draw(620f)
    }

    fun draw(c: Canvas, art: Map<String, Bitmap>, values: Map<String, Int>) {
        val pen = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val stage = art["@level"] ?: art["arena"+values.getValue("stage")]
        if (stage != null) {
            val width = maxOf(c.clipBounds.width().toFloat(), 1080f*stage.width/stage.height)
            val height = width*stage.height/stage.width
            c.drawBitmap(stage, null, RectF(620f-width/2, 540f-height/2, 620f+width/2, 540f+height/2), pen)
        } else {
            pen.shader = BitmapShader(art.getValue("stone"), Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
            c.drawRect(-340f, 0f, 1580f, 1080f, pen)
        }
        pen.shader = LinearGradient(0f, 0f, 0f, 245f, 0xc3090913.toInt(), 0x00090913, Shader.TileMode.CLAMP)
        c.drawRect(-340f, 0f, 1580f, 580f, pen)
        pen.shader = LinearGradient(0f, 410f, 0f, 860f, 0x00070511, 0xf7080711.toInt(), Shader.TileMode.CLAMP)
        c.drawRect(-340f, 410f, 1580f, 1080f, pen)
        pen.shader = null

        fun picture(key: String, x: Float, y: Float, height: Float) {
            val image = art.getValue(key)
            val dx = height*image.width/image.height/2
            pen.alpha = 255
            c.drawCenteredImage(image,null,x,y-height/2,dx*2,height,pen)
        }
        val strip = PageStrip(c,pen)
        fun label(text: String, x: Float, y: Float, h: Float, limit: Float, paired: Boolean = false) {
            fun glyph(ch: Char) = if (ch.isDigit()) "hit$ch" else ch.toString()
            fun width(ch: Char) = if (ch == ' ') .35f else art.getValue(glyph(ch)).let { it.width.toFloat()/it.height }
            val units = text.fold(0f) { total, ch -> total+width(ch)+.13f }-.13f
            val height = minOf(h, limit/units)
            var left = x - units*height/2
            for (ch in text) {
                val span = width(ch)*height
                if (ch != ' ') strip.tile(art.getValue(glyph(ch)),left,y-height/2,span,height)
                left += span+.13f*height
            }
            if (!paired) strip.draw(x)
        }
        val active = (0..3).filter { values.getValue("type$it") in 0..1 }
        val colors = intArrayOf(0xffe83936.toInt(), 0xff428bec.toInt(), 0xffffd635.toInt(), 0xff45c453.toInt())
        if (active.isEmpty()) return
        val spacing = minOf(486f, 1210f/active.size)
        val width = spacing*.89f
        // A cartridge with more fighters brings a square portrait for each of them.
        val faces = "face0" in art
        val h = if (faces) minOf(width*.94f, 256f) else minOf(width*31/45, 256f)
        val plate = if (faces) h*1.06f else width
        val damage = active.associateWith { i ->
            if (values.getValue("id$i") == 12) emptyList()
            else values.getValue("damage$i").toString().map { "hit$it" } + "%"
        }
        fun span(keys: List<String>) = keys.sumOf { art.getValue(it).width }
        val scale = minOf(6.3f, width/maxOf(1, damage.values.maxOf { span(it) }))
        val lift = when (values.getValue("display")) {
            17, 19, 37, 89 -> 0f
            else -> 82f
        }
        active.forEachIndexed { index, i ->
            val x = 620f + (index-(active.size-1)/2f)*spacing
            val id = values.getValue("id$i")
            val dx = if (faces) h/2 else h*45f/62f
            pen.color = 0xee100a19.toInt()
            c.drawOval(x-plate/2, 564f-lift, x+plate/2, 634f-lift, pen)
            pen.color = colors[i]
            c.drawOval(x-plate/2, 547f-lift, x+plate/2, 617f-lift, pen)
            pen.color = 0xf10a0913.toInt()
            c.drawRect(x-dx, 501f-lift-h, x+dx, 580f-lift, pen)
            label(if (!faces && id>12 || values.getValue("type$i")==0) "${i+1}P" else "CPU ${i+1}", x, 541f-lift-h, 43f, width)
            if ("face$id" in art) picture("face$id", x, 580f-lift-h/2, h)
            else when (id) {
                in 0..11 -> picture("card$id", x, 580f-lift-h/2, h)
                12 -> label("BOSS", x, 580f-lift-h/2, 55f, width)
                else -> label("CPU", x, 580f-lift-h/2, 52f, width)
            }
            val keys = damage.getValue(i)
            var edge = x-span(keys)*scale/2
            for (key in keys) {
                val image = art.getValue(key)
                val advance = image.width*scale
                val height = image.height*scale
                strip.tile(image,edge,718f-lift-height/2,advance,height)
                edge += advance
            }
            strip.draw(x)
            fun tally(key: String, field: String, y: Float) {
                val number = values.getValue(field+i).toString()
                val word = if (key=="KOs") 84f else 134f
                val n = minOf(width-word-20f, number.length*53f)
                label(key, x-(n+20f)/2, y, 31f, word, paired=true)
                label(number, x+(word+20f)/2, y, 58f, n, paired=true)
                strip.draw(x)
            }
            when (values.getValue("show$i")) {
                17 -> {
                    tally("KOs", "kos", 861f-lift)
                    tally("FALLS", "falls", 982f-lift)
                }
                // A stock match may run a clock as well.
                18, 19, 89 -> tally("LIVES", "left", 905f-lift)
            }
        }
    }
}
