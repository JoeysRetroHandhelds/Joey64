package com.joeysretro.joey64

import android.view.Surface

/** JNI surface of libjoey64host.so. All calls are cheap; the emulator runs on its own native thread. */
object NativeBridge {
    init { System.loadLibrary("joey64host") }

    /** The page from the game (companion.h, companion/GamePage): what to read, null to give it up. False: not a plan the host takes. */
    external fun pagePlan(token: Int, plan: IntArray?): Boolean
    external fun pageVisible(token: Int, visible: Boolean)
    /** The values of the last frame, then its place in time, the map's words and the copy's number; null when there are none to show now. */
    external fun pageValues(token: Int): IntArray?
    /** The scene's picture bytes, once they were copied for the place in time [epoch]; [pageRetry]: copy them again. */
    external fun pageTextures(token: Int, epoch: Int): ByteArray?
    external fun pageRetry(token: Int, epoch: Int)

    /** Blocking, caller owns the read-only descriptor. -1 clears the pending import. */
    external fun importPlayerModules(fd: Int): Boolean

    /** Whether the file behind [fd] (read-only, the caller's) is one interpolation can use. Blocking; keeps nothing. */
    external fun checkPlayerModules(fd: Int): Boolean

    /** The most compute invocations in one group the GPU reported at the last [probeVulkan] (0: not probed). */
    external fun computeGroupLimit(custom: Boolean): Int

    /** Interpolation as it runs in this play ([com.joeysretro.joey64.video.InterpRun]): bits 0-1 why it is off, 4-5 why 120 became 60, 8 it ran at 120, 9 the GPU was too busy. */
    external fun interpolationState(): Int

    /** Last displayed frame: -1 for black frame insertion, 60/120 for interpolation, 0 for neither. */
    external fun videoStats(): Int

    /** The session log file every native log line is also written to (LogFiles); null closes it. */
    external fun openLog(path: String?)

    /** One line from the Kotlin side into logcat and the session log (JLog). */
    external fun log(prio: Int, tag: String, msg: String)

    /** Waits (at most a second) until every line logged so far is in the session log file (JLog.flush). */
    external fun flushLog()

    /** dlopen the core and call retro_init. corePath = absolute path of the core .so. */
    external fun loadCore(corePath: String, systemDir: String, saveDir: String): Boolean

    /**
     * An uncaught Java exception is about to end the process: write the game's save RAM if it changed since the last
     * write (the host's crash flush; a fatal native signal does the same itself). Nothing when no game is loaded.
     */
    external fun crashFlush()

    /** Since when (its own clock, 0: not in one) the game thread and the present thread are in a call that shows a picture. */
    external fun screenCalls(out: LongArray)
    /** Thread [thread] of [screenCalls] never came back: the GPU counts as lost. Doesn't block. */
    external fun screenLost(thread: Int)
    /** [crashFlush] for a game thread stuck in the driver. Can block on the storage: never on the main thread. The process writes no save after it. */
    external fun stuckFlush()

    /**
     * Load a ROM. Must be called after setSurface so the HW context exists. saveName: the ROM's file
     * name without extension, as RetroArch names saves; empty = name the save by the ROM's hash.
     */
    external fun loadGame(romPath: String, saveName: String, rg353p: Boolean): Boolean

    /** [HeldRom]: [size] bytes for a ROM, which [loadGame] takes as "held:<id>"; null when there's no room. [romDrop] frees them. */
    external fun romHold(id: Int, size: Int): java.nio.ByteBuffer?
    external fun romDrop(id: Int)

    /**
     * Before loadGame: the cartridge to start with a 64DD disk (a romPath ending .ndd/.d64), "" for the disk alone.
     * F-Zero X Expansion Kit needs F-Zero X (Japan); other disks boot the 64DD IPL with no cartridge.
     */
    external fun setDdCart(path: String)

    /**
     * Before loadGame: a 64DD disk's RetroAchievements hash, the MD5 of the whole disk file as dumped (rc_hash_n64 hashes
     * an .ndd unswapped), "" for a cartridge. Used for a disk on its own (a disk with a cartridge keeps the cartridge's hash,
     * as RetroAchievements keys the F-Zero X Expansion Kit subset); without it such a disk never loaded its set (report 1423).
     */
    external fun setDiskHash(md5: String)

    /**
     * Before loadGame: each player's (port 1-4) Transfer Pak Game Boy game and save (files the core opens itself), ""
     * for none; four of each. The host starts the cartridge through the core's Transfer Pak subsystem and gives every
     * port its own pair (core tpak-ports: N64_TPAK_ROM_<n> / N64_TPAK_RAM_<n>, README work order (44)).
     */
    external fun setTransferPak(gbRoms: Array<String>, gbSaves: Array<String>)

    /**
     * Before loadGame: the switches ("KEY=value") to set should the game turn out to run without run-ahead (a disk, a Game Boy
     * save, the microphone), which the host knows once the core has it. None: empty.
     */
    external fun setWithoutRunAhead(env: Array<String>)

    /** Before loadGame: true = Vulkan (parallel-RDP/RSP), false = GLES3 (GLideN64). */
    external fun setRenderer(vulkan: Boolean)

    /** Before loadGame: load a custom Vulkan driver (Turnip, malisx2) via libadrenotools. Dirs end with '/'; empty libName = none. */
    external fun setVulkanDriver(driverDir: String, libName: String, hookDir: String, tmpDir: String)

    /**
     * Before loadGame: the first Vulkan GPU of the system driver (custom = false) or of the driver
     * given to setVulkanDriver, as "vendorID|apiMajor.minor|deviceName"; "" if none is usable.
     * A custom driver that fails here is skipped and the system driver used.
     */
    external fun probeVulkan(custom: Boolean): String

    /** Pipeline warm-up (video/PipelineWarmup, in the :warm process): "<rc>|<what>", rc 0 built, 1 already there, < 0 failed. */
    /** The warm-up's progress while [warmPipelines] runs: built | queued shl 32, -1 when the core doesn't say. */
    external fun warmProgress(): Long
    /** Asks the running warm-up to stop early and save what it built; false when the core can't. */
    external fun warmStop(): Boolean
    external fun warmPipelines(corePath: String, folder: String, list: String?, scale: Int, helpers: Int, force: Boolean): String

    /** After a loadGame on GL (no Vulkan): "GL_RENDERER|GL_VERSION" as the GL context read them; "" if none was made. */
    external fun glInfo(): String

    /** Sharp display: whole-number nearest prescale, then linear to the screen. Any time. */
    external fun setSharp(on: Boolean)

    /** Settings › Video: the picture's shape W:H (0:0 = stretch), integer scaling (0 off, 1 Fit, 2 Fill, 3 Smart), black frame insertion. Before the surface. */
    external fun setDisplay(aspW: Int, aspH: Int, integer: Int, bfi: Boolean)

    /** Touch controls in portrait: the picture's top in per mille of the screen's height (-1: centred, as without them). Any time. */
    external fun setPortraitTop(perMille: Int)
    /** Last actual game bottom in millionths of the window, or zero until the first portrait frame. */
    external fun portraitPageEdge(): Int
    /** Fill the camera cutout Off: the cutout's safe insets (px of a refW x refH window) the picture keeps out of; zeros for none. */
    external fun setSafeArea(l: Int, t: Int, r: Int, b: Int, refW: Int, refH: Int)

    /** A panel down the right over the paused game: per mille of the window's width it covers (0 none); showAgain shows it. */
    external fun setPanelRight(perMille: Int)

    /** Android's compositor deadline in microseconds (video/PaceDeadline; 0 not known), for the dev switch N64_PACE_DEADLINE=1. */
    external fun setPaceDeadline(us: Int)

    /** Settings › Video › Crop edges: lines of the N64's 240 off every edge (0 off); the next present shows it. */
    /** Crop edges: tenths of a line of 240 off every edge (GameCrop.tenthsOf); clears [setCropEdges]'s, keeps [setZoom]'s. */
    external fun setCrop(tenths: Int)
    /** Crop edges › Zoom: the picture this many percent bigger, only what runs off the screen cut; 100 off (display_opts.h zoomCut). */
    external fun setZoom(percent: Int)
    /** A game's own crop for each edge (video/GameCrop.kt EDGES): tenths of a line of 240; all 0 leaves [setCrop]'s. */
    external fun setCropEdges(left: Int, top: Int, right: Int, bottom: Int)

    /** Crop edges › Trim the game's border: on cuts off the black a game leaves around its own picture; the next present shows it. */
    external fun setTrim(on: Boolean)
    /** The game's measured border for the whole play ([com.joeysretro.joey64.video.GameTrim]), ten thousandths; [on] false: none measured. */
    external fun setTrimFixed(left: Int, top: Int, right: Int, bottom: Int, on: Boolean)

    /** The game's own border as the core last reported it: left, top, right, bottom in ten thousandths (all 0: none). */
    external fun viTrim(): IntArray?

    /** Settings › Video › Colour: brightness, contrast, saturation in percent (-50..50), gamma in hundredths (50..200). Any time. */
    external fun setColour(brightness: Int, contrast: Int, saturation: Int, gamma: Int)

    /** Settings › Video › Sharpening: 0 off, 1 CAS, 2 FSR, 3 SGSR; strength in percent. Any time. */
    external fun setSharpen(mode: Int, strength: Int)

    /**
     * Settings › Video › HDR: [screen] this screen takes HDR10 (read when Vulkan starts), [on], normal white and the peak in
     * nits; [sun] above 0 shows the calibration's sun of these nits instead of the picture. Any time.
     */
    external fun setHdr(screen: Boolean, on: Boolean, paper: Int, peak: Int, sun: Int)

    /** [setHdr]'s outcome: 0 the normal picture, 1 HDR10, 2 HDR10 couldn't be started (the normal picture for this play). */
    external fun hdrState(): Int

    /**
     * Settings › Video's Shader, Sides of the picture, Overlay and Colour's colour-blind help (look.glsl):
     * [ids] up to four shaders in order (0 none, 1 sharp pixels, 2 smooth, 3 CRT light, 4 CRT heavy,
     * 5 LCD grid, 6 NTSC composite), [params] 8 settings (0..255) per shader; scale 0 Auto, 1 the game's
     * size, 2 2x, 3 3x, 4 the screen's; sides 0 none, 1 blurred game, 2 Joey64 frame, 3 your image;
     * colourBlind 0 off, 1 red-, 2 green-, 3 blue-weak; overlay opacity in percent (0 off); place in
     * tenths of a percent of the window (placeW 0 = centred). Any time.
     */
    external fun pageOpen(surface: android.view.Surface): Long
    external fun pageDraw(handle: Long, bitmap: android.graphics.Bitmap, preset: Boolean): Boolean
    external fun pageClose(handle: Long)

    external fun setLook(ids: IntArray, params: IntArray, scale: Int, sides: Int, colourBlind: Int, overlay: Int,
                         placeX: Int, placeY: Int, placeW: Int)

    /** Paused: draws the last picture again with the display settings as they are now (the in-game Picture panel). */
    external fun showAgain()

    /**
     * Paused, after [setOptionsLive]: the game's picture is drawn again with the new resolution or filters, by frames nobody sees
     * or hears, and the game's state goes back. False: not paused.
     */
    external fun redrawPaused(): Boolean
    /** How the last [redrawPaused] went: 0 none, 1 waits (a resolution's shaders can take seconds), 2 on screen, 3 not possible here. */
    external fun redrawState(): Int

    /**
     * Where an [imgW] x [imgH] picture goes in a [winW] x [winH] window with the display settings now: x, y, w, h, then
     * the pixels that come off its left, top, right and bottom (the game's border [trim], saved with the picture, and
     * Crop edges). [flat]: a 4:3 picture of a game with automatic widescreen on, placed at 4:3. Any time.
     */
    external fun pictureRect(winW: Int, winH: Int, imgW: Int, imgH: Int, trim: IntArray?, flat: Boolean): IntArray

    /** The sides (slot 0) or overlay (slot 1) image as RGBA8, top row first; null clears it. Any time. */
    external fun setLookImage(slot: Int, rgba: ByteArray?, w: Int, h: Int)

    /**
     * Your own RetroArch preset (video/Slang.kt): the .slangp the game draws with (null: none) and the settings
     * changed from the preset's own ([names] with [values]). Colour goes before it, Sides and Overlay after;
     * Sharpening is off. Any time.
     */
    external fun setSlang(path: String?, names: Array<String>, values: FloatArray)

    /** How the newest preset loaded: "ok\n<path>", "error\n<path>\n<message>", or "" before it was tried. */
    external fun slangStatus(): String

    /** False when librashader isn't in this build (its .so is built separately, devtools/build-librashader.sh). */
    external fun slangAvailable(): Boolean

    /** A preset's settings, six strings each: name, description, the preset's value, minimum, maximum, step. {"!", message} on failure. */
    external fun slangParams(path: String): Array<String>

    /** The preset drawn on [argb] (w x h) at outW x outH, on a context of its own; null with err[0] the message. */
    external fun slangPreview(path: String, names: Array<String>, values: FloatArray, argb: IntArray, w: Int, h: Int,
                              outW: Int, outH: Int, err: Array<String?>): IntArray?

    /** Frees the previews' context (the popups closed). */
    external fun slangPreviewClose()

    external fun setSurface(surface: Surface?)

    /** The window in use gets a black picture before the next [setSurface] takes the game off it. */
    external fun surfaceBlack()
    /** The surface set by setSurface changed size (e.g. once the system bars are hidden). */
    external fun surfaceResized(w: Int, h: Int)
    external fun start()
    external fun pause(paused: Boolean)
    /** The game is held by [pause]. */
    external fun pagePaused(): Boolean
    /** A number that changes with every state loaded and every reset. */
    external fun pageJumps(): Int
    /** Frame advance: while paused, the game runs one more frame (without sound) and stays paused. */
    external fun stepFrame()
    /**
     * Stops the game. False when the core didn't stop within 3 s: [stopLeft] says whether it's still closing or was stuck
     * in a frame (Thor 2026-11-13), left behind, and this process can't start a game again.
     */
    external fun stop(): Boolean
    /** After a [stop] that returned false: 0 the core has closed since, 1 it's closing (a shader compile holds it), 2 it's stuck. */
    external fun stopLeft(): Int
    /** How long the core has been in its current frame, 0 between frames: seconds means it's stuck. */
    external fun coreStuckMs(): Long
    /** parallel-RDP's pipeline compiles: running now in the low 16 bits, finished so far above them; -1 on an older core. */
    external fun coreCompiling(): Long
    /** parallel-RDP's Preparing graphics wait: done (bits 0-15), total (16-31), state (32-39: 0 none, 1 waiting, 2 compiling); -1 on an older core. */
    external fun corePrepare(): Long
    /** Stops that wait: the game starts and the rest builds while it runs. */
    external fun corePrepareSkip()
    /** Vulkan: failed swapchain creates in a row, 0 once one is made (and on GLES). The run loop tries every 250 ms. */
    external fun swapchainFails(): Int
    /** Times the game turned the Voice Recognition Unit's microphone on this play (vru.cpp). */
    external fun vruMicAsks(): Int

    /** Before loadGame: override a core option (M3's profile DB will call this). */
    external fun setOption(key: String, value: String)

    /** Core options for the running game (Game settings from the pause menu): the emulation thread takes them between frames, a paused game on resume. */
    external fun setOptionsLive(keys: Array<String>, values: Array<String>)

    /**
     * The running game's texture pack: another one. [dir] holds `<header name>_HIRESTEXTURES.hts`,
     * [warm] is its warm-up list, [mb] the most memory it may take. Taken in between frames; a paused game's picture is
     * drawn again with it. False on an older core.
     */
    external fun setTexPack(dir: String, warm: String, mb: Int): Boolean
    /** The running game's texture pack on, or off with it kept in memory. False on an older core. */
    external fun showTexPack(on: Boolean): Boolean
    /** [0 none, 1 being read, 2 in, 3 couldn't be read; 1 once the last change is taken in; textures drawn now from the pack; textures drawn now], or null. */
    external fun texPackState(): IntArray?

    /**
     * The resolution the game is drawn at (across, + 16 x down), or 0 while one chosen in play isn't drawn yet: its shaders are
     * being built, or a fast-forward is below it. Lower than the chosen one when that didn't fit the memory.
     */
    external fun resolutionSettled(): Int

    /**
     * The resolution the game's first picture was drawn at (as [resolutionSettled]): lower than the start's when that didn't fit
     * the memory. 0 before it, and for the whole play when the resolution was changed (a hotkey, fast-forward) before it.
     */
    external fun resolutionAtStart(): Int

    /** Before loadGame: GameShark code ("ADDRESS VALUE" pairs, any separator), applied at load. */
    external fun addCheat(code: String)

    /** Before loadGame: the codes Hardcore keeps (the widescreen code, 2026-11-16); they go in [addCheat] too, for Casual. */
    external fun setHardcoreCodes(codes: Array<String>)
    /** Every cheat at once, one per string (its codes joined): a running game takes them between frames, a paused one on resume. */
    external fun setCheats(codes: Array<String>)

    /** Automatic widescreen's changes to the game's memory, three numbers each (address, the game's own word, the wide one): written while the memory holds the game's own; a save state gets those. Before loadGame. Empty: none. */
    external fun setWideCamera(pokes: IntArray)
    /** The GameShark cartridge's button down or up (its codes run only while it's down); between frames. */
    external fun setGameShark(down: Boolean)

    /** Debug: write RDRAM (as the core stores it) to path after the current frame. */
    external fun dumpRam(path: String)

    /** Emulated frames since start (wraps); the FPS counter samples it. */
    external fun framesRun(): Int
    /**
     * The core shut down, so no frames come: 0 it didn't, 1 it couldn't start the game (a damaged disk or disk save),
     * 2 it couldn't load the 64DD IPL BIOS (none for the disk's region), 3 netplay lost its connection to the room,
     * and a netplay join that failed before the game started (the game is never played alone): 4 the room can't be
     * reached (or isn't a Joey64 room), 5 the room turned the player down (taken or full), 6 this ROM isn't the host's; 7 the GPU stopped answering mid-game (VkContext::lost, code audit 3, M12); 9 as 2, for a development disk (it needs IPL_DEV.n64 or IPL.n64).
     */
    external fun coreShutDown(): Int
    /** Bytes of save RAM the last write couldn't put on disk (a full disk, or another write error); 0 once one is written. */
    external fun saveRamFailed(): Long
    /** The game's save is there but couldn't be read at its start: this play runs without it and never writes that file. */
    external fun saveHeld(): Boolean
    /**
     * Netplay (Play together's extras, or dev env N64_NETPLAY / N64_NETPLAY_SERVE): [in a room 1/0, hosting it 1/0,
     * players joined (bit per player, the host only), status (bit 0 de-synced, bits 1-4 player 1-4 left), the paused
     * player 1-4 or 0, the player this game waits for 1-4 or 0, this game's own player 1-4 (0 = not in a room),
     * the room's input delay in frames now (0 = not known yet; with N64_NETPLAY_SERVE=port:players:auto it moves
     * between 2 and 12 as the connection needs)].
     */
    external fun netplayInfo(): IntArray
    /**
     * The room's players, "1|AYN Thor|18;2|Odin 3|24" (player number; name, from env N64_NETPLAY_NAME or the device
     * model; that player's own ping to the room in ms, smoothed, the host's ~0). Once a second; "" until the first list.
     * This game's own player number is netplayInfo()[6].
     */
    external fun netplayPlayers(): String
    /**
     * The hosted room's port on the router (UPnP), "<state> <ip:port>": state 0 off, 1 looking, 2 open (players
     * outside join at ip:port), 3 no UPnP router answered, 4 the router refused, 5 opened but the router is behind
     * another NAT (players outside still can't reach it). The address is empty until 2 or 5.
     */
    external fun netplayOutside(): String
    /**
     * Play together's room screen: opens [port] (TCP and UDP) on the router by UPnP before the game, read back through
     * [netplayOutside]; the game's room server on the same port keeps that mapping. [netplayUpnpClose] removes it.
     */
    external fun netplayUpnpOpen(port: Int)
    external fun netplayUpnpClose()
    /** New frames presented since start (wraps): what the game drew, without repeats. */
    external fun framesDrawn(): Int
    /** The game's native frame rate (NTSC ~60, PAL 50), for the speed percentage. */
    external fun contentFps(): Double
    /** The newest frame times in ms (each frame's work, without waits), oldest first, into [out]; returns how many. */
    external fun frameTimes(out: FloatArray): Int
    /** Auto's speed check: [0] the work of every frame not fast-forwarded (ms), [1] how many, since the game loaded. */
    external fun workTotals(out: DoubleArray)
    /**
     * Send reports: the run's numbers since the game loaded into [out] (14 or more); returns how many.
     * 0 audio underruns, 1 poll->display ms mean (-1 none, OpenGL), 2 its max (0-2 from the 11th second on, past the boot), 3 highest thermal status
     * (-1 unknown), 4 highest headroom (-1 unknown), 5 Thermal fallback slowdowns, 6 parallel-RDP sync 1/0,
     * 7 CPU core interpreter 1 / dynarec 0, 8 ms from loading to the first frame (-1 none yet), 9 frames timed,
     * 10 95th and 11 99th percentile frame time in whole ms (-1 none), 12 frames over 33 ms,
     * 13 average GPU draw ms per frame in the last stats window (-1 unavailable),
     * 14 raw audio underruns (process total; 0 and 14 leave out those in a silence, sound_silence.h), 15 longest frame over 33 ms since this call last ran (0 if none),
     * 16 hangs (frames of 500 ms or more, the hang monitor), 17 the longest of them in ms (an open one as long as it has lasted),
     * 18-31 the sound (sound_stats.h; -1 unknown): 18 our target at the start in ms, 19 highest, 20 lowest, 21 now, 22-24 how
     * often it was raised in a window under 97.5% speed, up to 99%, 99% and more, 25 the device's delay in ms, typical, 26 its
     * highest, 27 AAudio performance mode, 28 burst in ms, 29 exclusive 1/0, 30 output (reports/SoundOut's codes, 0 unknown),
     * 31 how often the path or output changed.
     */
    external fun sessionStats(out: DoubleArray): Int

    /**
     * The freeze check's numbers since the last call (reports/FreezeCheck.sample reads them) into [out] (43 fit them all);
     * returns how many. 0 frames at normal speed, 1 frames at another speed, 2 new pictures, 3 frames in which the game read
     * a controller, 4 the player's presses, 5 state loads / resets / cheat changes, 6 PC samples (0: a core without
     * joey64_cpu_probe), 7 frames ending with a VI interrupt waiting while the CPU takes none, 8 audio frames, 9 PC samples
     * past the lines kept, 10 how many lines follow, then each 64-byte line's address and its samples.
     */
    external fun freezeProbe(out: LongArray): Int

    /** Which players' Rumble Pak motors are on: bit p for player p+1. */
    external fun rumble(): Int

    /** Blocks until the motors on ([rumble]'s bits) are no longer [wasMask], or [timeoutMs] passes; returns them. No switch-on is missed: one too short to be seen is held for a frame. */
    external fun waitRumble(wasMask: Int, timeoutMs: Int): Int

    /** HostEvents kinds (host_events.h): the host counts each; the app waits for a count instead of polling. */
    const val EVENT_SLANG = 0
    const val EVENT_UPNP = 1
    const val EVENT_ROOM_SERVER = 2
    const val EVENT_FRAME = 3
    /** How many of [kind] so far. */
    external fun hostEvent(kind: Int): Long
    /** Blocks (off the main thread) until [kind]'s count reaches [until], [timeoutMs] at most; the count then. */
    external fun waitHostEvent(kind: Int, until: Long, timeoutMs: Int): Long

    /**
     * The core's save state (its own data, before RetroArch's wrapping: StateFiles), taken between
     * frames, also while paused. Null if the game isn't running or it took over [timeoutMs].
     */
    external fun saveState(timeoutMs: Int): ByteArray?

    /**
     * The achievements' progress taken with this thread's last [saveState] (RetroArch's ACHV block),
     * once; null with no achievement set loaded.
     */
    external fun stateProgress(): ByteArray?

    /**
     * A Voice Recognition Unit game's word list taken with this thread's last [saveState] (Joey64's "VRU " block in the
     * state file), once; null when the game has sent none (every other game).
     */
    external fun stateVru(): ByteArray?

    /**
     * With automatic widescreen on, the shape of the picture on screen at this thread's last [saveState] (Joey64's
     * "WIDE" block in the state file: 1 a 4:3 picture, 2 a wide one), once; null with it off.
     */
    external fun stateWide(): ByteArray?

    /**
     * What the game had where cheats changed its memory, as the core keeps it, at this thread's last [saveState]
     * (Joey64's "CHTO" block in the state file), once; null when they changed nothing.
     */
    external fun stateCheats(): ByteArray?

    /**
     * The last frame the core drew, between frames (also while paused): 8 bytes of width and height
     * (little-endian u32), then top-down RGBA8 rows (Screenshots). Null if there's none yet.
     */
    external fun captureFrame(timeoutMs: Int): ByteArray?

    /** The console's reset button (pause menu, Reset), between frames, also while paused. */
    external fun resetGame(timeoutMs: Int): Boolean

    /**
     * Puts a state taken by [saveState] (or unwrapped from a RetroArch state) back, between frames,
     * with the achievements' progress saved with it ([achv]; null: they start over) and a VRU game's word list
     * ([vru]; null: the list stays as it is) and the picture's shape with automatic widescreen ([wide]; null: the core
     * works it out from the game) and what the game had where cheats changed its memory ([cheats]; null: not known, so
     * a cheat turned off leaves what the state holds).
     * Right after [start] it waits until the core can take it (about half a second of boot).
     * [atStart]: the state a start asked for. The host then runs it unseen and silent for a moment, at most about 0.7 s, so the
     * game's code is compiled, and loads it again; this returns after that second load. Not in Hardcore, a netplay room, a
     * 64DD or Transfer Pak game or on GLideN64.
     * [disk]: a 64DD state made with another disk in the drive: that disk's file goes in first ("": an empty drive), and
     * [diskWas], the one in it now, goes back when the state doesn't load. Null: the drive stays as it is.
     */
    external fun loadState(data: ByteArray, achv: ByteArray?, vru: ByteArray?, wide: ByteArray?, cheats: ByteArray?, disk: String?, diskWas: String?, atStart: Boolean, timeoutMs: Int): Boolean

    /** The 64DD's drive: [path] goes in ("": the disk only comes out), [now] is the file in it. False: no 64DD, or a change is under way. [diskStatus] tells how it went. */
    external fun changeDisk(now: String, path: String): Boolean
    /** 0: no change asked for, 1: under way, 2: done, 3: the drive stayed busy, 4: the disk couldn't be opened, 5: the old disk's save couldn't be read back. */
    external fun diskStatus(): Int
    /** The 4 characters of the disk in the drive ("----": none); null without a 64DD. */
    external fun diskId(): String?
    /** The same for the disk that was in the drive when the state [data] was made; null: not known. */
    external fun stateDiskId(data: ByteArray): String?
    /** The last [loadState] that failed never reached the core (paused before the first frame, another request in the way, out of time): the state itself may be fine. */
    external fun loadUnseen(): Boolean

    /** Fast-forward: no vsync, at setFastForwardSpeed's speed; its sound follows setAudio (muted by default). */
    external fun setFastForward(on: Boolean)

    /** Fast-forward's speed in percent of normal (100 to 400), or 0 for no limit; the thermal cap still applies. Any thread. */
    external fun setFastForwardSpeed(percent: Int)

    /** Slow motion (2026-11-08): percent of full speed (10-99), 0 = off. Its sound follows setAudio's
     *  fast-forward sound, slower and lower. Fast-forward wins while both are on. Any thread. */
    external fun setSlowMotion(percent: Int)

    /** Rewind recording: on, a moment every [every] frames, at most [maxMoments] kept. A change starts it over;
     *  applied on the emulation thread before its next frame. Any thread. */
    external fun setRewind(on: Boolean, every: Int, maxMoments: Int)

    /** The rewind hotkey held (goes back while held, the game goes on from there when let go). Any thread. */
    external fun setRewinding(held: Boolean)

    /** [moments that can still be gone back to, most kept, frames gone back since the press, 1 at the oldest]. */
    external fun rewindInfo(): IntArray

    /** A sound output came or went: a paused game's stream is reopened before the resume. Any thread. */
    external fun audioDevicesChanged()

    /** The built-in speaker's device ids (AudioDeviceInfo.id, 0 none): before loadGame and when a device comes or goes. Any thread. */
    external fun setSpeakers(a: Int, b: Int)

    /** Every sound output's id and kind (reports/SoundOut), for the report: before loadGame and when a device comes or goes. Any thread. */
    external fun setOutputs(ids: IntArray, kinds: IntArray)

    /** Settings › Audio: volume 0-200 (above 100 loud parts are held back), mute, mono, fast-forward sound (0 mute, 1 quieter, 2 full) apply at once;
     *  latency (0 auto, 1 low, 2 safe) when the audio stream opens, so call it before loadGame. Any thread. */
    external fun setAudio(volume: Int, mute: Boolean, mono: Boolean, ffSound: Int, keepPitch: Boolean, latency: Int)

    /** RETRO_DEVICE_ID_JOYPAD_* bitmask for N64 [port] 0..3 (Controls, `PlayerInput.buttons`). */
    external fun setButtons(port: Int, mask: Int)
    external fun setTrainButtons(mask: Int)

    /**
     * Controls extras' macro on [port]: step i holds RetroPad bits [masks] and the N64 stick ([sx], [sy], libretro
     * range, 0 = the player's own stick) for [frames] polls; [repeat] plays it again until [stopMacro]. Any thread.
     */
    external fun playMacro(port: Int, masks: IntArray, sx: IntArray, sy: IntArray, frames: IntArray, repeat: Boolean)

    /** Stops [port]'s macro: [now] at once, else a repeating one after its pass. */
    external fun stopMacro(port: Int, now: Boolean)

    /** Turbo (mockup 2026-11-08): [port]'s RetroPad bits in [mask] repeat while held, [perSecond] presses a second. Any thread. */
    external fun setTurbo(port: Int, mask: Int, perSecond: Int)

    /** The Turbo hotkey: every player's turbo off for this play, or on again. Any thread. */
    external fun setTurboOn(on: Boolean)

    /** Takes back [port]'s presses in [mask] (a closing lid's touch, LidTouch): a sub-frame tap isn't held for the game. Any thread. */
    external fun forgetTaps(port: Int, mask: Int)

    /** Debug ENV broadcast: "KEY=value,KEY2=" dev switches the game thread sets between frames (dev_env.h). Any thread. */
    external fun setDevEnv(kvs: String)

    /** Analog sticks in libretro range -32768..32767 for [port]. index 0 = left, 1 = right (C-buttons). */
    external fun setAnalog(port: Int, index: Int, x: Int, y: Int)

    /** Ports with a controller plugged in, a bit per port (player 1 always): at [loadGame], or between frames while a game runs. */
    external fun setPortsPresent(mask: Int)
}
