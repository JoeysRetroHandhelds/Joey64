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

/** Another screen's window as other windows are put on it: the pop-ups, the pause menu, the stats. */
class OtherWindow(val display: Display, val context: Context, val windows: WindowManager, val token: android.os.IBinder?, val builtIn: Boolean)

/**
 * Another of the device's screens while a game plays: a TV on HDMI or USB-C, or the second screen of a handheld with two
 * ([want], [OtherScreen]'s choices). With the game on it, a [Presentation] there gives its window's surface to the host, as
 * the game screen gives its own; with the menu on it, the window is black behind the menu and the stats. The game screen
 * keeps the controller either way. No window is made while [want] is off. Main thread.
 */
class GameDisplay(private val activity: Activity, private val host: Host) {
    interface Host {
        /** The other screen's surface is there: the game draws to it from now on. */
        fun gameMoved(holder: SurfaceHolder, display: Display)
        fun gameMovedSize(holder: SurfaceHolder, w: Int, h: Int)
        /** The other screen's surface is going: nothing may draw to it once this returns. */
        fun gameCameBack()
        /** Windows can be put on the other screen ([w]), or must be off it now (null). */
        fun windowsOn(w: OtherWindow?)
        /** The screen the game was on is gone (the cable, or the TV off) while the game screen is in front. */
        fun gameScreenLost()
        /** A screen was connected in play. */
        fun connected(d: Display)
        /** The mode to ask for on [d], 0 for none. */
        fun modeFor(d: Display): Int
    }

    private val manager = activity.getSystemService(DisplayManager::class.java)
    private val handler = Handler(Looper.getMainLooper())
    private var front = false
    private var shown: Screen? = null
    /** The display the game was last shown on in this stretch in front: gone without [want] changing, it was lost. */
    private var gameOn = -1
    /** Displays whose window went away before it was up: not tried again until the displays change. */
    private val refused = HashSet<Int>()

    /** The display the game is on now, null for the game screen's own. */
    var on: Display? = null
        private set

    /** [OtherScreen]'s choice. */
    var want = OtherScreen.OFF
        set(v) { if (field == v) return; field = v; refused.clear(); gameOn = -1; update() }

    /** The game screen is in front ([up]) or has gone: the other screen is given back while Joey64 isn't shown. */
    fun front(up: Boolean) { front = up; if (!up) gameOn = -1; update() }

    private val listener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(id: Int) {
            if (has(id)) refused.clear()
            update()
            val d = manager.getDisplay(id) ?: return
            if (!looked(id)) JLog.i(TAG, "display $id left out: type ${OtherScreen.typeOf(d)}, flags ${d.flags}, state ${d.state}")
        }
        override fun onDisplayRemoved(id: Int) { refused.remove(id); there.remove(id); update() }
        override fun onDisplayChanged(id: Int) { update(); looked(id) }
    }

    /** The other screens there are now: one that Android lists before the TV is on counts as connected once it is. */
    private val there = HashSet<Int>()
    private fun looked(id: Int): Boolean {
        val d = others().firstOrNull { it.displayId == id } ?: return false
        if (there.add(id) && front) host.connected(d)
        return true
    }

    init { there += others().map { it.displayId }; manager.registerDisplayListener(listener, handler) }
    fun destroy() { manager.unregisterDisplayListener(listener); handler.removeCallbacksAndMessages(null); want = OtherScreen.OFF }

    /** Whether that screen is there now. */
    fun has(displayId: Int) = others().any { it.displayId == displayId }

    private fun others(): List<Display> {
        @Suppress("DEPRECATION") val own = (if (Build.VERSION.SDK_INT >= 30) activity.display else activity.windowManager.defaultDisplay)?.displayId ?: Display.DEFAULT_DISPLAY
        return OtherScreen.others(activity, own)
    }

    private fun update() {
        val now = shown
        val to = if (want != OtherScreen.OFF && front) others().firstOrNull { it.displayId !in refused } else null
        val game = want == OtherScreen.GAME
        if (now != null && to != null && now.display.displayId == to.displayId && now.game == game && now.isShowing) return
        if (now != null) { shown = null; now.dismiss() }
        if (activity.isFinishing || activity.isDestroyed) return
        if (gameOn != -1 && to?.displayId != gameOn) {
            val lost = others().none { it.displayId == gameOn }
            gameOn = -1
            if (lost) host.gameScreenLost()
        }
        if (to == null) return
        val s = Screen(activity, to, game)
        s.setOnDismissListener {
            // Android closes the window itself when its display goes or changes its mode.
            if (shown !== s) return@setOnDismissListener
            shown = null
            if (!s.wasUp) refused += to.displayId
            handler.post { update() }
        }
        shown = s
        try {
            s.show()
            JLog.i(TAG, "${if (game) "game" else "menu"} display: ${describe(to)}")
        } catch (e: RuntimeException) { // InvalidDisplayException, BadTokenException: it went away meanwhile
            shown = null
            refused += to.displayId
            JLog.w(TAG, "game display: can't show on ${to.displayId}: $e")
        }
    }

    private fun describe(d: Display) = "${d.displayId}, ${if (OtherScreen.builtIn(d)) "built in" else "connected"}, type ${OtherScreen.typeOf(d)}, ${d.mode.physicalWidth}x${d.mode.physicalHeight} at " +
        "${"%.2f".format(d.mode.refreshRate)} Hz, modes ${d.supportedModes.joinToString { "${it.physicalWidth}x${it.physicalHeight}@${"%.0f".format(it.refreshRate)}" }}, " +
        "HDR10 ${Hdr.read(d) != null}, deadline ${d.presentationDeadlineNanos / 1000} us"

    private inner class Screen(ctx: Context, display: Display, val game: Boolean) : Presentation(ctx, display), SurfaceHolder.Callback2 {
        /** It got as far as showing something. */
        var wasUp = false
        private var windowsUp = false

        override fun onCreate(savedInstanceState: Bundle?) {
            super.onCreate(savedInstanceState)
            val w = window ?: return
            // With the focus it would take the controller from the game screen, and Back would close it.
            w.addFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS)
            w.attributes = w.attributes.apply {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                if (game) preferredDisplayModeId = host.modeFor(display)
            }
            if (game) { w.setBackgroundDrawable(null); w.takeSurface(this) }
            else w.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(android.graphics.Color.BLACK))
            if (Build.VERSION.SDK_INT >= 30) {
                w.setDecorFitsSystemWindows(false)
                w.decorView.windowInsetsController?.hide(android.view.WindowInsets.Type.systemBars())
            } else @Suppress("DEPRECATION") {
                w.decorView.systemUiVisibility = android.view.View.SYSTEM_UI_FLAG_FULLSCREEN or android.view.View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                    android.view.View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
            }
        }

        override fun onAttachedToWindow() {
            super.onAttachedToWindow()
            val w = window ?: return
            if (!game) wasUp = true
            windowsUp = true
            host.windowsOn(OtherWindow(display, context, w.windowManager, w.decorView.windowToken, OtherScreen.builtIn(display)))
        }

        override fun surfaceCreated(holder: SurfaceHolder) { wasUp = true; on = display; gameOn = display.displayId; host.gameMoved(holder, display) }
        override fun surfaceChanged(holder: SurfaceHolder, format: Int, w: Int, h: Int) = host.gameMovedSize(holder, w, h)
        override fun surfaceDestroyed(holder: SurfaceHolder) = letGo()

        // A window whose surface was taken isn't told that it goes when the window closes: the game leaves it first,
        // whoever closes it (Android does when the display goes).
        override fun dismiss() {
            if (windowsUp) { windowsUp = false; host.windowsOn(null) }
            letGo()
            super.dismiss()
        }

        private fun letGo() {
            if (on !== display) return
            on = null
            host.gameCameBack()
        }
        override fun surfaceRedrawNeeded(holder: SurfaceHolder) {}
    }

    companion object { private const val TAG = "Joey64Display" }
}
