package com.joeysretro.joey64.video

import android.app.Activity
import android.app.Presentation
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.hardware.display.DisplayManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Display
import android.view.Gravity
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import com.joeysretro.joey64.JLog
import com.joeysretro.joey64.R

/**
 * A connected TV while the library is on the device: the Joey64 logo, unless TV output is Mirror (then Android repeats the
 * device's screen there, as it does again once Joey64 isn't shown). Main thread.
 */
class LibraryTv(private val activity: Activity) {
    private val manager = activity.getSystemService(DisplayManager::class.java)
    private var up = false
    private var shown: Logo? = null
    /** A display whose window couldn't be shown: not tried again until the displays change. */
    private var refused = -1

    private val listener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(id: Int) { refused = -1; update() }
        override fun onDisplayRemoved(id: Int) { refused = -1; update() }
        override fun onDisplayChanged(id: Int) = update()
    }

    fun start() {
        if (up || com.joeysretro.joey64.launcher.layout.Tv.isTv(activity)) return
        up = true
        manager.registerDisplayListener(listener, Handler(Looper.getMainLooper()))
        update()
    }

    fun stop() {
        if (!up) return
        up = false
        manager.unregisterDisplayListener(listener)
        update()
    }

    /** The displays, or TV output, changed. */
    fun update() {
        val tv = if (up) OtherScreen.tv(activity) else null
        if (tv != null) OtherScreen.noteTv(activity)
        val to = tv?.takeIf { it.displayId != refused && VideoStore(activity).forGame(null)[VideoKey.TvOutput] != OtherScreen.MIRROR }
        val now = shown
        if (now != null && now.display.displayId == to?.displayId && now.isShowing) return
        if (now != null) { shown = null; now.dismiss() }
        if (to == null || activity.isFinishing || activity.isDestroyed) return
        val logo = Logo(activity, to)
        try { logo.show(); shown = logo; JLog.i(TAG, "library: the logo on display ${to.displayId}") }
        catch (e: RuntimeException) { refused = to.displayId; JLog.w(TAG, "library: can't show on ${to.displayId}: $e") } // it went away meanwhile
    }

    private class Logo(context: Context, display: Display) : Presentation(context, display) {
        override fun onCreate(savedInstanceState: Bundle?) {
            super.onCreate(savedInstanceState)
            val w = window ?: return
            // The controller stays with the library.
            w.addFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE)
            w.setBackgroundDrawable(ColorDrawable(Color.BLACK))
            val side = resources.displayMetrics.widthPixels * 22 / 100
            setContentView(FrameLayout(context).apply {
                addView(ImageView(context).apply { setImageResource(R.drawable.rail_logo); contentDescription = "Joey64" }, FrameLayout.LayoutParams(side, side, Gravity.CENTER))
            })
        }
    }

    private companion object { const val TAG = "Joey64Display" }
}
