package com.joeysretro.joey64.video

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLSurface
import android.opengl.GLES30
import android.opengl.GLUtils
import android.os.Handler
import android.os.HandlerThread
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.Window
import com.joeysretro.joey64.JLog

/**
 * The HDR calibration's picture when no game that can show HDR is up: the sun, or Joey64's own test picture, drawn in
 * HDR10 with the same sums as shaders/post_hdr.comp. [failed]: this screen or its driver gave no HDR10 surface.
 */
class HdrPreview(ctx: Context, private val win: Window, private val screen: HdrScreen, private val onFailed: () -> Unit) : SurfaceView(ctx), HdrGame, SurfaceHolder.Callback {
    private class Look(val on: Boolean, val white: Int, val peak: Int, val sun: Int)

    private val thread = HandlerThread("joey64-hdr-preview").apply { start() }
    private val gl = Handler(thread.looper)
    private var look = Look(true, 200, 400, 0) // main thread; each draw gets its own copy

    init { holder.setFormat(android.graphics.PixelFormat.RGBA_1010102); holder.addCallback(this) }

    override fun show(on: Boolean, white: Int, peak: Int, sun: Int) {
        look = Look(on, white, peak, sun)
        Hdr.window(win, screen, on, white, if (sun > 0) Hdr.TOP else peak)
        HdrDim.set(if (on) Hdr.menuDim(screen, white) else 1f)
        redraw()
    }

    override fun saved() {}

    /** The page is closing: the menus and the window back to normal. */
    fun close() {
        Hdr.window(win, screen, false, 1, 1)
        HdrDim.set(1f)
        gl.post { drop() }
        thread.quitSafely()
    }

    private fun redraw() { val l = look; val s = holder.surface; if (s.isValid) gl.post { draw(s, l) } }

    override fun surfaceCreated(h: SurfaceHolder) {}
    override fun surfaceChanged(h: SurfaceHolder, format: Int, w: Int, ht: Int) { gl.post { width = w; height = ht; dropSurface() }; redraw() }
    override fun surfaceDestroyed(h: SurfaceHolder) {
        // The surface may not be drawn on once this returns.
        val done = java.util.concurrent.CountDownLatch(1)
        if (gl.post { dropSurface(); done.countDown() }) try { done.await(1, java.util.concurrent.TimeUnit.SECONDS) } catch (e: InterruptedException) {}
    }

    // Everything under here runs on the thread.
    private var width = 0
    private var height = 0
    private var display: EGLDisplay = EGL14.EGL_NO_DISPLAY
    private var config: EGLConfig? = null
    private var context: EGLContext = EGL14.EGL_NO_CONTEXT
    private var surface: EGLSurface = EGL14.EGL_NO_SURFACE
    private var hdrSurface = false
    private var program = 0
    private var gaveUp = false

    private fun giveUp(why: String) {
        if (gaveUp) return
        gaveUp = true
        JLog.e(TAG, "HDR calibration: $why (EGL 0x${Integer.toHexString(EGL14.eglGetError())})")
        post { onFailed() }
    }

    private fun draw(target: android.view.Surface, l: Look) {
        if (gaveUp || width <= 0 || height <= 0 || !target.isValid) return
        if (context == EGL14.EGL_NO_CONTEXT && !start()) return
        if (surface == EGL14.EGL_NO_SURFACE || hdrSurface != l.on) {
            dropSurface()
            val space = if (l.on) intArrayOf(EGL_GL_COLORSPACE, EGL_BT2020_PQ, EGL14.EGL_NONE) else intArrayOf(EGL14.EGL_NONE)
            surface = try { EGL14.eglCreateWindowSurface(display, config, target, space, 0) } catch (e: IllegalArgumentException) { EGL14.EGL_NO_SURFACE }
            if (surface == EGL14.EGL_NO_SURFACE) return giveUp("no ${if (l.on) "HDR10" else "normal"} surface")
            hdrSurface = l.on
            if (!EGL14.eglMakeCurrent(display, surface, surface, context)) return giveUp("can't use the surface")
            if (program == 0) { program = build() ?: return giveUp("the shader didn't build"); picture(width, height) }
        }
        if (l.on) metadata(if (l.sun > 0) Hdr.TOP else l.peak)
        GLES30.glViewport(0, 0, width, height)
        GLES30.glUseProgram(program)
        GLES30.glUniform4f(GLES30.glGetUniformLocation(program, "look"), if (l.on) 1f else 0f, l.white.toFloat(), l.peak.toFloat(), l.sun.toFloat())
        GLES30.glUniform2f(GLES30.glGetUniformLocation(program, "size"), width.toFloat(), height.toFloat())
        GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, 3)
        EGL14.eglSwapBuffers(display, surface)
    }

    private fun start(): Boolean {
        display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        val v = IntArray(2)
        if (!EGL14.eglInitialize(display, v, 0, v, 1)) { giveUp("no EGL"); return false }
        if ("EGL_EXT_gl_colorspace_bt2020_pq" !in (EGL14.eglQueryString(display, EGL14.EGL_EXTENSIONS) ?: "")) { giveUp("the driver has no HDR10 surfaces"); return false }
        val got = arrayOfNulls<EGLConfig>(1); val n = IntArray(1)
        EGL14.eglChooseConfig(display, intArrayOf(EGL14.EGL_RED_SIZE, 10, EGL14.EGL_GREEN_SIZE, 10, EGL14.EGL_BLUE_SIZE, 10, EGL14.EGL_ALPHA_SIZE, 2,
            EGL14.EGL_RENDERABLE_TYPE, 0x40, EGL14.EGL_SURFACE_TYPE, EGL14.EGL_WINDOW_BIT, EGL14.EGL_NONE), 0, got, 0, 1, n, 0)
        config = got[0]
        if (n[0] < 1 || config == null) { giveUp("no 10-bit config"); return false }
        context = EGL14.eglCreateContext(display, config, EGL14.EGL_NO_CONTEXT, intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 3, EGL14.EGL_NONE), 0)
        if (context == EGL14.EGL_NO_CONTEXT) { giveUp("no context"); return false }
        return true
    }

    private fun metadata(peak: Int) {
        // BT.2020 and D65, then the light, each in 1/50000.
        val v = floatArrayOf(.708f, .292f, .170f, .797f, .131f, .046f, .3127f, .3290f, peak.toFloat(), 0.005f)
        for (i in v.indices) EGL14.eglSurfaceAttrib(display, surface, 0x3341 + i, (v[i] * 50000).toInt())
        EGL14.eglSurfaceAttrib(display, surface, 0x3360, peak * 50000)
        EGL14.eglSurfaceAttrib(display, surface, 0x3361, minOf(peak, 400) * 50000)
        EGL14.eglGetError() // a driver without the metadata's attributes keeps drawing
    }

    private fun picture(w: Int, h: Int) {
        val bmp = testPicture(w, h)
        val t = IntArray(1)
        GLES30.glGenTextures(1, t, 0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, t[0])
        for (p in intArrayOf(GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_TEXTURE_MAG_FILTER)) GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, p, GLES30.GL_LINEAR)
        for (p in intArrayOf(GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_TEXTURE_WRAP_T)) GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, p, GLES30.GL_CLAMP_TO_EDGE)
        GLUtils.texImage2D(GLES30.GL_TEXTURE_2D, 0, bmp, 0)
        bmp.recycle()
    }

    private fun build(): Int? {
        fun one(type: Int, src: String): Int {
            val s = GLES30.glCreateShader(type)
            GLES30.glShaderSource(s, src); GLES30.glCompileShader(s)
            val ok = IntArray(1); GLES30.glGetShaderiv(s, GLES30.GL_COMPILE_STATUS, ok, 0)
            if (ok[0] == 0) { JLog.e(TAG, "HDR calibration: ${GLES30.glGetShaderInfoLog(s)}"); return 0 }
            return s
        }
        val v = one(GLES30.GL_VERTEX_SHADER, VERTEX); val f = one(GLES30.GL_FRAGMENT_SHADER, FRAGMENT)
        if (v == 0 || f == 0) return null
        val p = GLES30.glCreateProgram()
        GLES30.glAttachShader(p, v); GLES30.glAttachShader(p, f); GLES30.glLinkProgram(p)
        val ok = IntArray(1); GLES30.glGetProgramiv(p, GLES30.GL_LINK_STATUS, ok, 0)
        return p.takeIf { ok[0] != 0 }
    }

    private fun dropSurface() {
        if (surface == EGL14.EGL_NO_SURFACE) return
        EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
        EGL14.eglDestroySurface(display, surface)
        surface = EGL14.EGL_NO_SURFACE
    }

    private fun drop() {
        dropSurface()
        if (context != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(display, context)
        context = EGL14.EGL_NO_CONTEXT
        gaveUp = true
        EGL14.eglReleaseThread()
    }

    companion object {
        private const val TAG = "Joey64Video"
        private const val EGL_GL_COLORSPACE = 0x309D
        private const val EGL_BT2020_PQ = 0x3340

        private const val VERTEX = """#version 300 es
void main() { gl_Position = vec4(gl_VertexID == 1 ? 3.0 : -1.0, gl_VertexID == 2 ? 3.0 : -1.0, 0.0, 1.0); }"""

        /** shaders/post_hdr.comp's sums (HdrTest compares the numbers in both). look: on, paper, peak, sun. */
        internal const val FRAGMENT = """#version 300 es
precision highp float;
uniform sampler2D img;
uniform vec4 look;
uniform vec2 size;
out vec4 o;
vec3 toPq(vec3 nits) {
    vec3 y = pow(clamp(nits / 10000.0, 0.0, 1.0), vec3(0.1593017578125));
    return pow((0.8359375 + 18.8515625 * y) / (1.0 + 18.6875 * y), vec3(78.84375));
}
bool inSun(vec2 p) {
    float r = length(p);
    if (r < 0.050) return true;
    if (r < 0.068 || r > 0.105) return false;
    float turn = 0.7853981634, a = atan(p.y, p.x), off = a - turn * round(a / turn);
    return abs(sin(off)) * r < 0.0065;
}
void main() {
    vec2 at = vec2(gl_FragCoord.x, size.y - gl_FragCoord.y);
    vec4 px = texture(img, at / size);
    if (look.x < 0.5) { o = vec4(px.rgb, 1.0); return; }
    vec3 nits;
    if (look.w > 0.0) {
        vec2 d = (at - vec2(0.5, 0.42) * size) / size.y;
        nits = vec3(abs(d.x) > 0.22 || abs(d.y) > 0.16 ? 0.0 : inSun(d) ? look.w : 10000.0);
    } else {
        vec3 c = pow(px.rgb, vec3(2.2));
        float over = max(max(c.r, max(c.g, c.b)) - 0.5, 0.0) * 2.0;
        nits = c * look.y * (1.0 + (max(look.z / look.y, 1.0) - 1.0) * over * over);
    }
    mat3 to2020 = mat3(0.6274, 0.0691, 0.0164, 0.3293, 0.9195, 0.0880, 0.0433, 0.0114, 0.8956);
    o = vec4(toPq(to2020 * nits), 1.0);
}"""

        /** Sky, sun, hills, earth, a sign and eight steps from black to white; 4:3 in the middle, as a game. */
        fun testPicture(w: Int, h: Int): Bitmap {
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val c = Canvas(bmp)
            c.drawColor(Color.BLACK)
            val pw = minOf(w.toFloat(), h * 4f / 3f); val ph = pw * 3f / 4f
            c.translate((w - pw) / 2, (h - ph) / 2)
            c.clipRect(0f, 0f, pw, ph)
            c.scale(pw / 640f, ph / 480f)
            val p = Paint(Paint.ANTI_ALIAS_FLAG)
            p.shader = LinearGradient(0f, 0f, 0f, 300f, Color.rgb(58, 112, 190), Color.rgb(150, 192, 228), Shader.TileMode.CLAMP)
            c.drawRect(0f, 0f, 640f, 480f, p); p.shader = null
            p.color = Color.WHITE; c.drawCircle(500f, 90f, 34f, p)
            fun hill(color: Int, vararg xy: Float) {
                p.color = color
                c.drawPath(Path().apply { moveTo(0f, 480f); lineTo(0f, xy[0]); cubicTo(xy[1], xy[2], xy[3], xy[4], 640f, xy[5]); lineTo(640f, 480f); close() }, p)
            }
            hill(Color.rgb(70, 130, 62), 260f, 180f, 170f, 380f, 330f, 230f)
            hill(Color.rgb(48, 98, 46), 320f, 200f, 270f, 430f, 350f, 300f)
            hill(Color.rgb(104, 74, 46), 390f, 220f, 360f, 430f, 400f, 370f)
            p.color = Color.rgb(84, 58, 36); c.drawRect(142f, 300f, 154f, 390f, p)
            p.color = Color.rgb(128, 128, 128); c.drawRoundRect(88f, 232f, 208f, 306f, 8f, 8f, p)
            p.color = Color.rgb(30, 30, 30); p.textSize = 44f; p.isFakeBoldText = true; p.textAlign = Paint.Align.CENTER
            c.drawText("J64", 148f, 285f, p)
            for (i in 0..7) { val g = i * 255 / 7; p.color = Color.rgb(g, g, g); c.drawRect(300f + i * 38f, 330f, 338f + i * 38f, 368f, p) }
            return bmp
        }
    }
}
