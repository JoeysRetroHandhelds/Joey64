package com.joeysretro.joey64.video

import android.content.Context
import androidx.annotation.StringRes
import com.joeysretro.joey64.R
import com.joeysretro.joey64.launcher.text.Words
import com.joeysretro.joey64.JLog
import com.joeysretro.joey64.controls.ControlsStore
import org.json.JSONObject
import java.io.File

/**
 * Settings › Video (mockup, 2026-11-07: scratchpad build_video.py). Every setting is a
 * key with a string value, so All games and a game's own settings are the same kind of map: a
 * game stores only the keys changed for it (the yellow dot), and Y removes one ("Use All games").
 */
enum class VideoKey(val key: String, private val base: String) {
    Resolution("resolution", "1"),
    Aspect("aspect", "auto"),
    /** Crop edges (mockup 2026-11-09): lines of the N64's 240 off every edge, "0" off (display_opts.h cutOf);
     *  Exact since the zoom mockup (2026-12-11) a share of the picture, "8%" (GameCrop.tenthsOf). */
    Crop("crop", "0"),
    /** Crop edges › Trim the game's border (2026-11-12, on by default): the black a game leaves round its picture (display_opts.h cutOf). */
    Trim("trim_border", "on"),
    /** Crop edges › How (zoom mockup 2026-12-11, issue 25): "crop" ([Crop]'s amount off every edge) or "zoom" ([Zoom]). */
    CropHow("crop_how", "crop"),
    /** Crop edges › Zoom's size, percent, 70 to 150, 100 off: over 100 the picture bigger, only what runs off the screen cut
     *  (display_opts.h zoomCut); below it smaller with a border all round (fitWhole; zoomout mockup 2026-12-11). */
    Zoom("zoom", "100"),
    /** Integer scaling: off, "on" (Fit; what On was before Fill and Smart), "fill" or "smart" (display_opts.h). */
    Integer("integer", "off"),
    Orientation("orientation", "landscape"),
    /** Screen orientation › Use it for (orient mockup 2026-12-07; video/ScreenTurn.kt): games, both, library. All games only. */
    OrientationUse("orientation_use", "games"),
    /** What a connected TV shows while a game plays: tv, info or mirror ([com.joeysretro.joey64.video.OtherScreen]). All games only, as the two below. */
    TvOutput("tv_output", "tv"),
    /** The device's second screen shows a page from the game, without a TV or with Mirror. */
    CompanionScreen("companion_screen", "on"),
    PortraitPage("portrait_page", "off"),
    /** The companion screen may show what the game itself hasn't yet. A game can have its own. */
    Hints("companion_hints", "off"),
    /** The game on the device's second screen, without a TV. */
    SwapScreens("swap_screens", "off"),
    Cutout("cutout", "off"),
    Brightness("brightness", "0"),
    Contrast("contrast", "0"),
    Saturation("saturation", "0"),
    Gamma("gamma", "100"),
    Sharpen("sharpen", "off"),
    SharpenStrength("sharpen_strength", "50"),
    /**
     * Picture rows (mockup 2026-11-08; video/Picture.kt): auto, none, a stack "ntsc+crt_heavy", "preset:<name>",
     * or "slang:<folder name>/<path>.slangp" (Your own RetroArch preset, video/Slang.kt).
     */
    Shader("shader", "auto"),
    /** Each adjusted shader's settings, "crt_heavy=60,0,1,20,10;lcd=50,30". */
    ShaderParams("shader_params", ""),
    ShaderScale("shader_scale", "auto"),
    ShaderResolution("shader_resolution", "selected"),
    /** A RetroArch preset's settings changed from its own, "name=value;name=value" (Slang.paramsOf). */
    SlangParams("slang_params", ""),
    Sides("sides", "none"),
    /** The picked sides image's file in files/video/images/. */
    SidesImage("sides_image", ""),
    /** Place the game in that image: "left,top,width" in tenths of a percent; empty = centred. */
    SidesPlace("sides_place", ""),
    /** Sides › RetroArch overlay: "raov:<folder>/<path>.cfg", or "match:<folder>" (Match each game; RaOverlay.kt). */
    SidesRa("sides_ra", ""),
    /** With Match each game: what a game without its own overlay gets (none, blur, frame). */
    SidesRaOther("sides_ra_other", "blur"),
    Overlay("overlay", "off"),
    OverlayImage("overlay_image", ""),
    OverlayOpacity("overlay_opacity", "30"),
    /** Colour's colour-blind help: off, red, green, blue (weak). */
    ColourBlind("colour_blind", "off"),
    Bfi("bfi", "off"),
    /** HDR (hdr-calibrate mockup 2026-12-25), only on a screen that takes HDR10; its numbers belong to the screen (video/Hdr.kt). */
    Hdr("hdr", "off"),
    Renderer("renderer", "auto"),
    Driver("driver", "auto"),
    /** "auto" (queue 5l, mockup pacingauto 2026-11-28): [VideoKey.pacingAuto] at each game start. */
    Pacing("pacing", "auto"),
    // Keep Auto distinct from an explicit Sharp pick in saved settings.
    ViAa("vi_aa", "auto"),
    ViBilinear("vi_bilinear", "auto"),
    DitherFilter("dither_filter", "on"),
    Divot("divot", "on"),
    GammaDither("gamma_dither", "on"),
    Deinterlace("deinterlace", "weave"), // Weave since 2026-11-10 : upscaled, Bob shook still 480i pictures (THPS2, Spider-Man)
    Supersample("supersample", "off"),
    // On since 2026-11-15: upscaled, Paper Mario's Shooting Star Summit stair tops
    // drew lavender (the LOD picked by the upscaled size). 82/82 on the Odin 3 4x, Duo 2x and RG477M 4x, same speed.
    NativeTexLod("native_tex_lod", "auto"),
    NativeTexRect("native_tex_rect", "on"),
    /** Widescreen code (version A, 2026-11-08): "off"; All games "auto" (When a game has one); a game a version's cheat name. */
    Widescreen("widescreen", "off"),
    HudPosition("hud_position", "center"),
    /** 60 fps code, stored as [Widescreen]. */
    Fps("fps60", "off"),
    /** Extra pictures between the game's own ([Interpolation]): off, own (Joey64's), ls (Lossless Scaling, the player's file). */
    Interp("interp", "off"),
    /** The pictures a second [Interp] aims for: 60 or 120. */
    InterpTo("interp_to", "60"),
    /** Texture packs (mockup 2026-11-15; TexturePacks.kt): All games "on" / "off"; a game "on" (Auto), "off" (None) or "pack:<id>". */
    TexPack("texpack", "on");

    /**
     * The value a row has when nobody set it. Frame pacing's Auto (queue 5l) picks [pacingAuto]: Steady on a screen running at 120 Hz (2026-11-15:
     * RG477M, Paper Mario at 30 fps: Lowest lag showed 9-14% of frames for 3 refreshes instead of 4, Steady none,
     * at the same poll-to-display, 19-33 ms); 60 Hz screens keep Lowest lag (Steady costs 8-16 ms there).
     * Since 0.2.8 the 120 Hz default is Steady, less lag (2026-11-25: 22/22 short compat on all
     * four 120 Hz devices; 10 minutes of DK64 upscaled 191 -> 13, 21 -> 0, 131 -> 1 stutters; Odin 2 Portal Smash 4x
     * 56.6 -> 60.3 fps; 0-9 ms more lag), with a 40 ms audio start (audio_out.cpp) and 8 missed slots allowed (vk_context.cpp).
     */
    val default: String get() = base

    companion object {
        /** The screen runs at 100 Hz or more (set by [ScreenRefresh.update] when an activity starts). */
        @Volatile var highRefresh = false
        /** The screen's fastest rate at its size, rounded (Frame pacing's Auto line: "on this 120 Hz screen"). */
        @Volatile var refreshHz = 60
        /** The same rate unrounded (GpuRules' 60 Hz class: a "60 Hz" panel can report 60.5-61 Hz). */
        @Volatile var refreshRate = 60f
        /** The screen's shape, its long side over its short one (Sides of the picture's "None at this shape"). */
        @Volatile var screenShape = 16f / 9f
        /** Black frame insertion can work here: a screen at a whole multiple of 60 Hz from 120 up (the host shows a black
         * refresh between pictures only then). Off it, the row is greyed "Needs a 120 Hz screen" (2026-11-29). */
        val bfiScreen: Boolean get() = bfiModes
        /** Some mode of the screen at its size is a BFI rate (set by [ScreenRefresh.update] from every mode, so a 60/120 Hz
         *  switch set to 60, or a 144 Hz screen that also has 120, keeps the row). */
        @Volatile var bfiModes = false
        /** The screen has a 120 Hz mode at its size, and whether games run at it as it is set now (Interpolate to › 120). */
        @Volatile var screen120 = false
        @Volatile var screenAt120 = false
        /** A rate black frame insertion works at: a whole multiple of 60 Hz from 120 up. */
        fun bfiRate(hz: Float): Boolean = Math.round(hz).let { it >= 118 && (it % 60).let { r -> r <= 2 || r >= 58 } }
        /** What Frame pacing's Auto plays with on this screen: Steady, less lag at 100 Hz and up, else Lowest lag. */
        val pacingAuto: String get() = if (highRefresh) "timed" else "lowest"
        /** A Frame pacing value with Auto resolved. */
        fun pacing(value: String): String = if (value == "auto") pacingAuto else value
        fun of(key: String) = entries.firstOrNull { it.key == key }
        /** The rows the N64 video filters' Look preset sets. */
        val LOOK_KEYS = listOf(ViAa, ViBilinear, DitherFilter, Divot, GammaDither)
        /** Rows that only do something when the game is drawn above Native (1x). */
        val UPSCALE_ONLY = setOf(Supersample, NativeTexLod, NativeTexRect)
        /** Of [AT_START], what parallel-RDP takes between frames: a change in Game settings needs no restart there. */
        val LIVE_PARALLEL = setOf(Resolution, Supersample, NativeTexLod, NativeTexRect)
        /** Those for this play: none with GLideN64, or where the play's 1x isn't the setting's ([fixed]: a room, a RetroArch preset). */
        fun live(parallel: Boolean, fixed: Boolean): Set<VideoKey> = if (parallel && !fixed) LIVE_PARALLEL else emptySet()
        /** Every game's: a game has none of its own. */
        val ALL_GAMES = setOf(OrientationUse, TvOutput, CompanionScreen, PortraitPage, SwapScreens)
        /**
         * A row's [keys] put back on a game's page: those that are the game's own. A row with none of those is every game's
         * and goes back to its default there too ([ALL_GAMES]); one with both leaves every game's as it is.
         */
        fun resetOnGame(keys: Collection<VideoKey>): Set<VideoKey> = (keys - ALL_GAMES).ifEmpty { keys }.toSet()
        /** Rows read when the game starts, not while it runs. */
        val AT_START = setOf(Resolution, Renderer, Driver, Pacing, Supersample, NativeTexLod, NativeTexRect, Widescreen, HudPosition, Fps, Interp, InterpTo, TexPack)
    }
}

/**
 * One choice of a setting: the stored value, what the row shows ([label]) and the line under it in the popup ([detail]),
 * as string resources. [labelText] / [detailText] stand in for them where the words are made when shown: an added
 * driver's own name and line, a bundled driver's name, Frame pacing Auto's line.
 */
data class VideoChoice(val value: String, @StringRes val label: Int, @StringRes val detail: Int? = null, val experimental: Boolean = false,
                       val labelText: ((Words) -> String)? = null, val detailText: ((Words) -> String)? = null) {
    fun label(words: Words): String = labelText?.invoke(words) ?: words.get(label)
    fun detail(words: Words): String? = detailText?.invoke(words) ?: detail?.let { words.get(it) }
}

object VideoChoices {
    val shaderResolution = listOf(
        VideoChoice("selected", R.string.shader_resolution_selected, R.string.shader_resolution_selected_detail),
        VideoChoice("auto", R.string.picture_auto, R.string.shader_resolution_auto),
        VideoChoice("native", R.string.shader_resolution_native, R.string.shader_resolution_native_detail))
    private val PACING_NAMES = mapOf("lowest" to R.string.video_choice_pacing_lowest, "steady" to R.string.video_choice_pacing_steady,
        "timed" to R.string.video_choice_pacing_timed)
    val resolution = listOf(
        // Each line is the size most games draw at (320 x 240 at native).
        VideoChoice("1", R.string.video_choice_res_native, R.string.video_choice_res_native_detail),
        step("1.5"), step("2"), step("2.5"), step("3"), step("3.5"), step("4"), step("5"), step("6"),
        step("8", strong = true), step("9", strong = true))
    /** [value]'s step by its own name ([ResStep.title]); its line is the size, and for the top steps that they need a [strong] device. */
    private fun step(value: String, strong: Boolean = false): VideoChoice {
        val s = ResStep.of(value)!!
        val size = "${320 * s.across} × ${240 * s.down}"
        return VideoChoice(value, 0, labelText = { s.title },
            detailText = { words -> if (strong) words.get(R.string.video_choice_res_strong_detail, size) else size })
    }
    val aspect = listOf(
        VideoChoice("auto", R.string.video_choice_auto, R.string.video_choice_aspect_auto_detail),
        VideoChoice("4:3", R.string.video_choice_4_3, R.string.video_choice_aspect_4_3_detail),
        VideoChoice("16:9", R.string.video_choice_16_9, R.string.video_choice_aspect_16_9_detail),
        VideoChoice("stretch", R.string.video_choice_stretch, R.string.video_choice_stretch_detail))
    val onOff = listOf(VideoChoice("off", R.string.common_off), VideoChoice("on", R.string.common_on))
    /** The options drawing's names and lines (2026-12-18); Fit keeps the value On had. */
    val integer = listOf(
        VideoChoice("off", R.string.common_off, R.string.video_choice_integer_off_detail),
        VideoChoice("on", R.string.video_choice_integer_fit, R.string.video_choice_integer_fit_detail),
        VideoChoice("fill", R.string.video_choice_integer_fill, R.string.video_choice_integer_fill_detail),
        VideoChoice("smart", R.string.video_choice_integer_smart, R.string.video_choice_integer_smart_detail))
    /** Which way, as the orient mockup draws it: Auto, Landscape, Portrait. */
    val orientation = listOf(
        VideoChoice("auto", R.string.video_choice_auto, R.string.video_choice_orient_auto_detail),
        VideoChoice("landscape", R.string.video_choice_landscape, R.string.video_choice_landscape_detail),
        VideoChoice("portrait", R.string.video_choice_portrait, R.string.video_choice_orient_portrait_detail))
    /** Use it for (All games only): games only is how Joey64 was before. */
    val orientationUse = listOf(
        VideoChoice("both", R.string.video_orient_use_both, R.string.video_orient_use_both_detail),
        VideoChoice("games", R.string.video_orient_use_games, R.string.video_orient_use_games_detail),
        VideoChoice("library", R.string.video_orient_use_library, R.string.video_orient_use_library_detail))
    val tvOutput = listOfNotNull(
        VideoChoice(com.joeysretro.joey64.video.OtherScreen.TV, R.string.video_tv_only, R.string.video_tv_only_detail),
        VideoChoice(com.joeysretro.joey64.video.OtherScreen.INFO, R.string.video_tv_info, R.string.video_tv_info_detail, experimental = true).takeIf { com.joeysretro.joey64.video.OtherScreen.PAGES },
        VideoChoice(com.joeysretro.joey64.video.OtherScreen.MIRROR, R.string.video_tv_mirror, R.string.video_tv_mirror_detail))
    val sharpen = listOf(
        VideoChoice("off", R.string.common_off), VideoChoice("cas", R.string.video_choice_cas, R.string.video_choice_cas_detail),
        VideoChoice("fsr", R.string.video_choice_fsr, R.string.video_choice_fsr_detail),
        VideoChoice("sgsr", R.string.video_choice_sgsr, R.string.video_choice_sgsr_detail))
    val renderer = listOf(
        VideoChoice("auto", R.string.video_choice_auto, R.string.video_choice_renderer_auto_detail),
        VideoChoice("parallel", R.string.video_choice_parallel, R.string.video_choice_parallel_detail),
        VideoChoice("gliden64", R.string.video_choice_gliden64, R.string.video_choice_gliden64_detail))
    /** Bundled drivers removed from the app (GpuRules.Driver): a saved pick of one runs as Auto. */
    val REMOVED_DRIVERS = setOf("faux123", "r2", "apex", "purple", "duo", "k11", "purple19", "turnipz", "panvk")
    /** The bundled drivers this GPU can run ([gpuFamily]), then the ones the user added (queue 5k, [UserDrivers.listed]) as "user:<key>". */
    val driver get() = driversFor(gpuFamily) + userDrivers()
    private fun userDrivers() = UserDrivers.listed.map { d -> VideoChoice(d.value, 0, labelText = { d.name }, detailText = { w -> d.line(w) }) }

    /** This device's GPU family, "adreno" or "mali" (null: not known, every driver listed); the launcher sets it ([familyOf]). */
    @Volatile var gpuFamily: String? = null
    /** Bundled drivers for one GPU family only (2026-12-07). */
    private val ADRENO_DRIVERS = setOf("bundled", "turnip", "joey64")
    private val MALI_DRIVERS = setOf("malisx2")
    /** The bundled choices shown on [family]: Auto and System everywhere, the Turnip family on Adreno, malisx2 on Mali. */
    fun driversFor(family: String?): List<VideoChoice> = when (family) {
        "adreno" -> DRIVERS.filter { it.value !in MALI_DRIVERS }
        "mali" -> DRIVERS.filter { it.value !in ADRENO_DRIVERS }
        else -> DRIVERS
    }
    /** The family from the `device` pref gpu_family the game screen keeps, else kgsl (Adreno) or /dev/mali0 (Mali), else null. */
    fun familyOf(context: android.content.Context): String? {
        val kept = context.getSharedPreferences("device", android.content.Context.MODE_PRIVATE).getString("gpu_family", null)
        return when {
            kept != null -> kept.takeIf { it.startsWith("adreno") || it.startsWith("mali") }?.let { if (it.startsWith("adreno")) "adreno" else "mali" }
            java.io.File("/sys/class/kgsl/kgsl-3d0/gpu_model").exists() -> "adreno"
            java.io.File("/dev/mali0").exists() -> "mali"
            else -> null
        }
    }
    /** A bundled driver: its own name, never translated. */
    private fun named(value: String, name: String, @StringRes detail: Int) = VideoChoice(value, 0, detail, labelText = { name })
    private val DRIVERS = listOf(
        VideoChoice("auto", R.string.video_choice_auto, R.string.video_choice_driver_auto_detail),
        VideoChoice("bundled", R.string.video_choice_driver_bundled, R.string.video_choice_driver_adreno_only),
        // Every bundled driver by name (2026-11-15, the driver trial's list: GpuRules.Driver), for testers to pick one.
        named("turnip", "Turnip Gen8", R.string.video_choice_driver_turnip_detail),
        named("joey64", "Joey64 Turnip", R.string.video_choice_driver_joey64_detail),
        named("malisx2", "malisx2", R.string.video_choice_driver_malisx2_detail),
        VideoChoice("system", R.string.video_choice_driver_system, R.string.video_choice_driver_system_detail))
    /** Auto first (queue 5l): its line says what it picks on this screen, so Steady's line no longer names 120 Hz screens. */
    val pacing get() = listOf(
        VideoChoice("auto", R.string.video_choice_auto, detailText = { w ->
            w.get(R.string.video_choice_pacing_auto_detail, w.get(PACING_NAMES.getValue(VideoKey.pacingAuto)), VideoKey.refreshHz) }),
        VideoChoice("lowest", R.string.video_choice_pacing_lowest, R.string.video_choice_pacing_lowest_detail),
        VideoChoice("steady", R.string.video_choice_pacing_steady, R.string.video_choice_pacing_steady_detail),
        // No Experimental tag since it became the 120 Hz default (2026-11-25).
        VideoChoice("timed", R.string.video_choice_pacing_timed, R.string.video_choice_pacing_timed_detail))
    val look = listOf(
        VideoChoice("auto", R.string.video_choice_auto),
        VideoChoice("original", R.string.video_choice_look_original, R.string.video_choice_look_original_detail),
        VideoChoice("sharp", R.string.video_choice_look_sharp, R.string.video_choice_look_sharp_detail),
        VideoChoice("sharper", R.string.video_choice_look_sharper, R.string.video_choice_look_sharper_detail))
    val deinterlace = listOf(VideoChoice("bob", R.string.video_choice_bob, R.string.video_choice_bob_detail),
        VideoChoice("weave", R.string.video_choice_weave, R.string.video_choice_weave_detail))
    /** All games' Widescreen and 60 fps (a game's own popup lists its versions instead). */
    val extrasAll = listOf(VideoChoice("off", R.string.common_off, R.string.video_choice_extras_off_detail),
        VideoChoice("auto", R.string.video_choice_extras_auto))
    val interp = listOf(VideoChoice("off", R.string.common_off),
        VideoChoice(Interpolation.OWN, R.string.video_choice_interp_own, R.string.video_choice_interp_own_detail),
        VideoChoice(Interpolation.LS, R.string.video_choice_interp_ls, R.string.video_choice_interp_ls_detail))
    val interpTo = listOf(named("60", "60", R.string.video_choice_interp_60_detail), named("120", "120", R.string.video_choice_interp_120_detail))
    /** Crop edges' named amounts (lines of 240); Exact is a share of the picture, 0-15% ([CROP_RANGE]). */
    val crop = listOf(
        VideoChoice("0", R.string.common_off, R.string.crop_choice_off_detail),
        VideoChoice("4", R.string.crop_choice_thin, R.string.crop_choice_thin_detail),
        VideoChoice("8", R.string.crop_choice_normal, R.string.crop_choice_normal_detail),
        VideoChoice("12", R.string.crop_choice_wide, R.string.crop_choice_wide_detail),
        VideoChoice("16", R.string.crop_choice_widest, R.string.crop_choice_widest_detail))
    /** Crop edges › Exact: percent of the picture off each edge, 1% steps (zoom mockup 2026-12-11). */
    val CROP_RANGE = 0..15
    /** Crop edges › Zoom's named sizes, percent; Exact is any of [ZOOM_RANGE]. */
    val zoom = listOf(
        VideoChoice("85", R.string.zoom_choice_smaller, R.string.zoom_choice_smaller_detail),
        VideoChoice("100", R.string.common_off, R.string.zoom_choice_off_detail),
        VideoChoice("110", R.string.zoom_choice_little, R.string.zoom_choice_little_detail),
        VideoChoice("120", R.string.zoom_choice_more, R.string.zoom_choice_more_detail))
    val ZOOM_RANGE = 70..150
    /** Crop edges › How. */
    val cropHow = listOf(VideoChoice("crop", R.string.crop_how_crop, R.string.crop_how_crop_detail),
        VideoChoice("zoom", R.string.crop_how_zoom, R.string.crop_how_zoom_detail))
    val nativeTexLod = listOf(VideoChoice(VideoSettings.AUTO, R.string.video_choice_auto, R.string.video_detail_lod_auto)) + onOff
    val supersample = listOf(
        VideoChoice("off", R.string.common_off), VideoChoice("1/2", R.string.video_choice_2x), VideoChoice("1/4", R.string.video_choice_4x),
        VideoChoice("1/8", R.string.video_choice_8x))

    fun of(key: VideoKey): List<VideoChoice> = when (key) {
        VideoKey.Resolution -> resolution
        VideoKey.ShaderResolution -> shaderResolution
        VideoKey.Aspect -> aspect
        VideoKey.Integer -> integer
        VideoKey.Orientation -> orientation
        VideoKey.OrientationUse -> orientationUse
        VideoKey.TvOutput -> tvOutput
        VideoKey.CompanionScreen, VideoKey.PortraitPage, VideoKey.Hints, VideoKey.SwapScreens -> onOff
        VideoKey.Sharpen -> sharpen
        VideoKey.Renderer -> renderer
        VideoKey.Driver -> driver
        VideoKey.Pacing -> pacing
        VideoKey.Deinterlace -> deinterlace
        VideoKey.Supersample -> supersample
        VideoKey.NativeTexLod -> nativeTexLod
        VideoKey.HudPosition -> listOf(VideoChoice("center", R.string.video_hud_center), VideoChoice("sides", R.string.video_hud_sides))
        VideoKey.Widescreen, VideoKey.Fps -> extrasAll
        VideoKey.Interp -> interp
        VideoKey.InterpTo -> interpTo
        VideoKey.Crop -> crop
        VideoKey.CropHow -> cropHow
        VideoKey.Zoom -> zoom
        else -> onOff
    }

    fun label(words: Words, key: VideoKey, value: String): String = (if (key == VideoKey.Driver) DRIVERS + userDrivers() else of(key))
        .firstOrNull { it.value == value }?.label(words)
        // An added driver that isn't there any more, or a bundled one taken out (2026-12-05), runs as Auto (MainActivity.setupGpu).
        ?: if (key == VideoKey.Driver && (value.startsWith(UserDriver.PREFIX) || value in REMOVED_DRIVERS)) words.get(R.string.video_choice_auto)
        // A game's own Widescreen / 60 fps: the version's cheat name, as its popup names it.
        else if (key == VideoKey.Widescreen || key == VideoKey.Fps) GameExtras.fpsLabel(value)
        else if (key == VideoKey.Crop) words.get(R.string.crop_choice_crop_pct, GameCrop.percentOf(value))
        else if (key == VideoKey.Zoom) words.get(R.string.crop_choice_zoom_pct, value.toIntOrNull() ?: 100) else value
}

/** Video settings with every key filled in: All games over the defaults, then a game's own keys. */
data class VideoSettings(val values: Map<VideoKey, String>) {
    operator fun get(k: VideoKey): String = values[k] ?: k.default
    /** SGSR is a Vulkan display filter. Keep the saved choice when a preset takes over. */
    fun sharpenMode(parallel: Boolean): Int = when (get(VideoKey.Sharpen)) {
        "cas" -> 1
        "fsr" -> 2
        "sgsr" -> if (parallel && !Slang.isSlang(get(VideoKey.Shader))) 3 else 0
        else -> 0
    }

    /** Integer scaling as display_opts.h counts it. */
    val integerMode: Int get() = when (get(VideoKey.Integer)) { "on" -> 1; "fill" -> 2; "smart" -> 3; else -> 0 }

    fun on(k: VideoKey) = get(k) == "on"
    /** Auto follows Sharp at every resolution, including for individual rows of a custom Look. */
    fun filterOn(k: VideoKey) = (if (get(k) == AUTO) LOOKS.getValue("sharp")[k] else get(k)) == "on"
    /** Resolution's step; one this version doesn't know plays at native. */
    val step: ResStep get() = ResStep.of(get(VideoKey.Resolution)) ?: ResStep.NATIVE
    fun int(k: VideoKey) = get(k).toIntOrNull() ?: k.default.toInt()

    /** The Look preset these filter rows match, or "custom". */
    val look: String get() = LOOKS.entries.firstOrNull { (_, v) -> VideoKey.LOOK_KEYS.all { get(it) == v.getValue(it) } }?.key ?: "custom"

    fun lookLabel(words: Words): String {
        if (look != "auto") return VideoChoices.look.firstOrNull { it.value == look }?.label(words) ?: words.get(R.string.video_choice_look_custom)
        return words.get(R.string.video_choice_look_auto_gives, words.get(R.string.video_choice_look_sharp))
    }

    companion object {
        const val AUTO = "auto"
        val DEFAULTS = VideoSettings(emptyMap())

        /** What each Look preset sets the filter rows to (the dev switches sharp and sharp2). */
        val LOOKS: Map<String, Map<VideoKey, String>> = linkedMapOf(
            "auto" to VideoKey.LOOK_KEYS.associateWith { "on" } + mapOf(VideoKey.ViAa to AUTO, VideoKey.ViBilinear to AUTO),
            "original" to VideoKey.LOOK_KEYS.associateWith { "on" },
            "sharp" to VideoKey.LOOK_KEYS.associateWith { "on" } + mapOf(VideoKey.ViAa to "off", VideoKey.ViBilinear to "off"),
            "sharper" to VideoKey.LOOK_KEYS.associateWith { "on" } + mapOf(VideoKey.ViAa to "off", VideoKey.ViBilinear to "off", VideoKey.DitherFilter to "off"),
        )

        fun resolve(all: Map<VideoKey, String>, game: Map<VideoKey, String>?): VideoSettings = VideoSettings(all + (game ?: emptyMap()))

        fun toJson(m: Map<VideoKey, String>) = JSONObject().apply {
            put("version", 1)
            if (VideoKey.Hdr in m) put(HdrUpgrade.VERSION_KEY, HdrUpgrade.VERSION)
            for ((k, v) in m) put(k.key, v)
        }
        fun fromJson(o: JSONObject): Map<VideoKey, String> = o.keys().asSequence().mapNotNull { k ->
            VideoKey.of(k)?.takeIf { it != VideoKey.Hdr || HdrUpgrade.current(o) }?.let { it to o.optString(k) }?.takeIf { it.second.isNotEmpty() }
                // Keep an explicit per-game Auto even when the global setting names a different driver.
                ?.let { (key, id) -> when {
                    key != VideoKey.Driver -> key to id
                    id in VideoChoices.REMOVED_DRIVERS -> key to AUTO
                    else -> key to (com.joeysretro.joey64.GpuRules.Driver.canonical(id) ?: id)
                } }
                // Gamma was in tenths (5..20) until it moved by 0.01.
                ?.let { (key, s) -> if (key == VideoKey.Gamma && s.toIntOrNull() in 5..20) key to "${s}0" else key to s }
        }.toMap()

        /** Brightness, contrast and saturation in percent (-50..50); gamma in hundredths (50..200). */
        val COLOUR_RANGE: Map<VideoKey, IntRange> = mapOf(
            VideoKey.Brightness to (-50..50), VideoKey.Contrast to (-50..50),
            VideoKey.Saturation to (-50..50), VideoKey.Gamma to (50..200))
        val STRENGTH_RANGE = 0..100

        fun colourLabel(k: VideoKey, v: Int): String = if (k == VideoKey.Gamma) "%d.%02d".format(java.util.Locale.ROOT, v / 100, v % 100)
            else if (v > 0) "+$v%" else "$v%"
    }
}

/**
 * What a game starts with, from its [VideoSettings]: the core's options for the renderer in use,
 * process environment the host and core read, and the host's display state. Pure, so it's tested.
 */
data class VideoApply(
    val coreOptions: Map<String, String>,
    val env: Map<String, String>,
) {
    companion object {
        /** [audioLow]: Settings › Audio's Latency is Low for this game (Steady, less lag then plays Steady). */
        fun of(v: VideoSettings, parallel: Boolean, audioLow: Boolean = false): VideoApply {
            val opts = LinkedHashMap<String, String>()
            fun tf(k: VideoKey) = if (v.filterOn(k)) "True" else "False"
            if (parallel) {
                opts["mupen64plus-parallel-rdp-upscaling"] = v.step.option
                opts["mupen64plus-parallel-rdp-vi-aa"] = tf(VideoKey.ViAa)
                opts["mupen64plus-parallel-rdp-vi-bilinear"] = tf(VideoKey.ViBilinear)
                opts["mupen64plus-parallel-rdp-dither-filter"] = tf(VideoKey.DitherFilter)
                opts["mupen64plus-parallel-rdp-divot-filter"] = tf(VideoKey.Divot)
                opts["mupen64plus-parallel-rdp-gamma-dither"] = tf(VideoKey.GammaDither)
                opts["mupen64plus-parallel-rdp-deinterlace-method"] = if (v[VideoKey.Deinterlace] == "weave") "Weave" else "Bob"
                opts["mupen64plus-parallel-rdp-downscaling"] = v[VideoKey.Supersample].takeIf { it in setOf("1/2", "1/4", "1/8") } ?: "disable"
                opts["mupen64plus-parallel-rdp-native-texture-lod"] = when (v[VideoKey.NativeTexLod]) {
                    VideoSettings.AUTO -> "Auto"
                    "off" -> "False"
                    else -> "True"
                }
                opts["mupen64plus-parallel-rdp-native-tex-rect"] = tf(VideoKey.NativeTexRect)
                // Upscaled, skip the extra 1x pass: game memory gets the upscaled picture averaged down
                // (deep dive idea 1: +17-21% uncapped at 2x, +8.6% at 4x). No effect at 1x.
                opts["mupen64plus-parallel-rdp-super-sampled-read-back"] = "True"
            } else {
                opts["mupen64plus-EnableNativeResFactor"] = v.step.whole.toString() // whole numbers only
            }
            val env = LinkedHashMap<String, String>()
            // Steady on a 120 Hz screen is auto (3): Steady until the swapchain queue backs up, then timed pacing
            // (2026-11-17: game 59 45-52 -> 13-16 ms poll->display, other games unchanged).
            when (VideoKey.pacing(v[VideoKey.Pacing])) {
                "steady" -> env["N64_SWAP_INTERVAL"] = if (VideoKey.highRefresh) "3" else "1"
                // Settings › Audio's Latency Low (10 ms, never grows) crackles under timed pacing's 40 ms-start
                // audio, so on a 120 Hz screen it plays Steady (auto) instead (2026-11-30;
                // Odin 3 Portal Low + Steady: 0 underruns in Banjo and Paper Mario).
                "timed" -> env["N64_SWAP_INTERVAL"] = if (audioLow && VideoKey.highRefresh) "3" else "2"
            }
            // Look's Sharp preset no longer turns on the sharp-pixels drawing (Picture mockup's Q1, 2026-11-08):
            // that is Shader's Sharp pixels now (Auto gives it at Native on most screens).
            return VideoApply(opts, env)
        }


        /** The picture's shape as W:H (0:0 = stretch to the screen); Auto takes the widescreen code's [widescreen] shape. */
        fun aspect(v: VideoSettings, widescreen: Pair<Int, Int>?): Pair<Int, Int> = when (v[VideoKey.Aspect]) {
            "16:9" -> 16 to 9
            "stretch" -> 0 to 0
            "4:3" -> 4 to 3
            else -> widescreen ?: (4 to 3)
        }
    }
}

/**
 * Where Video lives: `files/video/all.json` (All games) and `files/video/games/<save name>.json`
 * (only the keys changed for that game). Both the launcher and the game screen read it. Written
 * whole (`.part`, then renamed), as Controls is.
 */
class VideoStore(private val dir: File) {
    constructor(context: Context) : this(File(context.filesDir, "video"))

    private val allFile = File(dir, "all.json")
    private val games = File(dir, "games")

    fun all(): Map<VideoKey, String> = read(allFile) ?: emptyMap()
    fun saveAll(m: Map<VideoKey, String>) = write(allFile, m)
    fun game(saveName: String): Map<VideoKey, String>? = read(gameFile(saveName))
    fun saveGame(saveName: String, m: Map<VideoKey, String>) { if (m.isEmpty()) removeGame(saveName) else write(gameFile(saveName), m) }
    fun removeGame(saveName: String) { gameFile(saveName).delete() }
    fun gamesWithOwn(): List<String> = games.listFiles { f -> f.isFile && f.name.endsWith(".json") }
        ?.map { it.name.removeSuffix(".json") }?.sorted() ?: emptyList()
    fun forGame(saveName: String?): VideoSettings = VideoSettings.resolve(all(), saveName?.takeIf { it.isNotEmpty() }?.let { game(it) })

    private fun gameFile(saveName: String) = File(games, ControlsStore.safe(saveName) + ".json")

    private fun read(f: File): Map<VideoKey, String>? {
        if (!f.isFile) return null
        return try { VideoSettings.fromJson(JSONObject(f.readText())) } catch (e: Exception) { JLog.e(TAG, "can't read ${f.name}: ${e.javaClass.simpleName}"); null }
    }

    private fun write(f: File, m: Map<VideoKey, String>) {
        try {
            f.parentFile?.mkdirs()
            val part = File(f.parentFile, f.name + ".part")
            part.writeText(VideoSettings.toJson(m).toString(1))
            if (!part.renameTo(f)) { f.delete(); if (!part.renameTo(f)) throw java.io.IOException("can't rename ${part.name}") }
        } catch (e: Exception) {
            JLog.e(TAG, "can't write ${f.name}: $e")
        }
    }

    private companion object { const val TAG = "Joey64Video" }
}
