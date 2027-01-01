package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Picture
import android.graphics.SurfaceTexture
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.view.Surface
import android.view.TextureView
import android.widget.FrameLayout
import com.joeysretro.joey64.JLog
import com.joeysretro.joey64.NativeBridge
import com.joeysretro.joey64.video.ShaderSetup

/** The UI owns the page model. Only recorded drawing commands cross to the EGL worker.
 * One in flight, newest state wins. No timer or work while the picture stands still. */
internal class PageFilter(private val panel: FrameLayout, private val paint: (Canvas) -> Unit) {
    companion object {
        private val active = mutableSetOf<PageFilter>()
        private var shader: ShaderSetup? = null
        private var nativeSize = false
        fun select(next: ShaderSetup?, small: Boolean = false) {
            if (shader == next && small == nativeSize) return
            shader = next
            nativeSize = small
            active.toList().forEach { it.restart() }
        }
    }

    private var layer: Layer? = null
    val showing get() = layer?.visible == true
    fun attach() { active.add(this); restart() }
    fun detach() { active.remove(this); stop() }
    fun changed() {
        val current = layer
        if (current == null) panel.invalidate() else current.request()
    }
    private fun stop() {
        val old = layer ?: return
        layer = null
        old.close()
        panel.removeView(old.view)
        panel.invalidate()
    }
    private fun restart() {
        stop()
        val setup = shader ?: return
        if (!panel.isHardwareAccelerated) {
            JLog.w("Joey64Page", "software window, drawing unfiltered")
            return
        }
        val next = Layer(setup, nativeSize)
        layer = next
        panel.addView(next.view, -1, -1)
    }

    private inner class Layer(val setup: ShaderSetup, val small: Boolean) : TextureView.SurfaceTextureListener {
        val view = TextureView(panel.context).apply {
            isOpaque = true
            // Keep TextureView in the draw traversal until its first buffer arrives.
            alpha = 1f / 255f
            surfaceTextureListener = this@Layer
        }
        val main = Handler(Looper.getMainLooper())
        var visible = false
        var worker: Session? = null
        // Each surface lifetime owns one context. A replacement can arrive before close ran.
        inner class Session(thread: HandlerThread) {
            val queue = Handler(thread.looper)
            var handle = 0L
        }
        var frame: Bitmap? = null
        var busy = false
        var scheduled = false
        var dirty = true
        private val render = Runnable { draw() }

        override fun onSurfaceTextureAvailable(texture: SurfaceTexture, w: Int, h: Int) {
            if (layer !== this) return
            val surface = Surface(texture)
            val thread = HandlerThread("Page shader", android.os.Process.THREAD_PRIORITY_BACKGROUND)
            thread.start()
            val session = Session(thread)
            worker = session
            session.queue.post {
                try { session.handle = NativeBridge.pageOpen(surface) } finally { surface.release() }
            }
            request()
        }
        override fun onSurfaceTextureSizeChanged(texture: SurfaceTexture, w: Int, h: Int) = request()
        override fun onSurfaceTextureUpdated(texture: SurfaceTexture) {
            if (!visible && layer === this) {
                visible = true
                view.alpha = 1f
                panel.invalidate()
            }
        }
        override fun onSurfaceTextureDestroyed(texture: SurfaceTexture): Boolean {
            close()
            view.alpha = 1f / 255f
            panel.invalidate()
            return true
        }
        fun close() {
            panel.removeCallbacks(render)
            val session = worker ?: return
            worker = null
            visible = false
            busy = false
            scheduled = false
            frame = null
            session.queue.post {
                NativeBridge.pageClose(session.handle)
                session.queue.looper.quitSafely()
            }
        }
        fun request() {
            dirty = true
            if (!visible) panel.invalidate()
            if (worker != null && !busy && !scheduled) {
                scheduled = true
                panel.postOnAnimation(render)
            }
        }
        fun draw() {
            scheduled = false
            val session = worker ?: return
            val w = panel.width
            val h = panel.height
            if (w <= 0 || h <= 0 || !dirty || busy || layer !== this) return
            val size = PageInput.size(w, h, small)
            val bitmap = try {
                frame?.takeIf { it.width == size.first && it.height == size.second }
                    ?: Bitmap.createBitmap(size.first, size.second, Bitmap.Config.ARGB_8888).also {
                        frame = it
                        JLog.i("Joey64Page", "shader input ${it.width}x${it.height} to ${w}x$h")
                    }
            } catch (_: OutOfMemoryError) { stop(); return }
            // Keep the mutable page model and the view on the UI thread. Recording
            // snapshots the drawing operations without rasterizing a full screen
            // of filtered bitmaps on the thread that also delivers pad input.
            val picture = Picture()
            val canvas = picture.beginRecording(bitmap.width, bitmap.height)
            canvas.translate(bitmap.width * .5f, bitmap.height * .5f)
            val inset = when {
                setup.slang != null -> .90f
                "crt_heavy" in setup.stack -> .96f
                else -> 1f
            }
            canvas.scale(bitmap.width * inset / w, -bitmap.height * inset / h)
            canvas.translate(-w * .5f, -h * .5f)
            paint(canvas)
            picture.endRecording()
            dirty = false
            busy = true
            session.queue.post {
                val handle = session.handle
                val ok = try {
                    bitmap.eraseColor(android.graphics.Color.BLACK)
                    picture.draw(Canvas(bitmap))
                    handle != 0L && NativeBridge.pageDraw(handle, bitmap, setup.slang != null)
                } catch (_: OutOfMemoryError) { false }
                catch (_: RuntimeException) { false }
                main.post {
                    if (worker === session && layer === this) {
                        busy = false
                        if (!ok) {
                            JLog.e("Joey64Page", "shader unavailable, drawing unfiltered")
                            stop()
                        } else if (dirty) request()
                    }
                }
            }
        }
    }
}

internal object PageInput {
    fun size(w: Int, h: Int, small: Boolean): Pair<Int, Int> {
        require(w > 0 && h > 0)
        // Source-relative passes need a bounded input. At 320x240 small inventory digits
        // have just four rows. Use the high-resolution N64 raster as the upper bound.
        val scale = minOf(1f, (if (small) 640f else 1280f) / w, (if (small) 480f else 1080f) / h)
        return (w * scale + .5f).toInt().coerceAtLeast(1) to (h * scale + .5f).toInt().coerceAtLeast(1)
    }
}
