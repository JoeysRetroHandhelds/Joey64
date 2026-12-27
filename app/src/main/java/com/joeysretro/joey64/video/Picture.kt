package com.joeysretro.joey64.video

import androidx.annotation.StringRes
import com.joeysretro.joey64.JLog
import com.joeysretro.joey64.R
import com.joeysretro.joey64.controls.ControlsStore
import com.joeysretro.joey64.launcher.text.Words
import org.json.JSONObject
import java.io.File

/**
 * Settings › Video's Picture rows (mockup 2026-11-08, scratchpad build_picture2.py): Shader,
 * Sides of the picture, Overlay, and Colour's colour-blind help. The host draws them (display_opts.h,
 * shaders/look.glsl, `NativeBridge.setLook`); this file holds the choices, the values as they're
 * stored in [VideoKey]s, the presets and what a game gets from them. Pure, so it's tested.
 */

/**
 * One setting of a built-in shader: a value 0..255 for the host, shown as a percent or by [names]. [id] names it in code;
 * [label] and [detail] are its words, [help] the Adjust popup's longer line.
 */
data class ShaderParam(val id: String, @StringRes val label: Int, @StringRes val detail: Int, @StringRes val help: Int, val default: Int,
                       val steps: List<Int>, @StringRes val names: List<Int>? = null, val signed: Boolean = false) {
    fun label(words: Words, v: Int): String = names?.getOrNull(v)?.let { words.get(it) } ?: if (signed && v > 0) "+$v%" else "$v%"
}

/** A built-in shader; [nativeId] is look.glsl's SH_ number. */
data class ShaderDef(val id: String, val nativeId: Int, @StringRes val label: Int, @StringRes val detail: Int, val params: List<ShaderParam>) {
    val defaults: List<Int> get() = params.map { it.default }
}

object Shaders {
    private val PCT = (0..100 step 10).toList()
    val SHARP = ShaderDef("sharp", 1, R.string.picture_choice_sharp, R.string.picture_choice_sharp_detail, emptyList())
    val SMOOTH = ShaderDef("smooth", 2, R.string.picture_choice_smooth, R.string.picture_choice_smooth_detail, emptyList())
    private fun scanlines(default: Int) = ShaderParam("scanlines", R.string.picture_choice_param_scanlines,
        R.string.picture_choice_param_scanlines_detail, R.string.picture_param_scanlines, default, PCT)
    private fun glow(default: Int) = ShaderParam("glow", R.string.picture_choice_param_glow, R.string.picture_choice_param_glow_detail,
        R.string.picture_param_glow, default, PCT)
    val CRT_LIGHT = ShaderDef("crt_light", 3, R.string.picture_choice_crt_light, R.string.picture_choice_crt_light_detail, listOf(
        scanlines(30), glow(10)))
    val CRT_HEAVY = ShaderDef("crt_heavy", 4, R.string.picture_choice_crt_heavy, R.string.picture_choice_crt_heavy_detail, listOf(
        scanlines(60),
        ShaderParam("mask", R.string.picture_choice_param_mask, R.string.picture_choice_param_mask_detail, R.string.picture_param_mask, 0,
            listOf(0, 1, 2), listOf(R.string.picture_choice_mask_aperture, R.string.picture_choice_mask_slot, R.string.common_off)),
        ShaderParam("curve", R.string.picture_choice_param_curve, R.string.picture_choice_param_curve_detail, R.string.picture_param_curve, 1,
            listOf(0, 1, 2), listOf(R.string.common_off, R.string.picture_choice_curve_low, R.string.picture_choice_curve_high)),
        glow(20),
        ShaderParam("brightness", R.string.picture_choice_param_brightness, R.string.picture_choice_param_brightness_detail,
            R.string.picture_param_brightness, 10, (0..30 step 5).toList(), signed = true)))
    val LCD = ShaderDef("lcd", 5, R.string.picture_choice_lcd, R.string.picture_choice_lcd_detail, listOf(
        ShaderParam("grid", R.string.picture_choice_param_grid, R.string.picture_choice_param_grid_detail, R.string.picture_param_grid, 50, PCT),
        ShaderParam("ghosting", R.string.picture_choice_param_ghosting, R.string.picture_choice_param_ghosting_detail,
            R.string.picture_param_ghosting, 30, PCT)))
    val NTSC = ShaderDef("ntsc", 6, R.string.picture_choice_ntsc, R.string.picture_choice_ntsc_detail, listOf(
        ShaderParam("blur", R.string.picture_choice_param_blur, R.string.picture_choice_param_blur_detail, R.string.picture_param_blur, 50, PCT),
        ShaderParam("bleed", R.string.picture_choice_param_bleed, R.string.picture_choice_param_bleed_detail, R.string.picture_param_bleed, 50, PCT)))
    val BUILT_IN = listOf(SHARP, SMOOTH, CRT_LIGHT, CRT_HEAVY, LCD, NTSC)
    fun of(id: String): ShaderDef? = BUILT_IN.firstOrNull { it.id == id }
    const val MAX_STACK = 4
}

/**
 * A shader setup: the stack (built-in ids in order; empty = None), each shader's settings, the scale; or a RetroArch
 * preset ([slang], the Shader value "slang:...", with its changed settings [slangParams]), which replaces the stack.
 */
data class ShaderSetup(val stack: List<String>, val params: Map<String, List<Int>> = emptyMap(), val scale: String = "auto",
                       val slang: String? = null, val slangParams: Map<String, Float> = emptyMap()) {
    fun paramsOf(id: String): List<Int> {
        val d = Shaders.of(id)?.defaults ?: return emptyList()
        val p = params[id] ?: return d
        return d.indices.map { p.getOrNull(it) ?: d[it] }
    }
    fun label(words: Words): String = when {
        slang != null -> Slang.name(slang)
        stack.isEmpty() -> words.get(R.string.picture_none)
        else -> stack.joinToString(" + ") { id -> Shaders.of(id)?.let { words.get(it.label) } ?: id }
    }

    fun toJson(name: String) = JSONObject().apply {
        put("version", 1); put("name", name); put("stack", stack.joinToString("+"))
        put("params", Picture.paramsString(params)); put("scale", scale)
        if (slang != null) { put("slang", slang); put("slang_params", Slang.paramsString(slangParams)) }
    }
}

/** A preset (Save as preset): a name and a [ShaderSetup]. */
data class ShaderPreset(val name: String, val setup: ShaderSetup) {
    companion object {
        fun fromJson(o: JSONObject): ShaderPreset? {
            val name = o.optString("name").takeIf { it.isNotBlank() } ?: return null
            val slang = o.optString("slang").takeIf { Slang.isSlang(it) }
            return ShaderPreset(name, ShaderSetup(if (slang != null) emptyList() else Picture.stackOf(o.optString("stack")),
                Picture.paramsOf(o.optString("params")), o.optString("scale", "auto").ifEmpty { "auto" },
                slang, if (slang != null) Slang.paramsOf(o.optString("slang_params")) else emptyMap()))
        }
    }
}

/** What the host gets (`NativeBridge.setLook`); [ids] and [params] as it packs them. */
data class PictureNative(val ids: IntArray, val params: IntArray, val scale: Int, val sides: Int, val colourBlind: Int,
                         val overlay: Int, val placeX: Int, val placeY: Int, val placeW: Int,
                         /** The sides image to hand over: "frame" (Joey64 frame), a file in images/, a full path (a RetroArch overlay), or null. */
                         val sidesImage: String?, val overlayImage: String?) {
    override fun equals(other: Any?) = other is PictureNative && ids.contentEquals(other.ids) && params.contentEquals(other.params) &&
        scale == other.scale && sides == other.sides && colourBlind == other.colourBlind && overlay == other.overlay &&
        placeX == other.placeX && placeY == other.placeY && placeW == other.placeW && sidesImage == other.sidesImage && overlayImage == other.overlayImage
    override fun hashCode() = ids.contentHashCode() * 31 + params.contentHashCode()
}

object Picture {
    // ---- the stored values ------------------------------------------------------------------
    // Shader: "auto", "none", a stack "ntsc+crt_heavy", "preset:<name>", or "slang:<folder>/<path>" (SlangParams its settings).
    // ShaderParams: every adjusted shader's settings, "crt_heavy=60,0,1,20,10;lcd=50,30".
    // ShaderScale: auto | game | 2 | 3 | screen. Sides: none | blur | frame | image (SidesImage, SidesPlace "x,y,w")
    // | retroarch (SidesRa, SidesRaOther; RaOverlay.kt).
    // Overlay: off | image (OverlayImage, OverlayOpacity). ColourBlind: off | red | green | blue.
    const val PRESET = "preset:"

    fun stackOf(s: String): List<String> = s.split('+').map { it.trim() }.filter { Shaders.of(it) != null }.take(Shaders.MAX_STACK)

    fun paramsOf(s: String): Map<String, List<Int>> = s.split(';').mapNotNull { part ->
        val (id, vs) = part.split('=', limit = 2).takeIf { it.size == 2 } ?: return@mapNotNull null
        if (Shaders.of(id.trim()) == null) return@mapNotNull null
        id.trim() to vs.split(',').map { it.trim().toIntOrNull() ?: 0 }
    }.toMap()

    fun paramsString(m: Map<String, List<Int>>): String = m.entries.sortedBy { it.key }.joinToString(";") { (k, v) -> "$k=" + v.joinToString(",") }

    /** The shader the row is set to (presets read through [preset]); Auto as [autoSharp] says. */
    fun setup(v: VideoSettings, preset: (String) -> ShaderPreset?, autoSharp: Boolean): ShaderSetup {
        val value = v[VideoKey.Shader]
        val params = paramsOf(v[VideoKey.ShaderParams])
        val scale = v[VideoKey.ShaderScale]
        return when {
            value == "auto" -> ShaderSetup(if (autoSharp) listOf("sharp") else emptyList(), params, scale)
            value == "none" -> ShaderSetup(emptyList(), params, scale)
            value.startsWith(PRESET) -> preset(value.removePrefix(PRESET))?.setup ?: ShaderSetup(if (autoSharp) listOf("sharp") else emptyList(), params, scale)
            Slang.isSlang(value) -> ShaderSetup(emptyList(), params, scale, value, Slang.paramsOf(v[VideoKey.SlangParams]))
            else -> ShaderSetup(stackOf(value), params, scale)
        }
    }

    /**
     * Auto: Sharp pixels when the game is drawn at Native (1x), None otherwise. Also on a screen a whole number of times
     * 240 lines tall: None magnifies with a linear filter there too, and Trim makes the scale uneven anyway.
     */
    fun autoSharp(resolution: ResStep): Boolean = resolution.native

    /** What Auto gives here: "Sharp pixels" or "None". */
    fun autoGives(words: Words, autoSharp: Boolean) = words.get(if (autoSharp) Shaders.SHARP.label else R.string.picture_none)

    /** What the Shader row and the list's Auto line say Auto gives here: "Sharp pixels on this screen". */
    fun autoLabel(words: Words, autoSharp: Boolean) = words.get(R.string.picture_choice_auto_on_screen, autoGives(words, autoSharp))

    /**
     * The row's value: "Auto", "CRT heavy", "NTSC composite + CRT heavy", a preset's name, "Your own: crt-geom",
     * or "crt-royale didn't load" for a RetroArch preset in [failed] (SlangStore.failures).
     */
    fun rowLabel(words: Words, v: VideoSettings, failed: Set<String> = emptySet()): String {
        val value = v[VideoKey.Shader]
        return when {
            Slang.isSlang(value) && value in failed -> words.get(R.string.picture_choice_didnt_load, Slang.name(value))
            else -> valueLabel(words, value)
        }
    }

    val SCALES = listOf(
        VideoChoice("auto", R.string.picture_auto, R.string.picture_choice_scale_auto_detail), VideoChoice("game", R.string.picture_choice_scale_game),
        VideoChoice("2", R.string.video_choice_2x), VideoChoice("3", R.string.video_choice_3x), VideoChoice("screen", R.string.picture_choice_scale_screen))
    val SIDES = listOf(
        VideoChoice("none", R.string.picture_none), VideoChoice("blur", R.string.picture_choice_sides_blur, R.string.picture_choice_sides_blur_detail),
        VideoChoice("frame", R.string.picture_choice_sides_frame, R.string.picture_choice_sides_frame_detail),
        VideoChoice("image", R.string.picture_your_own_image, R.string.picture_choice_sides_image_detail),
        VideoChoice("retroarch", R.string.picture_choice_sides_retroarch, R.string.picture_choice_sides_retroarch_detail))
    /** Match each game's Games without one. */
    val SIDES_OTHER = SIDES.filter { it.value == "none" || it.value == "blur" || it.value == "frame" }
    val COLOUR_BLIND = listOf(VideoChoice("off", R.string.common_off), VideoChoice("red", R.string.picture_choice_red_weak),
        VideoChoice("green", R.string.picture_choice_green_weak), VideoChoice("blue", R.string.picture_choice_blue_weak))
    val OPACITY_STEPS = (0..100 step 10).toList()

    /** A 16:9 picture fills a screen of this shape (long side over short), as display_opts.h fitWhole fills a bar under 3%. */
    private fun wideFills(screen: Float): Boolean {
        val wide = 16f / 9f
        return (maxOf(screen, wide) - minOf(screen, wide)) / maxOf(screen, wide) <= 0.03f
    }

    /**
     * True when the picture's shape leaves no sides (Widescreen or Stretch on a 16:9 screen): the Sides row says "None at
     * this shape". Only when that is sure: a 16:9 picture leaves bars on a 4:3 or a longer screen, and Zoom below 100%,
     * integer scaling and an upright game can leave them at any shape.
     */
    fun noSides(v: VideoSettings, widescreenOn: Boolean, screen: Float = VideoKey.screenShape): Boolean {
        val stretch = v[VideoKey.Aspect] == "stretch"
        val wide = v[VideoKey.Aspect] == "16:9" || (v[VideoKey.Aspect] == "auto" && widescreenOn)
        if (v[VideoKey.CropHow] == "zoom" && v.int(VideoKey.Zoom) < 100) return false
        if (v[VideoKey.Integer] != "off") return false // Fill and Smart too: they leave bars where the next step would cut too much
        return stretch || (wide && wideFills(screen) && v[VideoKey.Orientation] != "portrait")
    }

    /**
     * The picked Sides that the game screen draws whatever [noSides] says: a RetroArch overlay lies over the game at every
     * shape, and your own image with Place the game keeps its place at every shape but Stretch (display_opts.h fitWhole).
     */
    fun sidesAnyway(v: VideoSettings): Boolean = when (v[VideoKey.Sides]) {
        "retroarch" -> RaOverlay.isOverlay(v[VideoKey.SidesRa]) || RaOverlay.isMatch(v[VideoKey.SidesRa])
        "image" -> v[VideoKey.SidesImage].isNotEmpty() && place(v) != null && v[VideoKey.Aspect] != "stretch"
        else -> false
    }

    /** What the Sides row and its popup say "None at this shape" by. */
    fun sidesHidden(v: VideoSettings, widescreenOn: Boolean): Boolean = noSides(v, widescreenOn) && !sidesAnyway(v)

    fun sidesLabel(words: Words, v: VideoSettings, widescreenOn: Boolean): String = when {
        v[VideoKey.Sides] == "none" -> words.get(R.string.picture_none)
        sidesHidden(v, widescreenOn) -> words.get(R.string.picture_choice_none_at_shape)
        v[VideoKey.Sides] == "image" -> v[VideoKey.SidesImage].ifEmpty { words.get(R.string.picture_your_own_image) }
        v[VideoKey.Sides] == "retroarch" -> raLabel(words, v[VideoKey.SidesRa])
        else -> SIDES.firstOrNull { it.value == v[VideoKey.Sides] }?.label(words) ?: words.get(R.string.picture_none)
    }

    /** "RetroArch: Retro TV", "RetroArch: each game", or the choice's name before one is picked. */
    fun raLabel(words: Words, value: String): String =
        if (RaOverlay.isOverlay(value) || RaOverlay.isMatch(value)) words.get(R.string.picture_choice_ra_named, raName(words, value))
        else words.get(R.string.picture_choice_sides_retroarch)

    /** [raLabel] without "RetroArch: ": "Retro TV", "each game", or the choice's name before one is picked. */
    fun raName(words: Words, value: String): String = when {
        RaOverlay.isOverlay(value) -> RaOverlay.name(value)
        RaOverlay.isMatch(value) -> words.get(R.string.picture_choice_ra_each_game)
        else -> words.get(R.string.picture_choice_sides_retroarch)
    }

    /** A RetroArch overlay as the game gets it: the copied image's full path, where the game goes in it. */
    data class RaUse(val image: String, val place: Triple<Int, Int, Int>?)

    fun overlayLabel(words: Words, v: VideoSettings): String =
        if (v[VideoKey.Overlay] == "off" || v[VideoKey.OverlayImage].isEmpty()) words.get(R.string.common_off) else v[VideoKey.OverlayImage]

    /** Place the game: left, top, width in tenths of a percent of the screen; null = centred. */
    fun place(v: VideoSettings): Triple<Int, Int, Int>? {
        val p = v[VideoKey.SidesPlace].split(',').mapNotNull { it.trim().toIntOrNull() }
        return if (p.size == 3 && p[2] > 0) Triple(p[0], p[1], p[2]) else null
    }
    fun placeString(x: Int, y: Int, w: Int) = "$x,$y,$w"
    fun placeLabel(words: Words, x: Int, y: Int, w: Int) = words.get(R.string.picture_choice_place, (x + 5) / 10, (y + 5) / 10, (w + 5) / 10)

    /**
     * What the host gets for [v]. [setup] from [setup]. [ra]: with Sides on RetroArch overlay, the overlay this game
     * uses (MainActivity works it out: the copy, the hole), or null for none, which gives SidesRaOther (Match each
     * game's games without one) or None.
     */
    fun native(v: VideoSettings, setup: ShaderSetup, ra: RaUse? = null): PictureNative {
        val ids = IntArray(4)
        val params = IntArray(32)
        for ((i, id) in setup.stack.take(4).withIndex()) {
            val d = Shaders.of(id) ?: continue
            ids[i] = d.nativeId
            for ((k, p) in setup.paramsOf(id).take(8).withIndex()) params[i * 8 + k] = p.coerceIn(0, 255)
        }
        val scale = when (setup.scale) { "game" -> 1; "2" -> 2; "3" -> 3; "screen" -> 4; else -> 0 }
        val raOn = v[VideoKey.Sides] == "retroarch"
        val other = if (raOn && ra == null && RaOverlay.isMatch(v[VideoKey.SidesRa])) v[VideoKey.SidesRaOther] else null
        val image = if (raOn) ra?.image else v[VideoKey.SidesImage].takeIf { it.isNotEmpty() }
        val sides = when (other ?: v[VideoKey.Sides]) { "blur" -> 1; "frame" -> 2; "image" -> if (image != null) 3 else 0; "retroarch" -> if (image != null) 4 else 0; else -> 0 }
        val overlayImage = v[VideoKey.OverlayImage].takeIf { it.isNotEmpty() && v[VideoKey.Overlay] == "image" }
        val overlay = if (overlayImage != null) v.int(VideoKey.OverlayOpacity).coerceIn(0, 100) else 0
        val cb = when (v[VideoKey.ColourBlind]) { "red" -> 1; "green" -> 2; "blue" -> 3; else -> 0 }
        val place = when (sides) { 3 -> place(v); 4 -> ra?.place; else -> null }
        return PictureNative(ids, params, scale, sides, cb, overlay, place?.first ?: 0, place?.second ?: 0, place?.third ?: 0,
            sidesImage = when (sides) { 2 -> FRAME; 3, 4 -> image; else -> null }, overlayImage = if (overlay > 0) overlayImage else null)
    }

    /** The Joey64 frame's sides image (made by [com.joeysretro.joey64.video.PictureImages]). */
    const val FRAME = "frame"

    /**
     * Next shader (hotkey): Auto, None, the built-ins, then the user's presets, as Shader values. [settings], the game's
     * Shader value, goes first when it isn't one of them (a RetroArch preset, a stack), so the play can come back to it
     * (settings audit 2026-12-10, P8).
     */
    fun cycle(presets: List<String>, settings: String? = null): List<String> {
        val list = listOf("auto", "none") + Shaders.BUILT_IN.map { it.id } + presets.map { PRESET + it }
        return if (settings.isNullOrEmpty() || settings in list) list else listOf(settings) + list
    }

    fun valueLabel(words: Words, value: String): String = when {
        value == "auto" -> words.get(R.string.picture_auto)
        value == "none" -> words.get(R.string.picture_none)
        value.startsWith(PRESET) -> value.removePrefix(PRESET)
        Slang.isSlang(value) -> words.get(R.string.picture_your_own_named, Slang.name(value))
        else -> ShaderSetup(stackOf(value)).label(words)
    }
}

/**
 * Shader presets: `files/video/presets/<lower-case name>.json`, shown under Your presets in every game's
 * Shader list. Images picked for Sides and Overlay are copied to `files/video/images/`.
 */
class PictureStore(private val dir: File) {
    constructor(context: android.content.Context) : this(File(context.filesDir, "video"))

    private val presetsDir = File(dir, "presets")
    val imagesDir = File(dir, "images")

    fun presets(): List<ShaderPreset> = presetsDir.listFiles { f -> f.isFile && f.name.endsWith(".json") }
        ?.mapNotNull { f -> read(f)?.let { ShaderPreset.fromJson(it) } }?.sortedBy { it.name.lowercase() } ?: emptyList()

    fun preset(name: String): ShaderPreset? = presets().firstOrNull { it.name.equals(name, ignoreCase = true) }

    /** Saves [p], replacing one of the same name in any case. */
    fun save(p: ShaderPreset) {
        presets().firstOrNull { it.name.equals(p.name, ignoreCase = true) && it.name != p.name }?.let { remove(it.name) }
        write(file(p.name), p.setup.toJson(p.name))
    }

    fun remove(name: String) { val f = file(name); if (!f.delete() && f.exists()) JLog.e(TAG, "can't remove a shader preset") }

    /**
     * Deletes a preset (the Delete card: "Games that use it go back to Auto"): every Shader row set to it is set to Auto, as
     * [rename] rewrites them, so no row, stats line or restart list keeps the deleted name (settings audit 2026-12-10, P7).
     */
    fun delete(name: String, video: VideoStore) {
        val p = preset(name)
        remove(p?.name ?: name)
        fun was(s: String?) = s != null && s.startsWith(Picture.PRESET) && s.removePrefix(Picture.PRESET).equals(p?.name ?: name, ignoreCase = true)
        video.all().let { if (was(it[VideoKey.Shader])) video.saveAll(it + (VideoKey.Shader to "auto")) }
        for (g in video.gamesWithOwn()) video.game(g)?.let { if (was(it[VideoKey.Shader])) video.saveGame(g, it + (VideoKey.Shader to "auto")) }
    }

    /** Renames a preset and every Shader row set to it. False when it doesn't exist or [new] is another's name. */
    fun rename(old: String, new: String, video: VideoStore): Boolean {
        val p = preset(old) ?: return false
        if (new.isBlank() || presets().any { it.name != p.name && it.name.equals(new, ignoreCase = true) }) return false
        // The new file first and the old one after: a failed write (a full disk) keeps the preset and its Shader rows as
        // they were (code audit 3, p4 L8). Names that differ only in case share one file.
        if (!written(file(new), p.setup.toJson(new))) return false
        if (file(new) != file(p.name)) remove(p.name)
        val from = Picture.PRESET + p.name
        val to = Picture.PRESET + new
        video.all().let { if (it[VideoKey.Shader] == from) video.saveAll(it + (VideoKey.Shader to to)) }
        for (g in video.gamesWithOwn()) video.game(g)?.let { if (it[VideoKey.Shader] == from) video.saveGame(g, it + (VideoKey.Shader to to)) }
        return true
    }

    private fun file(name: String) = File(presetsDir, ControlsStore.safe(name.lowercase()) + ".json")

    // The file's name is the player's, and an exception quotes it or what it can't parse.
    private fun read(f: File): JSONObject? = try { JSONObject(f.readText()) } catch (e: Exception) { JLog.e(TAG, "can't read a shader preset: ${e.javaClass.simpleName}"); null }

    private fun write(f: File, o: JSONObject) { written(f, o) }

    /** Writes [o] to [f] whole (a part file renamed in); false, logged, when it couldn't. */
    private fun written(f: File, o: JSONObject): Boolean = try {
        f.parentFile?.mkdirs()
        val part = File(f.parentFile, f.name + ".part")
        part.writeText(o.toString(1))
        if (!part.renameTo(f)) { f.delete(); if (!part.renameTo(f)) throw java.io.IOException("can't rename the part file") }
        true
    } catch (e: Exception) {
        JLog.e(TAG, "can't write a shader preset: ${e.javaClass.simpleName}"); false
    }

    private companion object { const val TAG = "Joey64Video" }
}
