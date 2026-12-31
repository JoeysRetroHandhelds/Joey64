package com.joeysretro.joey64.companion

import android.graphics.*
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.*

/** Solo mission file. The profile lists the US revision's string indices and difficulty masks. */
internal object PerfectFile {
    fun prepare(decodedBank: ByteBuffer, layout: JSONArray, profile: JSONObject) {
        val bank = decodedBank.duplicate().order(ByteOrder.BIG_ENDIAN)
        val missions = profile.optJSONObject("briefings") ?: JSONObject().also { profile.put("briefings", it) }
        require(layout.length() in 1..32)
        for (i in 0 until layout.length()) {
            val row = layout.getJSONArray(i)
            val key = row.getInt(0).toString()
            val mission = missions.optJSONObject(key) ?: JSONObject().also { missions.put(key, it) }
            var p = bank.getInt(4*row.getInt(2))
            val text = buildString {
                while (true) {
                    require(p in 0 until bank.limit() && length < 64)
                    val ch = bank.get(p++).toInt()
                    if (ch == 0 || ch == 10) break
                    require(ch in 32..126)
                    append(ch.toChar())
                }
            }.trim().uppercase(java.util.Locale.ROOT)
            require(text.isNotBlank())
            val index = row.getInt(1)
            if (index == -1) mission.put("name", text)
            else mission.put("objective$index", text).put("mask$index", row.getInt(3))
        }
    }

    /** Project the front faces of the unanimated title model (12-byte vertices and TRI4). */
    fun logo(decodedBank: ByteBuffer): Bitmap {
        val bank = decodedBank.duplicate().order(ByteOrder.BIG_ENDIAN)
        require(bank.limit() == 66792)
        fun offset(p: Int) = bank.getInt(p) and 0xffffff
        val descriptor = offset(0xfc)
        val verts = offset(descriptor+12)
        val count = bank.getShort(descriptor+16).toInt()
        require(count in 1..1600)
        class Point(val x: Float, val y: Float, val z: Int)
        val vertices = Array(count) { i ->
            val p = verts+12*i
            Point(600f+bank.getShort(p)*.134f, 173f-bank.getShort(p+2)*.134f, bank.getShort(p+4).toInt())
        }
        class Face(val depth: Int, val path: Path, val color: Int)
        val faces = mutableListOf<Face>()
        var first = 0
        var pos = offset(descriptor)
        while (pos <= bank.limit()-8) {
            val op = bank.getInt(pos)
            val arg = bank.getInt(pos+4)
            pos += 8
            when (op ushr 24) {
                0xb8 -> break
                4 -> first = (arg and 0xffffff)/12
                0xb1 -> for (j in 0..3) {
                    val a = vertices[first+((arg ushr (8*j)) and 15)]
                    val b = vertices[first+((arg ushr (8*j+4)) and 15)]
                    val c = vertices[first+((op ushr (4*j)) and 15)]
                    val area = (b.x-a.x)*(c.y-a.y)-(b.y-a.y)*(c.x-a.x)
                    if (area >= -.01f) continue
                    val level = a.z+b.z+c.z
                    val flat = a.z == b.z && b.z == c.z
                    val nx = (b.y-a.y)*(c.z-a.z)-(c.y-a.y)*(b.z-a.z)
                    val ny = (c.x-a.x)*(b.z-a.z)-(b.x-a.x)*(c.z-a.z)
                    val light = (nx*.45f+ny*.89f)/max(1f, sqrt(nx*nx+ny*ny))
                    val color = when {
                        flat && a.z < 0 -> 0xff26324a
                        flat -> 0xff293854
                        light > .38f -> 0xfff5fbff
                        light > -.32f -> 0xff8395ad
                        else -> 0xff65708f
                    }
                    val path = Path().apply {
                        moveTo(a.x, a.y)
                        lineTo(b.x, b.y)
                        lineTo(c.x, c.y)
                        close()
                    }
                    faces.add(Face(level, path, color.toInt()))
                }
            }
        }
        require(faces.isNotEmpty())
        val image = Bitmap.createBitmap(1200, 370, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(image)
        val ink = Paint(Paint.ANTI_ALIAS_FLAG)
        for (face in faces.sortedBy { it.depth }) {
            ink.color = face.color
            ink.style = Paint.Style.FILL_AND_STROKE
            ink.strokeWidth = 1.1f
            canvas.drawPath(face.path, ink)
        }
        return image
    }

    fun background(c: Canvas, art: Map<String, Bitmap>) {
        val ink = Paint(Paint.ANTI_ALIAS_FLAG)
        ink.shader = LinearGradient(0f, 0f, 0f, 1080f, 0xff072b53.toInt(), 0xff010717.toInt(), Shader.TileMode.CLAMP)
        c.drawRect(-340f, 0f, 1580f, 1080f, ink)
        ink.shader = null
        ink.color = 0x18039cfe
        for (i in -340..1580 step 48) c.drawRect(i.toFloat(), 0f, i+1f, 1080f, ink)
        for (j in 0..1080 step 48) c.drawRect(-340f, j.toFloat(), 1580f, j+1f, ink)
        ink.style = Paint.Style.STROKE
        for (i in 0..13) {
            val path = Path().apply {
                moveTo(-345f, 645f+i*10)
                quadTo(590f, 485f-i*21, 1585f, 64f+i*9)
            }
            ink.strokeWidth = if (i==2) 3f else 1.5f
            ink.color = if (i==2) 0x4506c7ff else 0x2500aaf9
            c.drawPath(path, ink)
        }
    }

    fun draw(c: Canvas, art: Map<String, Bitmap>, values: Map<String, Int>, spec: JSONObject) {
        background(c, art)
        val pen = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        fun bar(x: Float, y: Float, w: Float, h: Float, color: Long) {
            pen.color = color.toInt()
            c.drawRect(x, y, x+w, y+h, pen)
        }
        fun size(ch: Char): Float = when(ch) {
            ' ' -> .48f
            '.', '\'' -> .36f
            '-' -> .68f
            else -> art.getValue(ch.toString()).let { it.width.toFloat()/it.height }
        }
        fun units(s: String) = s.fold(0f) { sum, ch -> sum+size(ch)+.08f } - .08f
        fun text(s: String, x: Float, y: Float, h: Float, limit: Float, rgb: Long, centered: Boolean = false) {
            val units = units(s)
            val height = min(h, limit/units)
            val strip = if (centered) PageStrip(c,pen) else null
            var left = if (centered) 0f else x
            pen.alpha = 255
            pen.colorFilter = PorterDuffColorFilter(rgb.toInt(), PorterDuff.Mode.SRC_IN)
            for (ch in s) {
                val w = size(ch)*height
                if (ch != ' ') {
                    val pic = art.getValue(ch.toString())
                    val dy = w*pic.height/pic.width
                    val top = when (ch) {
                        '.' -> y+height/2-dy
                        '\'' -> y-height/2
                        else -> y-dy/2
                    }
                    if (strip != null) strip.tile(pic,left,top,w,dy)
                    else c.drawBitmap(pic, null, RectF(left, top, left+w, top+dy), pen)
                }
                left += w+.08f*height
            }
            strip?.draw(x)
            pen.colorFilter = null
        }
        val white = 0xfff3fbff
        val cyan = 0xff4ae5fe
        if (values["@versus"] == 1) {
            val count = values.getValue("players")
            fun label(name: String) = Versus.label(values, name)
            text(label("sim"), 620f, 80f, 50f, 1100f, cyan, true)
            text(label("challenge"), 620f, 188f, 94f, 1110f, white, true)
            bar(50f, 281f, 1140f, 4f, cyan)
            text(label("kills"), 720f, 340f, 44f, 260f, cyan, true)
            text(label("deaths"), 1010f, 340f, 44f, 260f, cyan, true)
            for (i in 0 until count) {
                val y = 401f + 156f*i
                bar(50f, y, 1140f, 136f, if (i%2 == 0) 0xb00a4070 else 0x740a4070)
                bar(50f, y, 12f, 136f, cyan)
                text(label("name${i}_"), 109f, y+68, 68f, 455f, white)
                text(values.getValue("k$i").toString(), 720f, y+68, 87f, 245f, white, true)
                text(values.getValue("d$i").toString(), 1010f, y+68, 87f, 245f, white, true)
            }
            return
        }
        val info = spec.getJSONObject("briefings").getJSONObject(values.getValue("stage").toString())
        val yellow = 0xffffdd46
        bar(-340f, 24f, 1920f, 146f, 0xb2081839)
        bar(-340f, 168f, 1920f, 3f, 0xff13b0ed)
        text("MISSION STATUS", 60f, 60f, 30f, 650f, cyan)
        text(info.getString("name"), 58f, 120f, 62f, 1115f, white)
        val mask = 1 shl (values.getValue("difficulty") ushr 1)
        val goals = (0..5).filter { info.optInt("mask$it", 0) and mask != 0 }
        val step = min(208f, 642f/max(1,goals.size))
        val rowHeight = min(36f, 1024f/(goals.maxOfOrNull { units(info.getString("objective$it")) } ?: 1f))
        val start = 506f - step*(goals.size-1)/2
        goals.forEachIndexed { n, i ->
            val y = start+step*n
            val status = values.getValue("status$i")
            val color = when (status) { 1 -> 0xff71ff9f; 2 -> 0xffff6a74; else -> yellow }
            val word = when (status) { 1 -> "COMPLETE"; 2 -> "FAILED"; else -> "INCOMPLETE" }
            bar(61f, y-34f, 64f, 64f, 0xc6075485)
            text((n+1).toString(), 93f, y-2f, 45f, 52f, cyan, true)
            text(info.getString("objective$i"), 154f, y-22f, rowHeight, 1024f, white)
            text(word, 154f, y+26f, 28f, 370f, color)
            if (n < goals.lastIndex) bar(61f, y+step/2, 1118f, 2f, 0x80379ad5)
        }
        bar(-340f, 853f, 1920f, 227f, 0xd7081738)
        bar(-340f, 853f, 1920f, 3f, 0xff13b0ed)
        val capacity = values.getValue("capacity")
        val clip = values.getValue("clip")
        val spare = values["spare"+values.getValue("ammoType")]
        val verified = when (values.getValue("weapon")) {
            3, 4 -> values.getValue("ammoType") == 1
            21 -> values.getValue("ammoType") == 4
            else -> false
        }
        if (verified && capacity == 8 && clip in 0..capacity && spare != null && spare in 0..9999 &&
            values.getValue("hands") and 128 == 0 && values.getValue("switch") == 255) {
            text("AMMO", 190f, 912f, 33f, 236f, cyan, true)
            text(clip.toString(), 190f, 993f, 86f, 236f, white, true)
            text("RESERVE", 1020f, 912f, 33f, 318f, cyan, true)
            text(spare.toString(), 1020f, 993f, 86f, 318f, white, true)
            val count = min(capacity, 30)
            val width = 498f/count
            // Center the visible magazine between the two number fields.
            val start = (308f+861f-(count*width-5f))/2
            for (i in 0 until count) {
                bar(start+i*width, 953f, width-5f, 70f, if (i*capacity < count*clip) 0xff69e38b else 0xff243955)
            }
        } else {
            val complete = goals.count { values.getValue("status$it") == 1 }
            text("$complete OF ${goals.size} COMPLETE", 620f, 960f, 48f, 860f, cyan, true)
        }
    }
}
