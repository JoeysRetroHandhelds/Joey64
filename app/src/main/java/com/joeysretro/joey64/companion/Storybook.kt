package com.joeysretro.joey64.companion

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path

/** Paper and binding behind the cartridge's map, icons and lettering. */
internal object Storybook {
    fun draw(c: Canvas) {
        val ink = Paint(Paint.ANTI_ALIAS_FLAG)
        fun shape(color: Long, outline: Path.() -> Unit) {
            ink.color = color.toInt()
            c.drawPath(Path().apply(outline).apply { close() }, ink)
        }
        fun leaf(offset: Float, color: Long) {
            shape(color) {
                moveTo(620f, 168f + offset)
                quadTo(396f, 93f + offset, 42f, 154f + offset)
                lineTo(42f, 973f + offset)
                quadTo(392f, 929f + offset, 620f, 1008f + offset)
            }
        }
        fun ribbon(x: Float, y: Float, half: Float, color: Long) {
            shape(color) {
                moveTo(x-half, y-39)
                lineTo(x+half, y-39)
                lineTo(x+half-22, y)
                lineTo(x+half, y+39)
                lineTo(x-half, y+39)
                lineTo(x-half+22, y)
            }
        }

        // The desk extends past the book on wider displays.
        val edges = c.clipBounds
        ink.color = 0xff291421.toInt()
        c.drawRect(edges.left.toFloat(), 0f, edges.right.toFloat(), 1080f, ink)
        for (y in 0..1079 step 135) {
            ink.color = if (y % 270 == 0) 0xff472430.toInt() else 0xff502b33.toInt()
            c.drawRect(edges.left.toFloat(), y+3f, edges.right.toFloat(), y+133f, ink)
        }
        ink.color = 0xff361b27.toInt()
        c.drawRoundRect(7f, 127f, 1233f, 1045f, 34f, 34f, ink)
        ink.color = 0xffa43837.toInt()
        c.drawRoundRect(14f, 135f, 1226f, 1037f, 29f, 29f, ink)
        for (side in listOf(1f, -1f)) {
            c.save()
            c.scale(side, 1f, 620f, 0f)
            leaf(32f, 0xff683139)
            leaf(26f, 0xffd49556)
            leaf(20f, 0xffffdc8b)
            leaf(14f, 0xffbb7540)
            leaf(8f, 0xffefbd70)
            leaf(0f, 0xffffedbd)
            shape(0xfff4d698) {
                moveTo(620f, 168f)
                lineTo(569f, 153f)
                quadTo(611f, 565f, 569f, 992f)
                lineTo(620f, 1008f)
            }
            shape(0xffc78955) {
                moveTo(620f, 168f)
                lineTo(611f, 165f)
                lineTo(611f, 1005f)
                lineTo(620f, 1008f)
            }
            c.restore()
        }
        // Cloth bookmark and cut-paper corner mounts.
        shape(0xffbd3337) {
            moveTo(1090f, 942f)
            lineTo(1152f, 942f)
            lineTo(1152f, 1070f)
            lineTo(1121f, 1043f)
            lineTo(1090f, 1070f)
        }
        for (x in listOf(76f, 564f)) for (y in listOf(285f, 773f)) {
            shape(0xffb6773d) {
                moveTo(x, y)
                lineTo(x + if (x < 331) 87 else -87, y)
                lineTo(x, y + if (y < 540) 87 else -87)
            }
        }
        ribbon(320f, 837f, 226f, 0xff784152)
        ribbon(909f, 310f, 211f, 0xff217674)
        ribbon(909f, 644f, 211f, 0xff97465a)
    }
}
