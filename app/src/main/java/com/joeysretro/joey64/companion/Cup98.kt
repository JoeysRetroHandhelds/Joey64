package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader

internal object Cup98 {
    fun title(c:Canvas,mark:Bitmap) {
        GoalNet.title(c,mark)
        // The country lists continue into the legal footer. Fade only their outer columns.
        val p = Paint()
        p.shader = LinearGradient(0f,724f,0f,867f,0,0xff000000.toInt(),Shader.TileMode.CLAMP)
        c.drawRect(0f,724f,300f,912f,p)
        c.drawRect(940f,724f,1240f,912f,p)
    }
}
