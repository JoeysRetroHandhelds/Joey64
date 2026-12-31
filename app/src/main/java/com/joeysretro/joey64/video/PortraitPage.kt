package com.joeysretro.joey64.video

import com.joeysretro.joey64.displayCutoutMode
import android.app.Activity
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager.LayoutParams
import com.joeysretro.joey64.JLog
import com.joeysretro.joey64.NativeBridge
import com.joeysretro.joey64.companion.GamePage
import com.joeysretro.joey64.companion.PagePanel
import java.io.File

/**
 * The game owns the activity surface. Attach the page to its window token like TouchLayer,
 * but only over the spare rectangle. Input still goes to the activity.
 */
internal class PortraitPage(
    private val activity: Activity,
    rom: String,
    private val canShow: () -> Boolean,
    loadingState: () -> Boolean,
    hints: () -> Boolean,
    private val reserved: Boolean,
    private val touchSettings: () -> com.joeysretro.joey64.touch.TouchSettings?,
    private val place: (Boolean) -> Unit,
    private val onAttached: () -> Unit
) {
    private val ui = Handler(Looper.getMainLooper())
    private val decor get() = activity.window.decorView
    private var view: View? = null
    private var bounds: PortraitLayout.Box? = null
    private var lastArea: PortraitLayout.Box? = null
    private var lastSettings: com.joeysretro.joey64.touch.TouchSettings? = null
    private var lastWidth = 0
    private var lastHeight = 0
    private var closed = false
    var placed = false
        private set
    private val page = GamePage(activity, rom, loadingState = loadingState, hints = hints) { changed() }

    private fun changed() {
        if (closed) return
        if (!page.ready || !canShow()) { close(); return }
        // No picture movement until the exact cartridge and all required assets were accepted.
        placed = true
        place(true)
        ui.post(tick)
    }

    private val tick = object : Runnable {
        override fun run() {
            if (closed) return
            if (!canShow() || activity.isFinishing || activity.isDestroyed) { close(); return }
            val edge = NativeBridge.portraitPageEdge()
            if (edge != 0) {
                val ins = decor.rootWindowInsets
                val cut = ins?.displayCutout
                @Suppress("DEPRECATION")
                val bottom = if (Build.VERSION.SDK_INT >= 30)
                    ins?.getInsetsIgnoringVisibility(WindowInsets.Type.navigationBars())?.bottom
                else ins?.stableInsetBottom
                val box = PortraitLayout.below(decor.width, decor.height, edge,
                    cut?.safeInsetLeft ?: 0, cut?.safeInsetRight ?: 0,
                    maxOf(bottom ?: 0, cut?.safeInsetBottom ?: 0))
                if (box == null) { close(); return }
                val settings = touchSettings()
                if (box != lastArea || settings != lastSettings || decor.width != lastWidth || decor.height != lastHeight) {
                    lastArea = box
                    lastSettings = settings
                    lastWidth = decor.width
                    lastHeight = decor.height
                    val fitted = PortraitLayout.fitPage(box, lastWidth, lastHeight, settings)
                    if (bounds != fitted) layout(fitted)
                }
            }
            if (!closed) ui.postDelayed(this, 64)
        }
    }

    private fun layout(box: PortraitLayout.Box) {
        val lp = LayoutParams(box.width, box.height, LayoutParams.TYPE_APPLICATION_PANEL,
            LayoutParams.FLAG_NOT_FOCUSABLE or LayoutParams.FLAG_NOT_TOUCHABLE or
                LayoutParams.FLAG_LAYOUT_NO_LIMITS or LayoutParams.FLAG_HARDWARE_ACCELERATED, PixelFormat.OPAQUE).apply {
            token = decor.windowToken
            gravity = Gravity.TOP or Gravity.LEFT
            x = box.left
            y = box.top
            layoutInDisplayCutoutMode = displayCutoutMode()
            if (Build.VERSION.SDK_INT >= 30) setFitInsetsTypes(0)
        }
        try {
            val old = view
            if (old == null) {
                val panel = page.attach(activity) ?: return close()
                (panel as? PagePanel)?.belowGame = true
                view = panel
                activity.windowManager.addView(panel, lp)
                onAttached()
            } else activity.windowManager.updateViewLayout(old, lp)
            bounds = box
        } catch (e: Exception) {
            JLog.w("Joey64Page", "No portrait panel: $e")
            close()
        } catch (e: OutOfMemoryError) {
            JLog.w("Joey64Page", "No portrait panel: $e")
            close()
        }
    }

    fun close() {
        if (closed) return
        closed = true
        ui.removeCallbacks(tick)
        view?.let {
            page.detach(it)
            try { activity.windowManager.removeViewImmediate(it) } catch (_: Exception) {}
        }
        view = null
        page.close()
        if (placed || reserved) {
            placed = false
            place(false)
        }
    }
}
