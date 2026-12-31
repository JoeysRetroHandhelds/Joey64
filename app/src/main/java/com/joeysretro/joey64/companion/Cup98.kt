package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import org.json.JSONArray

internal object Cup98 {
    fun title(c:Canvas,mark:Bitmap,footer:JSONArray?=null) {
        GoalNet.title(c,mark)
        // The country lists continue into the legal footer. Fade only their outer columns.
        val p = Paint()
        p.shader = LinearGradient(0f,724f,0f,867f,0,0xff000000.toInt(),Shader.TileMode.CLAMP)
        c.drawRect(0f,724f,300f,912f,p)
        c.drawRect(940f,724f,1240f,912f,p)
        // One region's legal line reaches higher, on the black beside the trophy: [left,right] of each part.
        p.shader = null
        p.color = 0xff000000.toInt()
        for (i in 0 until (footer?.length() ?: 0)) footer!!.getJSONArray(i).let {
            c.drawRect(it.getInt(0).toFloat(),867f,it.getInt(1).toFloat(),912f,p)
        }
    }
}
