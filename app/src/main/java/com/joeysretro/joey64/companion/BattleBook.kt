package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.Rect
import android.graphics.RectF
import org.json.JSONObject

/** The open book in battle. No enemy data or persistent battle state. */
internal object BattleBook {
    fun active(spec: JSONObject, row: Map<String, Int>) =
        row["mode"] == 8 && spec.optBoolean("battleBook")

    fun stars(count: Int, power: Int): List<Float> {
        if (count !in 1..7 || power !in 0..256 * count) return emptyList()
        return List(count) { (power / 256f - it).coerceIn(0f, 1f) }
    }

    /** The slots in use; a bag that adds room (the page's own "bag") opens the next ten. */
    fun items(row: Map<String, Int>) = (0..if (row["bag"] == 1) 19 else 9).mapNotNull { row["pack$it"]?.takeIf { it != 0 } }

    // Trim sprite borders once, without changing the ordinary book's tiles.
    fun prepare(art: MutableMap<String, Bitmap>) {
        val icons = listOf("jumper", "bright", "hp", "fp", "cash", "points") + ((128..218) + (364..455)).map { "item$it" }
        for (key in icons) {
            val image = art[key] ?: continue
            val box = Rect()
            for (y in 0 until image.height) for (x in 0 until image.width) {
                if (image.getPixel(x, y) ushr 24 != 0) box.union(x, y, x + 1, y + 1)
            }
            if (!box.isEmpty) art["@book/$key"] =
                Bitmap.createBitmap(image, box.left, box.top, box.width(), box.height())
        }
    }

    fun draw(c: Canvas, art: Map<String, Bitmap>, spec: JSONObject, v: Map<String, Int>) {
        val ink = Paint(Paint.ANTI_ALIAS_FLAG)
        val shadow = PorterDuffColorFilter(0x5a301a20, PorterDuff.Mode.SRC_IN)
        val empty = PorterDuffColorFilter(0xffae8053.toInt(), PorterDuff.Mode.SRC_IN)
        fun rect(x: Int, y: Int, end: Int, bottom: Int, color: Long, r: Int = 0) {
            ink.color = color.toInt()
            c.drawRoundRect(x.toFloat(), y.toFloat(), end.toFloat(), bottom.toFloat(), r.toFloat(), r.toFloat(), ink)
        }
        fun shape(color: Long, path: Path.() -> Unit) {
            ink.color = color.toInt()
            c.drawPath(Path().apply(path).apply { close() }, ink)
        }
        fun image(b: Bitmap, x: Float, y: Float, h: Float, soft: Boolean, dim: Boolean = false) {
            val w = h * b.width / b.height
            val dst = RectF(x-w/2, y-h/2, x+w/2, y+h/2)
            ink.isFilterBitmap = soft
            ink.colorFilter = shadow
            dst.offset(2f, 4f)
            c.drawBitmap(b, null, dst, ink)
            dst.offset(-2f, -4f)
            ink.colorFilter = if (dim) empty else null
            c.drawBitmap(b, null, dst, ink)
            ink.colorFilter = null
        }
        fun icon(key: String, x: Int, y: Int, h: Int, dim: Boolean = false) {
            art["@book/$key"]?.let { image(it, x.toFloat(), y.toFloat(), h.toFloat(), key.startsWith("item"), dim) }
        }
        fun text(s: String?, x: Int, y: Int, height: Int, limit: Int, gap: Int = 1, left: Boolean = false) {
            if (s.isNullOrEmpty() || s.any { it != ' ' && it.toString() !in art }) return
            val widths = s.map { ch ->
                if (ch == ' ') .45f else art.getValue(ch.toString()).let { it.width.toFloat() / it.height }
            }
            val spacing = gap * (s.length - 1)
            val h = minOf(height.toFloat(), (limit - spacing) / widths.sum())
            var at = if (left) x.toFloat() else x - (h * widths.sum() + spacing) / 2
            s.forEachIndexed { i, ch ->
                val w = h * widths[i]
                if (ch != ' ') image(art.getValue(ch.toString()), at + w/2, y.toFloat(), h, true)
                at += w + gap
            }
        }
        fun label(table: Int, id: Int) = spec.getJSONArray("captions").getJSONObject(table)
            .getJSONObject("decoded").optString(id.toString(), "")
        fun ribbon(x: Float, half: Float, color: Long, id: Int) {
            shape(color) {
                moveTo(x-half,169f); lineTo(x+half,169f); lineTo(x+half-16,201f)
                lineTo(x+half,233f); lineTo(x-half,233f); lineTo(x-half+16,201f)
            }
            text(label(4,id), x.toInt(), 201, 40, 340, 3)
        }

        c.drawColor(0xff47242e.toInt())
        shape(0xff58313a) {
            for (i in 0..36) for (j in 0..15) {
                val x = 60f*i - 440 + (j%2)*30
                val y = 15f + j*68
                moveTo(x-3,y); lineTo(x,y-4); lineTo(x+3,y); lineTo(x,y+4)
                close()
            }
        }
        if (PageRows.hasPlace(spec,v)) text(PageCaptions.value(spec,0,v),620,61,53,1170,2)
        rect(7,124,1234,1063,0xff2b1723,32)
        rect(13,117,1227,1050,0xffa43337,30)
        rect(35,142,1205,1020,0xffa15e3b,18)
        repeat(4) { rect(42,143,1198,1009-it*6,if (it%2==0) 0xffd79354 else 0xfff5c677,12) }
        rect(43,134,1197,983,0xffffedbe,10)
        rect(578,136,662,987,0xfff8d99d)
        rect(594,136,646,987,0xffeebf83)
        rect(608,136,632,987,0xffc98954)
        rect(613,137,627,987,0xff9b5a40)
        shape(0xffcb3640) {
            moveTo(1090f,953f); lineTo(1150f,953f); lineTo(1150f,1072f)
            lineTo(1120f,1052f); lineTo(1090f,1072f)
        }
        ribbon(314f,195.5f,0xff9d4054,0)
        ribbon(918f,205f,0xff217875,1)
        for ((r, color) in listOf(94f to 0xffd48f42, 89f to 0xfffff8df, 84f to 0xfff0ba58)) {
            ink.color = color.toInt()
            c.drawCircle(196f,369f,r,ink)
        }
        icon("jumper",196,362,148)
        text(label(4,2),421,321,34,235)
        rect(317,351,528,354,0xffdbab76)
        text(PageCaptions.value(spec,2,v),421,391,47,235)
        fun meter(key: String, max: String, y: Int, color: Long) {
            val n = v.getValue(key)
            val cap = v.getValue(max)
            icon(key,145,y,68)
            if (cap <= 0 || n !in 0..cap) return
            text("$n/$cap",237,y,71,303,3,true)
            rect(97,y+52,531,y+79,0xff77462f,8)
            rect(101,y+56,527,y+75,0xffd3aa72,5)
            if (n > 0) rect(101,y+56,101+(426*n+cap/2)/cap,y+75,color,5)
            for (t in 1..3) {
                val x = 101 + (426*t+2)/4
                rect(x,y+55,x+2,y+76,0xff784a35)
            }
        }
        meter("hp","max",511,0xffd84842)
        meter("fp","fmax",640,0xffedb430)
        val bars = stars(v.getValue("spirits"), v.getValue("power"))
        bars.forEachIndexed { i, fill ->
            val x = 99 + 430*i/bars.size
            val end = 99 + 430*(i+1)/bars.size
            rect(x,766,end-33,796,0xff724431,9)
            rect(x+4,770,end-37,792,0xffcea678,5)
            if (fill > 0) rect(x+4,770,x+4+((end-x-41)*fill+.5f).toInt(),792,0xff97d94b,5)
            icon("bright",end-30,781,54,fill < 1f)
        }
        rect(88,835,540,838,0xffdbab76)
        icon("points",132,895,56)
        text(v.getValue("points").toString(),187,895,57,134,left=true)
        icon("cash",354,895,56)
        text(v.getValue("coins").toString(),409,895,57,130,left=true)
        val held = items(v)
        // More than ten names don't fit the page, so the pictures stand in for them.
        if (held.size > 10) held.forEachIndexed { j, id -> icon("item$id",742+j%4*118,305+j/4*138,80) }
        else held.forEachIndexed { j, id ->
            val y = 289 + j*71
            if (j > 0) rect(686,y-34,1158,y-33,0xffe2bc82)
            icon("item$id",727,y,54)
            text(label(3,id),786,y,40,368,left=true)
        }
    }
}
