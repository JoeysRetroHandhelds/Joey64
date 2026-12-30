package com.joeysretro.joey64.video

import com.joeysretro.joey64.displayCutoutMode
import android.annotation.SuppressLint
import android.app.Activity
import android.graphics.Color
import android.graphics.PixelFormat
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import com.joeysretro.joey64.JLog

/**
 * The device's own screen while the game is on another one: black, or the page from the game ([page]). A window of its own
 * over the game screen's, whose surface is the game's: a game that started on the other screen never drew on it, and Android
 * gives no touches to a window without a picture (RG DDS, Android 16). Touches go on to the game screen as if it weren't there.
 */
internal class AwayWindow(private val activity: Activity) {
    private val box = object : FrameLayout(activity) {
        @SuppressLint("ClickableViewAccessibility")
        override fun dispatchTouchEvent(e: MotionEvent): Boolean { activity.dispatchTouchEvent(e); return true }
    }.apply { setBackgroundColor(Color.BLACK) }

    /** Fills it; null: black. */
    var page: View? = null
        set(v) { if (field === v) return; box.removeAllViews(); field = v; if (v != null) box.addView(v) }

    fun show(): Boolean = try {
        activity.windowManager.addView(box, WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.TYPE_APPLICATION_PANEL,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or WindowManager.LayoutParams.FLAG_SPLIT_TOUCH or
                WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
            PixelFormat.OPAQUE,
        ).apply {
            token = activity.window.decorView.windowToken
            layoutInDisplayCutoutMode = displayCutoutMode()
        })
        true
    } catch (e: Exception) { JLog.w("Joey64Display", "no window for the screen the game left: $e"); false }

    fun hide() { page = null; try { activity.windowManager.removeViewImmediate(box) } catch (_: Exception) {} }
}
