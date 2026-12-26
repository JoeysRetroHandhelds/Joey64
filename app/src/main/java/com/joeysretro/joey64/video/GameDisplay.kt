package com.joeysretro.joey64.video

import android.app.Activity
import android.app.Presentation
import android.content.Context
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Display
import android.view.SurfaceHolder
import android.view.WindowManager
import com.joeysretro.joey64.JLog

/**
 * The game's picture on another of the device's screens: a TV on HDMI or USB-C, or the second screen of a handheld with
 * two. A [Presentation] there gives its window's surface to the host, as the game screen gives its own; the game screen
 * keeps the controller, touch, the menus, the pop-ups and the stats. Nothing is made, and no display is watched, until
 * [want] is set. Main thread.
 */
class GameDisplay(private val activity: Activity, private val host: Host) {
    interface Host {
        /** The other screen's surface is there: the game draws to it from now on. */
        fun gameMoved(holder: SurfaceHolder, display: Display)
        fun gameMovedSize(holder: SurfaceHolder, w: Int, h: Int)
        /** The other screen's surface is going: nothing may draw to it once this returns. */
        fun gameCameBack()
        /** The mode to ask for on [d], 0 for none. */
        fun modeFor(d: Display): Int
    }

    private val manager = activity.getSystemService(DisplayManager::class.java)
    private val handler = Handler(Looper.getMainLooper())
    private var watching = false
    private var front = false
    private var shown: Screen? = null
    /** Displays whose window went away before it had a surface: not tried again until the displays change. */
    private val refused = HashSet<Int>()

    /** The display the game is on now, null for the game screen's own. */
    var on: Display? = null
        private set

    var want = false
        set(v) { if (field == v) return; field = v; refused.clear(); update() }

    /** The game screen is in front ([up]) or has gone: the other screen is given back while Joey64 isn't shown. */
    fun front(up: Boolean) { front = up; update() }

    private val listener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(id: Int) { refused.clear(); update() }
        override fun onDisplayRemoved(id: Int) { refused.remove(id); update() }
        override fun onDisplayChanged(id: Int) = update()
    }

    /** The screens the game could go to, other than its own: those Android lets an app show a window of its own on. */
    fun others(): List<Display> {
        @Suppress("DEPRECATION") val own = (if (Build.VERSION.SDK_INT >= 30) activity.display else activity.windowManager.defaultDisplay)?.displayId ?: Display.DEFAULT_DISPLAY
        return manager.getDisplays(DisplayManager.DISPLAY_CATEGORY_PRESENTATION)
            .filter { it.displayId != own && it.isValid && it.state != Display.STATE_OFF }
            .sortedBy { if (builtIn(it)) 1 else 0 } // a TV before the device's own second screen
    }

    private fun update() {
        if (want != watching) {
            watching = want
            if (want) manager.registerDisplayListener(listener, handler) else manager.unregisterDisplayListener(listener)
        }
        val now = shown
        val to = if (want && front) others().firstOrNull { it.displayId !in refused } else null
        if (now != null && to != null && now.display.displayId == to.displayId && now.isShowing) return
        if (now != null) { shown = null; now.dismiss() }
        if (to == null || activity.isFinishing || activity.isDestroyed) return
        val s = Screen(activity, to)
        s.setOnDismissListener {
            // Android closes the window itself when its display goes or changes its mode.
            if (shown !== s) return@setOnDismissListener
            shown = null
            if (!s.hadSurface) refused += to.displayId
            handler.post { update() }
        }
        shown = s
        try {
            s.show()
            JLog.i(TAG, "game display: ${describe(to)}")
        } catch (e: RuntimeException) { // InvalidDisplayException, BadTokenException: it went away meanwhile
            shown = null
            refused += to.displayId
            JLog.w(TAG, "game display: can't show on ${to.displayId}: $e")
        }
    }

    private fun describe(d: Display) = "${d.displayId}, ${if (builtIn(d)) "built in" else "connected"}, ${d.mode.physicalWidth}x${d.mode.physicalHeight} at " +
        "${"%.2f".format(d.mode.refreshRate)} Hz, modes ${d.supportedModes.joinToString { "${it.physicalWidth}x${it.physicalHeight}@${"%.0f".format(it.refreshRate)}" }}, " +
        "HDR10 ${Hdr.read(d) != null}, deadline ${d.presentationDeadlineNanos / 1000} us"

    private inner class Screen(ctx: Context, display: Display) : Presentation(ctx, display), SurfaceHolder.Callback2 {
        var hadSurface = false

        override fun onCreate(savedInstanceState: Bundle?) {
            super.onCreate(savedInstanceState)
            val w = window ?: return
            // With the focus it would take the controller from the game screen, and Back would close it.
            w.addFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS)
            w.attributes = w.attributes.apply {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                preferredDisplayModeId = host.modeFor(display)
            }
            w.setBackgroundDrawable(null)
            w.takeSurface(this)
            if (Build.VERSION.SDK_INT >= 30) {
                w.setDecorFitsSystemWindows(false)
                w.decorView.windowInsetsController?.hide(android.view.WindowInsets.Type.systemBars())
            } else @Suppress("DEPRECATION") {
                w.decorView.systemUiVisibility = android.view.View.SYSTEM_UI_FLAG_FULLSCREEN or android.view.View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                    android.view.View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
            }
        }

        override fun surfaceCreated(holder: SurfaceHolder) { hadSurface = true; on = display; host.gameMoved(holder, display) }
        override fun surfaceChanged(holder: SurfaceHolder, format: Int, w: Int, h: Int) = host.gameMovedSize(holder, w, h)
        override fun surfaceDestroyed(holder: SurfaceHolder) = letGo()

        // A window whose surface was taken isn't told that it goes when the window closes: the game leaves it first,
        // whoever closes it (Android does when the display goes).
        override fun dismiss() { letGo(); super.dismiss() }

        private fun letGo() {
            if (on !== display) return
            on = null
            host.gameCameBack()
        }
        override fun surfaceRedrawNeeded(holder: SurfaceHolder) {}
    }

    companion object {
        private const val TAG = "Joey64Display"

        /** Part of the device, not plugged in, as far as Android says (12 and up). */
        fun builtIn(d: Display): Boolean = Build.VERSION.SDK_INT >= 31 &&
            d.deviceProductInfo?.connectionToSinkType == android.hardware.display.DeviceProductInfo.CONNECTION_TO_SINK_BUILT_IN
    }
}
