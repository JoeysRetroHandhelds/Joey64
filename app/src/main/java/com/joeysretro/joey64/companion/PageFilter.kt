package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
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

/** The UI owns the page model. Only a finished bitmap ever crosses to the EGL worker.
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
        if (!panel.isHardwareAccelerated) return
        val next = Layer(setup, nativeSize)
        layer = next
        panel.addView(next.view, -1, -1)
    }

    private inner class Layer(val setup: ShaderSetup, val small: Boolean) : TextureView.SurfaceTextureListener {
        val view = TextureView(panel.context).apply {
            isOpaque = true
            alpha = 0f
            surfaceTextureListener = this@Layer
        }
        val main = Handler(Looper.getMainLooper())
        var visible = false
        var worker: Handler? = null
        var handle = 0L // worker only
        var frame: Bitmap? = null
        var busy = false
        var dirty = true
        private val render = Runnable { draw() }

        override fun onSurfaceTextureAvailable(texture: SurfaceTexture, w: Int, h: Int) {
            if (layer !== this) return
            val surface = Surface(texture)
            val thread = HandlerThread("Page shader", android.os.Process.THREAD_PRIORITY_BACKGROUND)
            thread.start()
            val queue = Handler(thread.looper)
            worker = queue
            queue.post {
                try { handle = NativeBridge.pageOpen(surface) } finally { surface.release() }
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
            return true
        }
        fun close() {
            panel.removeCallbacks(render)
            val queue = worker ?: return
            worker = null
            visible = false
            busy = false
            frame = null
            queue.post {
                NativeBridge.pageClose(handle)
                queue.looper.quitSafely()
            }
        }
        fun request() {
            dirty = true
            if (!visible) panel.invalidate()
            if (worker != null && !busy) {
                panel.removeCallbacks(render)
                panel.postOnAnimation(render)
            }
        }
        fun draw() {
            val queue = worker ?: return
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
            val canvas = Canvas(bitmap)
            bitmap.eraseColor(android.graphics.Color.BLACK)
            canvas.translate(bitmap.width * .5f, bitmap.height * .5f)
            val inset = if (setup.slang != null) .90f else .96f
            canvas.scale(bitmap.width * inset / w, -bitmap.height * inset / h)
            canvas.translate(-w * .5f, -h * .5f)
            paint(canvas)
            dirty = false
            busy = true
            queue.post {
                val ok = handle != 0L && NativeBridge.pageDraw(handle, bitmap, setup.slang != null)
                main.post {
                    if (worker === queue && layer === this) {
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
        val scale = minOf(1f, (if (small) 320f else 1280f) / w, (if (small) 240f else 1080f) / h)
        return (w * scale + .5f).toInt().coerceAtLeast(1) to (h * scale + .5f).toInt().coerceAtLeast(1)
    }
}
