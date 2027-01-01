package com.joeysretro.joey64.video

import com.joeysretro.joey64.displayCutoutMode
import android.app.Activity
import android.app.Presentation
import android.content.Context
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Display
import android.view.InputDevice
import android.view.SurfaceHolder
import android.view.WindowManager
import com.joeysretro.joey64.JLog

/** Another screen's window as other windows are put on it: the pop-ups, the pause menu, the stats. */
class OtherWindow(val display: Display, val context: Context, val windows: WindowManager, val token: android.os.IBinder?, val builtIn: Boolean)

/**
 * The density for what is drawn over a game on a TV of [widthPx] x [heightPx] that says [dpi]. Android gives a TV a short side
 * of 540 dp (320 dpi at 1080p, 640 at 4K), which the TV layouts are made for: that stays. Some devices say less (213 dpi at
 * 1080p) and everything there came out small beside the library, which the TV mirrors from the device: then the menus get
 * the library's size, the short side of the device's own screen in dp ([ownDp]), never smaller than on a usual TV.
 */
internal fun tvDensity(widthPx: Int, heightPx: Int, dpi: Int, ownDp: Int): Int {
    val short = minOf(widthPx, heightPx)
    if (short <= 0 || dpi <= 0 || short * 160 / dpi <= TV_SHORT_DP) return dpi
    return short * 160 / (if (ownDp in 1..TV_SHORT_DP) ownDp else TV_SHORT_DP)
}
private const val TV_SHORT_DP = 540

/** [context] of a window on a TV at [tvDensity]. */
private fun atTvSize(context: Context, activity: Activity): Context {
    val m = context.resources.displayMetrics
    @Suppress("DEPRECATION") val own = android.util.DisplayMetrics().also { activity.windowManager.defaultDisplay.getRealMetrics(it) }
    val ownDp = if (own.densityDpi > 0) minOf(own.widthPixels, own.heightPixels) * 160 / own.densityDpi else 0
    val dpi = tvDensity(m.widthPixels, m.heightPixels, m.densityDpi, ownDp)
    JLog.i("Joey64Display", "the TV: ${m.widthPixels}x${m.heightPixels} at ${m.densityDpi} dpi, menus there at $dpi (the device: ${own.widthPixels}x${own.heightPixels} at ${own.densityDpi})")
    if (dpi == m.densityDpi) return context
    return context.createConfigurationContext(android.content.res.Configuration(context.resources.configuration).apply {
        densityDpi = dpi
        screenWidthDp = m.widthPixels * 160 / dpi
        screenHeightDp = m.heightPixels * 160 / dpi
        smallestScreenWidthDp = minOf(screenWidthDp, screenHeightDp)
    })
}

/**
 * The other screens while a game plays: a TV on HDMI or USB-C and the second screen of a handheld with two, each with a
 * window of its own where [OtherScreen.plan] has a use for it. For the game a [Presentation] gives its window's surface to
 * the host, as the game screen gives its own; one for a page has the page's view, black where it has nothing to show. It takes
 * touches and does nothing with them, so none reach what is under it. The game screen keeps
 * the controller either way. Main thread.
 */
class GameDisplay(private val activity: Activity, private val host: Host) {
    interface Host {
        /** The other screen's surface is there: the game draws to it from now on. */
        fun gameMoved(holder: SurfaceHolder, display: Display, window: android.view.Window, builtIn: Boolean)
        fun modeChanged(display: Display)
        fun gameMovedSize(holder: SurfaceHolder, w: Int, h: Int)
        /** The other screen's surface is going: nothing may draw to it once this returns. */
        fun gameCameBack()
        /** Windows can be put on the screen the game is on ([w]), or must be off it now (null). */
        fun windowsOn(w: OtherWindow?)
        /** The screen the game was on is gone (the cable, or the TV off) while the game screen is in front. */
        fun gameScreenLost()
        /** A screen was connected in play. */
        fun connected(d: Display)
        /** A screen has a use for a page from the game that plays; [page] says when there is one. Not [on]: no screen has any more. */
        fun pageAsked(on: Boolean)
        fun otherScreensChanged() {}
        fun pageTouched(time: Long) {}
        /** The page for a window on another screen, null when it can't be made; [pageOff]: that window is going. */
        fun pageOn(context: Context): android.view.View?
        fun pageOff(v: android.view.View)
        /** The page belongs on the device's own screen now, or no longer. */
        fun pageHere(on: Boolean)
        /** The game's window on the TV is hidden ([on]) or back: the windows that belong to it go along. */
        fun veiled(on: Boolean)
        /** The mode to ask for on [d], 0 for none. */
        fun modeFor(d: Display): Int
    }

    private val manager = activity.getSystemService(DisplayManager::class.java)
    private val handler = Handler(Looper.getMainLooper())
    private var front = false
    /** The windows that are up, by display. */
    private val shown = LinkedHashMap<Int, Screen>()
    /** The display the game was last shown on in this stretch in front: gone without [want] changing, it was lost. */
    private var gameOn = -1

    /** A controller cancellation can arrive through either window. */
    var keyFromPage = false
        private set
    fun pageTakesKeys() = shown.values.any { it.takesKeys() }
    /** Displays whose window went away before it was up: not tried again until the displays change. */
    private val refused = HashSet<Int>()

    /** The display the game is on now, null for the game screen's own. */
    var on: Display? = null
        private set

    /** Settings › Video › Screens. */
    var want = ScreenWants(OtherScreen.MIRROR)
        set(v) { if (field == v) return; field = v; refused.clear(); gameOn = -1; update() }

    /** The game that plays has a page to show. */
    var page = false
        set(v) { if (field == v) return; field = v; update() } // a screen that refused a window still does
    /** A screen that is connected has a use for a page: nothing of it is read before. */
    var pageWanted = false
        private set
    private var pageIsHere = false
    var hasOtherScreen = false
        private set

    /** The game screen is in front ([up]) or has gone: the other screen is given back while Joey64 isn't shown. */
    fun front(up: Boolean) {
        front = up
        if (!up) gameOn = -1
        if (veiled) {
            veiled = false
            if (up) { for (s in shown.values.toList()) s.veil(false); host.veiled(false) }
        }
        update()
    }

    /** The windows are hidden, not closed ([covered]). */
    var veiled = false
        private set

    /**
     * Another screen came over the game screen (a file picker, a question of Android's): a TV shows the device's screen
     * once no window of ours is on it. [keep]: the menu there opened it and waits for its answer, so its window stays, hidden.
     */
    fun covered(keep: Boolean) {
        if (!keep) { front(false); return }
        if (veiled) return
        veiled = true
        gameOn = -1
        host.veiled(true)
        for (s in shown.values.toList()) s.veil(true)
    }

    private val listener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(id: Int) {
            if (others().any { it.displayId == id }) refused.clear()
            update()
            val d = manager.getDisplay(id) ?: return
            if (!looked(id)) JLog.i(TAG, "display $id left out: type ${OtherScreen.typeOf(d)}, flags ${d.flags}, state ${d.state}")
        }
        override fun onDisplayRemoved(id: Int) { refused.remove(id); there.remove(id); update() }
        override fun onDisplayChanged(id: Int) { update(); looked(id); on?.takeIf { it.displayId == id }?.let(host::modeChanged) }
    }

    /** The other screens there are now: one that Android lists before the TV is on counts as connected once it is. */
    private val there = HashSet<Int>()
    private fun looked(id: Int): Boolean {
        val d = others().firstOrNull { it.displayId == id } ?: return false
        if (there.add(id) && front) host.connected(d)
        return true
    }

    init { there += others().map { it.displayId }; manager.registerDisplayListener(listener, handler) }
    fun destroy() { manager.unregisterDisplayListener(listener); handler.removeCallbacksAndMessages(null); front(false) }

    private fun others(): List<Display> {
        @Suppress("DEPRECATION") val own = (if (Build.VERSION.SDK_INT >= 30) activity.display else activity.windowManager.defaultDisplay)?.displayId ?: Display.DEFAULT_DISPLAY
        return OtherScreen.others(activity, own)
    }

    private fun update() {
        val all = others()
        if (hasOtherScreen != all.isNotEmpty()) {
            hasOtherScreen = all.isNotEmpty()
            host.otherScreensChanged()
        }
        val (seconds, tvs) = all.partition { OtherScreen.builtIn(it) }
        fun pick(l: List<Display>) = (l.firstOrNull { it.displayId !in refused } ?: l.firstOrNull())?.displayId
        val tv = pick(tvs)
        val second = pick(seconds)
        val plan = if (front) OtherScreen.plan(want, tv, second, page).filterKeys { it !in refused } else emptyMap()
        val wanted = front && OtherScreen.pageWanted(want, tv, second, refused)
        if (wanted != pageWanted) { pageWanted = wanted; handler.post { if (pageWanted == wanted) host.pageAsked(wanted) } }
        for ((id, s) in shown.toList()) if (plan[id] != s.role || !s.isShowing && !veiled || seconds.any { it.displayId == id } != s.builtIn) { shown.remove(id); s.dismiss() }
        if (activity.isFinishing || activity.isDestroyed) return
        if (gameOn != -1 && plan[gameOn] != ScreenRole.Game) {
            val lost = all.none { it.displayId == gameOn }
            gameOn = -1
            if (lost) host.gameScreenLost()
        }
        if (veiled) return
        for ((id, role) in plan) if (id !in shown) show(all.first { it.displayId == id }, role)
        pageHere()
    }

    /** The device's own screen has the page only while the game is away from it. */
    private fun pageHere() {
        val all = others()
        val (seconds, tvs) = all.partition { OtherScreen.builtIn(it) }
        val here = front && page && on != null && OtherScreen.pageHere(want, tvs.firstOrNull()?.displayId, seconds.firstOrNull()?.displayId)
        if (here == pageIsHere) return
        pageIsHere = here
        host.pageHere(here)
    }

    private fun show(to: Display, role: ScreenRole) {
        val id = to.displayId
        val s = try { Screen(activity, to, role) } catch (e: RuntimeException) { refuse(id, role, e); return }
        s.setOnDismissListener {
            // Android closes the window itself when its display goes or changes its mode.
            if (shown[id] !== s) return@setOnDismissListener
            shown.remove(id)
            if (!s.wasUp) refused += id
            handler.post { update() }
        }
        shown[id] = s
        try {
            s.show()
            JLog.i(TAG, "${role.name.lowercase()} display: ${describe(to)}")
        } catch (e: RuntimeException) { // InvalidDisplayException, BadTokenException: it went away meanwhile
            shown.remove(id)
            s.dismiss() // it may have the page already
            refuse(id, role, e)
        }
    }

    private fun refuse(id: Int, role: ScreenRole, e: RuntimeException) {
        refused += id
        JLog.w(TAG, "${role.name.lowercase()} display: can't show on $id: $e")
        handler.post { update() } // whether a page is still of use
    }

    private fun describe(d: Display) = "${d.displayId}, ${if (OtherScreen.builtIn(d)) "built in" else "connected"}, type ${OtherScreen.typeOf(d)}, ${d.mode.physicalWidth}x${d.mode.physicalHeight} at " +
        "${"%.2f".format(d.mode.refreshRate)} Hz, modes ${d.supportedModes.joinToString { "${it.physicalWidth}x${it.physicalHeight}@${"%.0f".format(it.refreshRate)}" }}, " +
        "HDR10 ${Hdr.read(d) != null}, deadline ${d.presentationDeadlineNanos / 1000} us"

    private inner class Screen(ctx: Context, display: Display, val role: ScreenRole) : Presentation(ctx, display), SurfaceHolder.Callback2 {
        private val game = role == ScreenRole.Game
        /** What it counted as when the window was made: the size it says can come later, and then it gets a new one. */
        val builtIn = OtherScreen.builtIn(display)
        private val givesKeys = !game && builtIn
        /** It got as far as showing something. */
        var wasUp = false
        private var windowsUp = false
        private var pageView: android.view.View? = null

        override fun onCreate(savedInstanceState: Bundle?) {
            super.onCreate(savedInstanceState)
            val w = window ?: return
            // With the focus it would take the controller from the game screen, and Back would close it. The page on the
            // device's second screen needs that screen's focus: Android lets no other window hide the navigation
            // buttons while another app is open there. It gives the game every press it gets (below).
            if (!givesKeys) w.addFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE)
            else w.addFlags(WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM) // the other app's keyboard stays away
            w.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS)
            w.attributes = w.attributes.apply {
                layoutInDisplayCutoutMode = displayCutoutMode()
                if (game) preferredDisplayModeId = host.modeFor(display)
            }
            // A TV's game mode (HDMI's low latency or content type), only while the game is on it.
            if (game && !builtIn && Build.VERSION.SDK_INT >= 30) {
                w.setPreferMinimalPostProcessing(true)
                JLog.i(TAG, "game mode: asked for, the screen has one: ${display.isMinimalPostProcessingSupported}")
            }
            if (game) { w.setBackgroundDrawable(null); w.takeSurface(this) }
            else {
                w.addFlags(WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED)
                w.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(android.graphics.Color.BLACK))
                pageView = host.pageOn(context)?.also { setContentView(it) }
            }
            if (Build.VERSION.SDK_INT >= 30) {
                w.setDecorFitsSystemWindows(false)
                w.decorView.windowInsetsController?.let {
                    it.systemBarsBehavior = android.view.WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                    it.hide(android.view.WindowInsets.Type.systemBars())
                }
            } else @Suppress("DEPRECATION") {
                w.decorView.systemUiVisibility = android.view.View.SYSTEM_UI_FLAG_FULLSCREEN or android.view.View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                    android.view.View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
            }
        }

        override fun onWindowFocusChanged(hasFocus: Boolean) {
            super.onWindowFocusChanged(hasFocus)
            if (!hasFocus || !givesKeys || Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
            // Android batches moves at the focused window, before this page forwards them.
            // Reapply the game's joystick request to this decor each time focus returns.
            val decor = window?.decorView ?: return
            decor.requestUnbufferedDispatch(InputDevice.SOURCE_CLASS_NONE)
            decor.requestUnbufferedDispatch(InputDevice.SOURCE_CLASS_JOYSTICK)
        }

        fun takesKeys() = givesKeys && isShowing && window?.decorView?.hasWindowFocus() == true

        override fun dispatchTouchEvent(event: android.view.MotionEvent): Boolean {
            if (givesKeys && event.actionMasked == android.view.MotionEvent.ACTION_DOWN) host.pageTouched(event.eventTime)
            return super.dispatchTouchEvent(event)
        }

        /** The controller plays the game, whichever screen was touched last. */
        override fun dispatchKeyEvent(event: android.view.KeyEvent): Boolean {
            if (!givesKeys) return super.dispatchKeyEvent(event)
            keyFromPage = true
            return try { playing()?.dispatchKeyEvent(event) ?: false } finally { keyFromPage = false }
        }
        override fun dispatchGenericMotionEvent(event: android.view.MotionEvent) =
            if (givesKeys && event.isFromSource(android.view.InputDevice.SOURCE_CLASS_JOYSTICK)) playing()?.dispatchGenericMotionEvent(event) ?: false
            else super.dispatchGenericMotionEvent(event)

        /** Our top window that takes keys, but for this one: the game's, or the pause menu or pop-up over it. */
        private fun playing(): android.view.View? {
            // The activity already owns the game decor. A menu or dialog takes
            // its focus, so look up the current top window only in that case.
            activity.window.peekDecorView()?.let { if (it.hasWindowFocus() && it.isShown) return it }
            return android.view.inspector.WindowInspector.getGlobalWindowViews().lastOrNull {
                it !== window?.decorView && it.isShown && it.windowVisibility == android.view.View.VISIBLE &&
                    (it.layoutParams as? WindowManager.LayoutParams)?.let { p -> p.flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE == 0 } == true
            }
        }

        override fun onAttachedToWindow() {
            super.onAttachedToWindow()
            val w = window ?: return
            if (!game) { wasUp = true; return }
            windowsUp = true
            host.windowsOn(OtherWindow(display, if (builtIn) context else atTvSize(context, activity), w.windowManager, w.decorView.windowToken, builtIn))
        }

        /** The surface while there is one, and its size. */
        private var surface: SurfaceHolder? = null
        private var surfaceW = 0
        private var surfaceH = 0
        private var hidden = false

        override fun surfaceCreated(holder: SurfaceHolder) { surface = holder; surfaceW = 0; if (!hidden) moved(holder) }
        override fun surfaceChanged(holder: SurfaceHolder, format: Int, w: Int, h: Int) { surfaceW = w; surfaceH = h; if (!hidden) host.gameMovedSize(holder, w, h) }
        override fun surfaceDestroyed(holder: SurfaceHolder) { surface = null; letGo() }
        private fun moved(holder: SurfaceHolder) { wasUp = true; on = display; gameOn = display.displayId; host.gameMoved(holder, display, requireNotNull(window), builtIn); pageHere() }

        /** Hidden, the window loses its surface at Android's next look; back before that, it still has the old one. */
        fun veil(on: Boolean) {
            if (hidden == on || !game && builtIn) return // a page on the device's second screen is in nobody's way
            hidden = on
            if (on) { letGo(); hide(); return }
            show()
            val s = surface ?: return
            moved(s)
            if (surfaceW > 0) host.gameMovedSize(s, surfaceW, surfaceH)
        }

        // A window whose surface was taken isn't told that it goes when the window closes: the game leaves it first,
        // whoever closes it (Android does when the display goes).
        override fun dismiss() {
            if (windowsUp) { windowsUp = false; host.windowsOn(null) }
            letGo()
            pageView?.let { host.pageOff(it) }
            pageView = null
            super.dismiss()
        }

        private fun letGo() {
            if (on !== display) return
            on = null
            pageHere()
            host.gameCameBack()
        }
        override fun surfaceRedrawNeeded(holder: SurfaceHolder) {}
    }

    companion object { private const val TAG = "Joey64Display" }
}
