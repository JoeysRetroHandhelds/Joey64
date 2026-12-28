package com.joeysretro.joey64.companion

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PointF
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.tan

/** The title builds a cloth mesh at runtime. Project a still fold behind the cartridge lettering. */
internal object FinishFlag {
    private fun radians(degrees:Int)=Math.toRadians(degrees.toDouble())
    private val pitch=radians(-51)
    private val yaw=radians(-12)
    private val roll=radians(-18)
    private val focal=120/tan(Math.PI/8)

    private fun vertex(column:Int,row:Int):PointF {
        val x=84*(column-6)-270
        val y=84*(row-5)+750-.075*column*column
        val z=16*column*sin(.22*column-1.73)
        val a=x*cos(roll)-y*sin(roll)
        val b=x*sin(roll)+y*cos(roll)
        val u=a*cos(yaw)+z*sin(yaw)
        val v=z*cos(yaw)-a*sin(yaw)
        val scale=focal/(1800-b*sin(pitch)-v*cos(pitch))
        return PointF((160+scale*u).toFloat(),(120-scale*(b*cos(pitch)-v*sin(pitch))).toFloat())
    }

    fun draw(c:Canvas,x:Float,y:Float,width:Float) {
        c.save()
        c.translate(x,y)
        c.scale(width/251,width/251)
        c.translate(-160.5f,-71f)
        val pen=Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style=Paint.Style.FILL_AND_STROKE
            strokeWidth=.24f
        }
        val path=Path()
        for (i in 0 until 12) for (j in 0 until 10) {
            val shade=if ((i/2+j/2)%2==0) 0 else 175-140*i/11
            pen.color=Color.rgb(shade,shade,shade)
            path.rewind()
            vertex(i,j).let { path.moveTo(it.x,it.y) }
            vertex(i+1,j).let { path.lineTo(it.x,it.y) }
            vertex(i+1,j+1).let { path.lineTo(it.x,it.y) }
            vertex(i,j+1).let { path.lineTo(it.x,it.y) }
            path.close()
            c.drawPath(path,pen)
        }
        c.restore()
    }
}
