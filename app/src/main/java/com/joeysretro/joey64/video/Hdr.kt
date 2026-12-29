package com.joeysretro.joey64.video

import android.content.Context
import android.os.Build
import android.view.Display
import android.view.Window
import android.view.WindowManager
import com.joeysretro.joey64.JLog
import org.json.JSONObject
import java.io.File
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * One screen that takes HDR10, as Android describes it. [id] names the screen on this device: a TV or a second screen has
 * numbers of its own. [ratio]: Android itself keeps normal content where it was next to HDR (an HDR/SDR ratio, from
 * Android 14); without it the game window runs at full brightness and normal white is placed by its nits ([Hdr.raise]).
 */
data class HdrScreen(val id: String, val peak: Float, val average: Float, val min: Float, val types: List<Int>, val ratio: Boolean,
                     val temporary: SessionPick? = null)

/** A generic HDMI display with no usable product identity keeps its numbers only for this connection. */
class SessionPick { var value = HdrPick() }

/** Null route means local. A TV route with a null screen is SDR and must hide the local calibration. */
class TvHdr(val screen: HdrScreen?) {
    fun accepts(current: TvHdr?) = current === this && screen != null
}

/**
 * What the player picked for one screen. [peak] 0: what the screen reports. [white]: normal white against what the
 * brightness setting alone gives, so it moves with the setting. [gone]: whether the calibration's sun ever went away.
 */
data class HdrPick(val peak: Int = 0, val white: Float = 1f, val gone: Boolean? = null, val answer: String = "", val asked: Boolean = false,
                   val done: Boolean = false, val failed: Boolean = false)

/** Settings › Video › HDR (hdr-calibrate mockup 2026-12-25): the numbers, in nits, and the window's side of it. */
object Hdr {
    fun available(screen: HdrScreen?, parallel: Boolean, failed: Boolean): Boolean =
        screen != null && parallel && !failed
    const val LOW = 100
    const val HIGH = 2000
    const val PEAK_STEP = 10
    const val WHITE_STEP = 5
    /** [HdrPick.white]'s range: 1 nit on the brightest screen at full brightness, [HIGH] on the dimmest at the lowest. */
    val WHITES = 0.0001f..10000f
    val PEAKS = (LOW..1000 step PEAK_STEP).toList() + (1050..HIGH step 50)
    /** The answers of the question at the end, as the reports send them. */
    val ANSWERS = listOf("right", "bright", "dark", "washed", "same")

    /** The screen Joey64 is on, null when it doesn't take HDR10 (the row isn't there); set by [update]. */
    @Volatile var screen: HdrScreen? = null
        private set

    private val route = androidx.compose.runtime.mutableStateOf<TvHdr?>(null)
    var tv: TvHdr?
        get() = route.value
        internal set(value) { route.value = value }
    val active: HdrScreen? get() = target(screen, tv)
    fun target(local: HdrScreen?, tv: TvHdr?) = if (tv == null) local else tv.screen

    fun external(s: HdrScreen, name: String, product: String, session: SessionPick): HdrScreen {
        val stable = product.isNotBlank() || name.isNotBlank() &&
            !Regex("""(?i)(hdmi|external|display|tv|wired|monitor)([ _-]*(display|screen|tv|[0-9]+))*""").matches(name.trim())
        return s.copy(id = "TV|" + s.id, temporary = if (stable) null else session)
    }

    fun readTv(d: Display, session: SessionPick): HdrScreen? = read(d)?.let {
        external(it, d.name, it.id.substringAfterLast('|'), session)
    }

    fun update(display: Display?): HdrScreen? = (display?.let { read(it) }).also { screen = it }

    @Suppress("DEPRECATION")
    fun read(d: Display): HdrScreen? {
        val caps = d.hdrCapabilities
        val types = ((if (Build.VERSION.SDK_INT >= 34) d.mode?.supportedHdrTypes else null)?.takeIf { it.isNotEmpty() } ?: caps?.supportedHdrTypes)?.toList() ?: return null
        if (Display.HdrCapabilities.HDR_TYPE_HDR10 !in types) return null
        val made = if (Build.VERSION.SDK_INT >= 31) d.deviceProductInfo?.let { "${it.manufacturerPnpId} ${it.productId}" } ?: "" else ""
        return HdrScreen(listOf(Build.MODEL, d.name, made).joinToString("|"), caps?.desiredMaxLuminance ?: 0f, caps?.desiredMaxAverageLuminance ?: 0f,
            caps?.desiredMinLuminance ?: 0f, types.sorted(), Build.VERSION.SDK_INT >= 34 && d.isHdrSdrRatioAvailable)
    }

    /** The peak the screen reports, on the slider's steps; a screen that says nothing usable counts as 400. */
    fun reported(s: HdrScreen): Int = (if (s.peak.isFinite() && s.peak >= 50f) s.peak else 400f).let { ((it / PEAK_STEP).toInt() * PEAK_STEP).coerceIn(LOW, HIGH) }

    fun peak(s: HdrScreen, p: HdrPick): Int = if (p.peak > 0) p.peak.coerceIn(LOW, HIGH) else reported(s)

    /** Normal white by the brightness setting alone. With a ratio Android's top for normal content is a little under the peak. */
    private fun whiteBySetting(s: HdrScreen, setting: Float): Float = reported(s) * setting * if (s.ratio) 0.85f else 1f

    /** Normal white now, in nits, never above the peak. [setting]: the brightness setting, 0 to 1. */
    fun white(s: HdrScreen, p: HdrPick, setting: Float): Int = (whiteBySetting(s, setting) * p.white).roundToInt().coerceIn(1, peak(s, p))

    /** [nits] picked as normal white at the brightness [setting]; the number it already is changes nothing (rounded, at a low setting far off). */
    fun withWhite(s: HdrScreen, p: HdrPick, setting: Float, nits: Int): HdrPick = if (nits == white(s, p, setting)) p else p.copy(white = nits / whiteBySetting(s, setting).coerceAtLeast(0.01f))

    /** Both steps done at the brightness [setting]: [peak] (0: what the screen reports) and [nits] as normal white, compared under that peak, not the old one. */
    fun calibrated(s: HdrScreen, p: HdrPick, setting: Float, peak: Int, nits: Int): HdrPick = withWhite(s, p.copy(peak = peak), setting, nits)

    /** Where the normal white of [p] sits once the brightness setting is [setting], while its peak is still being picked. */
    fun follow(s: HdrScreen, p: HdrPick, setting: Float): Int = white(s, p.copy(peak = HIGH), setting)

    /** The next normal white from [now], on the fives. */
    fun whiteStep(now: Int, dir: Int, times: Int, top: Int): Int {
        val on = if (dir > 0) now / WHITE_STEP else (now + WHITE_STEP - 1) / WHITE_STEP
        return ((on + dir * times) * WHITE_STEP).coerceIn(WHITE_STEP, maxOf(WHITE_STEP, top))
    }

    fun peakStep(now: Int, dir: Int, times: Int, top: Int = HIGH): Int = (now + dir * times * PEAK_STEP).coerceIn(LOW, top)

    // A tone mapper may preserve detail well above panel peak. The patch and its metadata stay
    // at the reported peak. The manual Peak brightness list remains available separately.
    fun reference(s: HdrScreen, p: HdrPick): Int = minOf(reported(s), peak(s, p))

    // Controls follow the system slider even when the picture is being adjusted.
    fun controls(s: HdrScreen, setting: Float): Float = menuDim(s, white(s, HdrPick(), setting))

    /** Settings › Video › Normal white's list. */
    fun whites(top: Int): List<Int> = (WHITE_STEP..minOf(top, 300) step WHITE_STEP) + (320..top step 20)

    /** The window has to run at full brightness for the peak: Android doesn't brighten for HDR here. */
    fun raise(s: HdrScreen): Boolean = !s.ratio

    /**
     * How much of its light Joey64's own menus keep over an HDR game, as a factor on their colours: without a ratio the
     * window's brightness is at the top, and they would shine at the peak.
     */
    fun menuDim(s: HdrScreen, white: Int): Float = if (!raise(s)) 1f else (white.toFloat() / reported(s)).coerceIn(0.0001f, 1f).pow(1 / 2.2f)

    /** The handheld slider has no effect on the TV. */
    fun gameSetting(ctx: Context): Float = if (tv != null) 1f else setting(ctx)
    fun setting(ctx: Context): Float = android.provider.Settings.System.getInt(ctx.contentResolver, android.provider.Settings.System.SCREEN_BRIGHTNESS, 128)
        .coerceIn(1, 255) / 255f

    /**
     * The window's side: its HDR colour mode, and the light for it. Only what changes is set: the window's attributes set
     * again rebuild its surface, a flicker. [top]: the brightest nits asked for (the sun uses the screen's reference).
     */
    fun window(w: Window, s: HdrScreen?, on: Boolean, white: Int, top: Int, preview: Boolean = false, lightReady: Boolean = true) {
        val hdr = on && s != null
        // The preview has its own PQ SurfaceView. Leave the window drawing text in SDR.
        val mode = if (hdr && !preview) android.content.pm.ActivityInfo.COLOR_MODE_HDR else android.content.pm.ActivityInfo.COLOR_MODE_DEFAULT
        if (w.colorMode != mode) w.colorMode = mode
        if (Build.VERSION.SDK_INT >= 35) {
            val room = if (hdr && s!!.ratio) (top.toFloat() / white.coerceAtLeast(1)).coerceIn(1f, 10000f) else 0f
            if (w.desiredHdrHeadroom != room) w.desiredHdrHeadroom = room
        }
        val light = if (hdr && lightReady && raise(s!!)) 1f else WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
        if (w.attributes.screenBrightness != light) w.attributes = w.attributes.apply { screenBrightness = light }
    }
}

/** files/video/hdr.json: each screen's [HdrPick] by its [HdrScreen.id]. */
class HdrStore(private val file: File) {
    constructor(context: Context) : this(File(File(context.filesDir, "video"), "hdr.json"))

    fun of(s: HdrScreen): HdrPick = s.temporary?.value ?: all().optJSONObject(s.id)?.let { fromJson(it) } ?: HdrPick()

    fun save(s: HdrScreen, p: HdrPick) {
        s.temporary?.let { it.value = p; return }
        try {
            val all = all().put(HdrUpgrade.VERSION_KEY, HdrUpgrade.VERSION).put(s.id, toJson(p))
            file.parentFile?.mkdirs()
            val part = File(file.parentFile, file.name + ".part")
            part.writeText(all.toString(1))
            if (!part.renameTo(file)) { file.delete(); if (!part.renameTo(file)) throw java.io.IOException("can't rename ${part.name}") }
        } catch (e: Exception) {
            JLog.e("Joey64Video", "can't write ${file.name}: $e")
        }
    }

    /** Peak and Normal white of [s] as they come; what the calibration found out about the screen stays. */
    fun resetNumbers(s: HdrScreen) { val p = of(s); val back = p.copy(peak = 0, white = 1f); if (back != p) save(s, back) }

    private fun all(): JSONObject = try { if (file.isFile) JSONObject(file.readText()).takeIf(HdrUpgrade::current) ?: JSONObject() else JSONObject() } catch (e: Exception) { JSONObject() }

    companion object {
        fun toJson(p: HdrPick) = JSONObject().put("peak", p.peak).put("white", p.white.toDouble()).put("answer", p.answer).put("asked", p.asked)
            .put("done", p.done).put("failed", p.failed).also { o -> p.gone?.let { o.put("gone", it) } }

        fun fromJson(o: JSONObject) = HdrPick(o.optInt("peak").let { if (it > 0) it.coerceIn(Hdr.LOW, Hdr.HIGH) else 0 },
            o.optDouble("white", 1.0).toFloat().let { if (it.isFinite() && it > 0f) it.coerceIn(Hdr.WHITES) else 1f },
            if (o.has("gone")) o.optBoolean("gone") else null, o.optString("answer").takeIf { it in Hdr.ANSWERS } ?: "", o.optBoolean("asked"),
            o.optBoolean("done"), o.optBoolean("failed"))
    }
}

/**
 * Joey64's own windows over an HDR game on a screen that is raised to full brightness ([Hdr.menuDim]): each draws through a
 * colour filter that keeps its white at normal white. At 1 the windows have no layer and no filter, as without HDR.
 */
object HdrDim {
    private val views = java.util.Collections.newSetFromMap(java.util.WeakHashMap<android.view.View, Boolean>())
    var factor = 1f
        private set

    /** Main thread, as every call here. */
    fun attach(v: android.view.View) { if (views.add(v) && factor < 1f) paint(v) }

    fun set(f: Float) {
        if (f == factor) return
        factor = f
        views.toList().forEach { paint(it) }
    }

    private fun paint(v: android.view.View) {
        val f = factor
        if (f >= 1f) { v.setLayerType(android.view.View.LAYER_TYPE_NONE, null); return }
        v.setLayerType(android.view.View.LAYER_TYPE_HARDWARE, android.graphics.Paint().apply {
            colorFilter = android.graphics.ColorMatrixColorFilter(android.graphics.ColorMatrix().apply { setScale(f, f, f, 1f) })
        })
    }
}

/** The running game's HDR picture, for the calibration over it (null while no game that can show HDR is up). */
interface HdrGame {
    /** Live TV calibration cannot finish before the driver has shown HDR10. */
    val running: Boolean get() = true
    /** The paused picture with these numbers; [sun] above 0: the sun of that many nits instead. Main thread. */
    fun show(on: Boolean, white: Int, peak: Int, sun: Int)
    /** Back to what is saved. */
    fun saved()
    /** HDR10 couldn't be started; the game has the normal picture. */
    val failed: Boolean get() = false

    companion object { @Volatile var now: HdrGame? = null }
}
