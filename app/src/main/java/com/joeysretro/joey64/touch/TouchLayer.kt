package com.joeysretro.joey64.touch

import com.joeysretro.joey64.displayCutoutMode
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.graphics.Canvas
import android.graphics.PixelFormat
import android.graphics.Rect
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.MotionEvent
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import com.joeysretro.joey64.JLog
import com.joeysretro.joey64.controls.HotkeyAction

/**
 * The touch controls over the game (mockup 2026-11-09). The game draws straight into the activity's
 * window, so the controls are a panel window of their own over it that takes touches but never focus (the pad
 * still goes to the game). While they're hidden (a controller was used, or Hide when not touched) the window is
 * removed, and the next touch on the game's window ([touchedWhileHidden]) brings them back without pressing.
 */
class TouchLayer(private val activity: Activity, private val host: Host) {
    interface Host {
        /** Player 1's buttons and stick from touch changed (bits: RetroPad; stick: null when no finger is on it). */
        fun onTouchInput(bits: Int, stick: Pair<Float, Float>?)
        fun onTouchAction(c: TouchControl, down: Boolean)
        /** [c]'s press was taken away (TouchInput.Listener.onCancelled). */
        fun onTouchCancelled(c: TouchControl) = onTouchAction(c, false)
        /** [TouchInput.Listener.follows]. */
        fun touchFollows(a: HotkeyAction?): Boolean = TouchActions.edges(a)
        /** The actions that are on now: their buttons stay yellow. */
        fun touchActionsOn(): Set<HotkeyAction> = emptySet()
        /** A closing lid's touch was taken back (LidTouch): [bits], the buttons it pressed, must not reach the game. */
        fun onTouchTakenBack(bits: Int)
        /** One finger came down and went up on no control, at these screen points. */
        fun onEmptyTap(downX: Float, downY: Float, upX: Float, upY: Float)
    }

    private val handler = Handler(Looper.getMainLooper())
    private var settings = TouchSettings()
    private var added = false
    /** Hidden by a controller's press or by Hide when not touched; the next touch shows them. */
    private var hidden = false
    /** Off while the pause menu or another screen is over the game. */
    private var active = false
    private var lastBits = 0
    private var lastStick: Pair<Float, Float>? = null
    /** A lone finger that came down on no control: where (raw screen points), for [Host.onEmptyTap]. */
    private var emptyDown: Pair<Float, Float>? = null

    private val vibrator: Vibrator? = try {
        if (Build.VERSION.SDK_INT >= 31) (activity.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager).defaultVibrator
        else @Suppress("DEPRECATION") (activity.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator)
    } catch (e: Exception) { null }

    // The vibrator service can block for milliseconds. Send the buttons first,
    // then request the tick without blocking the next finger or waiting for a redraw.
    private var pendingTicks = 0
    private var feedback: Handler? = null
    private val tick = Runnable {
        try { vibrator?.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_TICK)) } catch (e: Exception) {}
    }

    private val input = TouchInput(object : TouchInput.Listener {
        override fun follows(a: HotkeyAction?) = host.touchFollows(a)
        override fun onAction(c: TouchControl, down: Boolean) {
            if (TouchActions.held(c.action)) hold(c, down) else host.onTouchAction(c, down)
        }
        override fun onCancelled(c: TouchControl) {
            if (TouchActions.held(c.action)) hold(c, false) else host.onTouchCancelled(c)
        }
        override fun onPress() {
            if (settings.haptics && vibrator != null) pendingTicks++
        }
    })

    /** Reset game and Quit game: when each one's press began; it goes off once [TouchActions.HOLD_MS] have passed. */
    private val holdSince = HashMap<HotkeyAction, Long>()
    private val holdDone = HashMap<HotkeyAction, Runnable>()

    private fun hold(c: TouchControl, down: Boolean) {
        val a = c.action ?: return
        holdDone.remove(a)?.let { handler.removeCallbacks(it) }
        holdSince.remove(a)
        if (down) {
            holdSince[a] = android.os.SystemClock.uptimeMillis()
            val done = Runnable { holdDone.remove(a); holdSince.remove(a); view.invalidate(); host.onTouchAction(c, true) }
            holdDone[a] = done
            handler.postDelayed(done, TouchActions.HOLD_MS)
        }
        view.invalidate()
    }

    /** How full each held button is, 0 to 1. */
    private fun holdFill(): Map<HotkeyAction, Float> {
        val now = android.os.SystemClock.uptimeMillis()
        return holdSince.mapValues { ((now - it.value).toFloat() / TouchActions.HOLD_MS).coerceIn(0f, 1f) }
    }

    private var on: Set<HotkeyAction> = emptySet()

    /** Something an action switches may have changed: the buttons of what's on are drawn yellow. */
    fun actionsChanged() {
        if (!added) return
        val now = host.touchActionsOn()
        if (now != on) { on = now; view.invalidate() }
    }

    private val fadeOut = Runnable { if (!input.holding) hide("not touched") else touched() }

    private val view: View = object : View(activity) {
        val draw = TouchDraw(activity)
        override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) { setupInput() }
        override fun onAttachedToWindow() { super.onAttachedToWindow(); keepBarsHidden(this) }
        override fun onDraw(canvas: Canvas) {
            on = host.touchActionsOn()
            draw.draw(canvas, controls, width.toFloat(), height.toFloat(), portrait(), settings.opacity, settings.colours,
                input.drawState().copy(on = on, fill = holdFill()))
            if (holdSince.isNotEmpty()) postInvalidateOnAnimation()
        }
        @SuppressLint("ClickableViewAccessibility")
        val lid = com.joeysretro.joey64.controls.LidTouch()
        override fun onTouchEvent(e: MotionEvent): Boolean {
            when (lid.verdict(e)) {
                com.joeysretro.joey64.controls.LidTouch.Verdict.DROP -> return true
                com.joeysretro.joey64.controls.LidTouch.Verdict.CANCEL -> { val was = input.buttonBits(); input.cancel(); emptyDown = null; send(); host.onTouchTakenBack(was); invalidate(); return true }
                com.joeysretro.joey64.controls.LidTouch.Verdict.PASS -> {}
            }
            val i = e.actionIndex
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                    input.down(e.getPointerId(i), e.getX(i), e.getY(i))
                    emptyDown = if (e.actionMasked == MotionEvent.ACTION_DOWN && input.holdsNothing(e.getPointerId(i))) e.rawX to e.rawY else null
                }
                MotionEvent.ACTION_MOVE -> for (k in 0 until e.pointerCount) input.move(e.getPointerId(k), e.getX(k), e.getY(k))
                MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> {
                    val id = e.getPointerId(i)
                    val tap = emptyDown?.takeIf { e.actionMasked == MotionEvent.ACTION_UP && input.holdsNothing(id) }
                    input.up(id)
                    emptyDown = null
                    if (tap != null) { send(); host.onEmptyTap(tap.first, tap.second, e.rawX, e.rawY); return true }
                }
                MotionEvent.ACTION_CANCEL -> { input.cancel(); emptyDown = null }
            }
            touched()
            send()
            invalidate()
            return true
        }
    }

    private var controls = emptyList<TouchControl>()

    private fun portrait(): Boolean = view.height >= view.width

    private fun setupInput() {
        controls = settings.resolved(portrait(), view.width.toFloat(), view.height.toFloat())
        input.setup(controls, view.width.toFloat(), view.height.toFloat(), portrait(), settings)
        view.systemGestureExclusionRects = TouchLayouts.backSwipeRects(controls, view.width.toFloat(), view.height.toFloat(), portrait(), settings.stick)
            .map { Rect(it[0].toInt(), it[1].toInt(), it[2].toInt(), it[3].toInt()) }
        // A turn or resize lets every finger go (TouchInput.setup): the game hears it now (settings audit 2026-12-10, T4).
        send()
    }

    /** The settings for this play (All games, or the game's own); shown at once unless they're for when no controller is in use. */
    fun apply(s: TouchSettings, controllerConnected: Boolean) {
        settings = s
        hidden = s.show == TouchShow.NoController && controllerConnected
        setupInput()
        view.invalidate()
        update()
        JLog.i(TAG, "touch controls: ${s.show.name}${if (hidden) ", hidden until the screen is touched" else ""}")
    }

    /** Changed settings (the pause menu's Controls): shown or hidden as they were, unless Show touch controls changed. */
    fun reapply(s: TouchSettings) {
        val was = settings
        settings = s
        if (s.show != was.show) hidden = false
        setupInput()
        view.invalidate()
        update()
    }

    /** Shown now, whatever hid them (Use touch controls when a controller disconnects). */
    fun showNow() {
        hidden = false
        update()
    }

    /** The game is playing (true) or something is over it (false: the pause menu, a page). */
    fun setActive(on: Boolean) {
        if (active == on) return
        active = on
        if (!on) release()
        update()
    }

    /** A controller was used: When no controller hides them. */
    fun controllerUsed() {
        if (settings.show == TouchShow.NoController && !hidden && added) hide("a controller was used")
    }

    /**
     * A touch on the game's own window, so the controls are hidden: they come back, and the touch presses
     * nothing. True when it was taken.
     */
    fun touchedWhileHidden(e: MotionEvent): Boolean {
        if (!active || settings.show == TouchShow.Never) return false
        if (e.actionMasked == MotionEvent.ACTION_DOWN && hidden) {
            hidden = false
            update()
            touched()
            JLog.i(TAG, "touch controls back")
        }
        return true
    }

    val showing: Boolean get() = added

    /** Over a window that was put on the game's after this one, or up at last when Android refused it before. */
    fun raise() {
        if (added) { release(); try { activity.windowManager.removeViewImmediate(view) } catch (e: Exception) {}; added = false }
        update()
    }

    /** They are up whenever nothing covers the game, so also while the pause menu has them put away. */
    val inUse: Boolean get() = !hidden && settings.show != TouchShow.Never

    private fun hide(why: String) {
        hidden = true
        release()
        update()
        JLog.i(TAG, "touch controls hidden: $why")
    }

    private fun touched() {
        handler.removeCallbacks(fadeOut)
        if (settings.hideAfter > 0) handler.postDelayed(fadeOut, settings.hideAfter * 1000L)
    }

    /** Every finger lets go of what it holds; the layer stays up, for a new press. */
    fun letGo() { if (added) release() }

    private fun release() {
        input.cancel()
        send()
        view.invalidate()
    }

    private fun send() {
        val bits = input.buttonBits(); val stick = input.stick()
        if (bits != lastBits || stick != lastStick) {
            lastBits = bits; lastStick = stick
            host.onTouchInput(bits, stick)
        }
        val count = pendingTicks
        pendingTicks = 0
        if (count == 0 || !active || !added || !settings.haptics) return
        val queue = feedback ?: android.os.HandlerThread("Touch feedback").let {
            it.start()
            Handler(it.looper).also { h -> feedback = h }
        }
        repeat(count) { queue.post(tick) }
    }

    /**
     * Android honours only 200 dp a side of the places kept off its Back swipe, unless the window itself asks for hidden
     * bars that a swipe brings back for a moment, as the game's own window does.
     */
    private fun keepBarsHidden(v: View) {
        if (Build.VERSION.SDK_INT >= 30) v.windowInsetsController?.let {
            it.hide(WindowInsets.Type.systemBars())
            it.systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        } else @Suppress("DEPRECATION") {
            v.systemUiVisibility = View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
        }
    }

    private fun update() {
        val want = active && inUse
        if (want == added) return
        if (want) {
            val lp = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_PANEL,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                    WindowManager.LayoutParams.FLAG_SPLIT_TOUCH,
                PixelFormat.TRANSLUCENT,
            ).apply {
                token = activity.window.decorView.windowToken
                layoutInDisplayCutoutMode = displayCutoutMode()
                title = "Joey64 touch controls"
            }
            try { activity.windowManager.addView(view, lp); added = true; com.joeysretro.joey64.video.HdrDim.attach(view); touched() }
            catch (e: Exception) { JLog.e(TAG, "touch controls: can't add their window: $e") }
        } else {
            handler.removeCallbacks(fadeOut)
            feedback?.looper?.quit()
            feedback = null
            try { activity.windowManager.removeView(view) } catch (e: Exception) {}
            added = false
        }
    }

    fun destroy() {
        active = false
        release()
        update()
    }

    companion object { private const val TAG = "Joey64" }
}
