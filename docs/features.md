# Everything in Joey64

The short version is in the [README](../README.md).

## What's special

- **It sets itself up for your device.** Joey64 looks at the GPU and its driver and picks the renderer
  (parallel-RDP on Vulkan, or GLideN64), the driver (Joey64 bundles three Vulkan drivers, two Turnip builds for Adreno
  and one for Mali, and uses the one that measured fastest on that GPU, or the system driver where that is best) and the
  tuning that measured best on that kind of chip. On a GPU I haven't tested, a driver that won't start a game
  is set aside and the next one is tried by itself, and Auto keeps looking for a faster one while you play.
  There is nothing to configure before the first game, and every choice can still be changed.
- **Fixes for each game, built in.** A game that needs a setting, a cheat-style patch or a different renderer
  gets it automatically, matched by its ROM, with the reason written down in `gamedb/games.json`. That includes
  ROM hacks, prototypes, homebrew and 64DD disk dumps that don't run as dumped.
- **Lower lag.** Each frame is shown about one frame (~16 ms) sooner than mupen64plus normally does. Audio
  uses an exclusive low-latency stream where the device allows it, and the audio buffer grows only when a device
  needs it. Frame pacing's Auto picks by the screen: on 100 Hz and faster screens "Steady, less lag", where each frame is
  timed to the screen, so motion is even without building up lag; on slower screens "Lowest lag", with each frame timed to the screen's refresh while the game keeps up. On screens up to 2% off 60 Hz (a 61 Hz panel), the game and its sound follow the screen's rate, as RetroArch does. Run-ahead (1-4 frames, off
  unless you turn it on) takes off more, and its second method, Preemptive frames, costs less while you aren't changing buttons.
- **Faster parallel-RDP.** Joey64 skips refreshes that would show the same picture again, and uses a "smart
  sync" that waits for the GPU only when the game reads back what it drew. Games that need exact framebuffer
  reads (Pokémon Snap's photos, Resident Evil 2) keep them without paying for full synchronous mode everywhere.
  On Adreno, the GPU clock is kept up while frames run long, and left to the phone in light games, which saves power.
  With parallel-RDP, most of the RSP's graphics work runs as native ARM code (arMLEt, by beebono), the RSP's
  recompiler does the rest of the chip's vector maths in ARM64 code of its own, and upscaled
  pictures are read back without drawing each frame a second time at the N64's own resolution. Full-width screen
  and depth clears are written in one go instead of drawn. Joey64 prepares common shaders when you import your library. On devices
  with only small CPU cores, the Preparing graphics window also lets you wait or skip ahead before play.
  You may still see a hitch the first time a game uses a new effect. On Mali and Adreno 610-640 GPUs, game memory copies that don't touch what the GPU
  drew no longer wait for it.
- **Netplay built for handhelds.** Host a room on your own device and share an 8-character room code. Rooms on
  the same Wi-Fi show up by themselves, and public rooms are listed worldwide. The router's port is opened for
  you (NAT-PMP or UPnP). When every device in the room is fast enough, the room uses rollback: your inputs show
  after one frame and the game corrects itself when a late input arrives; otherwise input delay adjusts to the
  connection while you play. No relay server sits in the middle. It supports up to 4 players, and checks that
  everyone has the same ROM and the same Joey64 version. The host can remove a player. Cheats and widescreen and 60 fps codes are off in a room, for everyone.
- **Works with RetroArch.** Joey64 reads and writes RetroArch's Mupen64Plus-Next saves and save states as they
  are, imports a RetroArch setup on first run, and uses your RetroArch shader presets (.slangp, through
  librashader) and overlay packs straight from their folders. Saves and states from M64Plus FZ can be imported
  too, from either of its game data folder layouts. Pick RetroArch's save folder in Settings › Saves and both apps use the same
  in-game saves; save states stay separate.
- **Transfer Pak for every player.** Each player can have their own Game Boy game and save (Pokémon Stadium 1
  and 2), read from your Game Boy folders, including RetroArch's Gambatte or mGBA saves. A player with no
  controller can still get a Transfer Pak, so one player can trade between two Game Boy games. Joey64 keeps its
  copy of each Game Boy save in `saves/transferpak/` under the Game Boy game's own name, as RetroArch names it.
- **64DD.** Disk games run with your own IPL BIOS, alone or with their cartridge (F-Zero X Expansion Kit,
  Dezaemon DD), with disk saves. Games with more than one disk have Change disk in the in-game menu.
- **Talk to Pikachu.** Hey You, Pikachu! hears you through your device's microphone: hold Z and speak. The
  first time you play it, Joey64 downloads a 41 MB English speech model; after that it works offline, and what
  you say never leaves your device. Densha de Go! 64 and Pikachu Genki de Chuu get a 50 MB Japanese model the
  same way.
- **Your progress is kept safe.** A recovery state is taken every few minutes and whenever the app goes to the
  background. If the app is ever closed or crashes mid-game, the library offers to carry on from there. On a
  crash, the game's own save is written to disk before the app closes. Saves are backed up automatically, and
  your saves, states and settings can live in any folder you pick, for example one you sync.
- **One app for every screen.** Layouts adapt to 16:9, 4:3, portrait and small second screens (the AYN Thor's
  bottom screen). Android TV is supported, with a TV-safe layout, remote-friendly controls and a keyboard made for controllers and remotes.

## Features

### Library
- Box-art grid of your ROM folders: .z64, .n64, .v64, plain or in .zip or .7z, plus 64DD .ndd and .d64 disks.
  The library notices new games by itself, or only when you ask.
- Box art from ScreenScraper, matched by the ROM's MD5. Covers ScreenScraper doesn't have come from Joey64's own
  set. You can pick your own picture, hide a cover, or use a folder with your own box art, such as the covers ES-DE made.
- One tile per game: regional copies, revisions and betas fold together (USA, Europe, Japan and others), and
  the game's options pick which version plays. A short grey line tells apart copies that share a name.
  When you're signed in to RetroAchievements, Joey64 prefers a copy with achievements and marks it in gold under Versions.
- ROM patches (.bps, .ips, .xdelta) in your ROM folders show up as games of their own.
- Mark a game as Finished, and give a game your own name.
- Search, Favourites, your own collections, and filters (4 players, hacks and translations, never played, has
  achievements, has a widescreen or 60 fps code). Sort by name, recently played, most played or recently added. Hide games you don't want to
  see.
- Cover size, names under covers, short or full names, and tidy names ("The Legend of Zelda", not "Legend of
  Zelda, The").
- Per-game Saves page (back up, restore or delete the game's save, play from any state), with the game's
  screenshots on a tab of their own (view, share, delete).
- Continue where you quit, or pick where to start from a list of auto save states and slots with their
  pictures, also for games started from another launcher (ES-DE, Cocoon, Daijisho and the like). Continue from
  picks whether Play goes on from the auto save state or from the newest state you saved yourself.

### BIOS
Cartridge games need no BIOS. 64DD disks need the 64DD's IPL BIOS, which you dump yourself:
- **Japan v1.2** (MD5 `8d3d9f294b6e174bc7b1d2fd1c727530`) starts every retail disk. This is the one to have.
- Optional: the USA prototype (`37c36e4286d36892a9fc70eafe4104be`) and the development IPL (`aad37b1492886b892f1821f37fd3ae34`), used only for disks made for them.

Pick the folder in Settings › Library › 64DD BIOS. Any file name works, plain or in a .zip or .7z. Joey64 finds the file by its MD5 and keeps a copy in the data folder's `bios/`. An IPL dump in one of your ROM folders is found by the library scan and added the same way.

### Video
- Renderers: parallel-RDP (Vulkan, accurate) and GLideN64 (OpenGL ES), chosen per device and per game, or by
  hand.
- GPU driver: Auto, any of the bundled drivers, or a Vulkan driver you add yourself, on Adreno or Mali (a driver
  .zip with its meta.json, as other emulators use; not in the Google Play build).
  The driver previously listed as ARMSX2 is now **Joey64 Turnip**. I started with [bmdhacks' ARMSX2 Turnip](https://github.com/bmdhacks/armsx2-turnip) and adapted it so parallel-RDP can read the emulated N64's memory directly on supported Adreno devices. Your driver selection carries over.
- Resolution: native by default, or 1.5x to 9x where the GPU allows it. Steps your device can't draw are greyed out. On devices where the higher
  sizes run slow, the setting says so.
  On the Odin 3 and Odin 3 Portal, heavier games can still slow down at 8x.
- Texture packs (on parallel-RDP): GLideN64 .hts and .htc packs and PNG packs, from a folder or a pack file, also
  inside a .zip or .7z. Joey64 copies each one into its own storage once (converting PNG and .htc packs in the
  background) and matches it to its game, including packs made with GLideN64's strong checksum and packs dumped with Rice Video. They work on GPUs
  without 8-bit storage too (Adreno 650, Adreno 613). You can change the pack, or turn it on and off, while you play.
- Picture shape: Auto, 4:3, 16:9, stretch, integer scaling (Fit, Fill or Smart).
- Automatic widescreen (experimental, off by default) in more than 240 games, and in 15 Smash Remix builds: shows more at the sides instead of stretching the picture.
  The HUD (lives, timers, maps) stays centered, where it sits in 4:3. In eight US games you can move it to the sides of the screen with HUD position: Super Mario 64, Mario Kart 64, Ocarina of Time, GoldenEye, Banjo-Kazooie, Diddy Kong Racing, AeroGauge and Super Smash Bros. More games are a goal for later versions.
  Games with their own 16:9 mode get the 16:9 picture for it. Widescreen codes for other games are in Cheats.
- Frame interpolation (experimental, off by default): extra pictures between the game's own for smoother motion at 60 or 120, with Joey64's own or Lossless Scaling and your own Lossless.dll.
- HDR (experimental, off by default) on screens that support it, with a short calibration and a button or hotkey to turn it on and off while you play.
- Companion screen (experimental, on by default): on a handheld with two screens, the second screen shows a page for the game you're playing, such as a map, your lives or the score. It covers 389 games, including European and Japanese versions, and follows the level, track or match you're in. It can cover another app on that screen; turn it off under Settings › Video › Screens. [See the games with pictures](https://joeysretrohandhelds.github.io/joey64-data/second-screen/). If something on a page is wrong, please tell me on Discord or in a GitHub issue.
- Companion screen in portrait (experimental, off by default): hold your phone or tablet upright, and the page sits below the game. The touch buttons appear on top of it, and you don't need a controller.
- TV output: the game fills the TV, with the library and pause menu on it too, or the TV mirrors the device. Swap screens puts the game on the other screen of a handheld with two screens.
- 60 fps: switch it on and each game that has a code for it gets one, or pick a game's version yourself.
- Crop, or zoom the whole picture bigger or smaller, and trim the game's own black border (one border for the whole play, for the games I have measured).
- Look: Auto (the N64's filters at native, sharp when upscaled), the N64's filters (VI anti-aliasing, dither
  filter, bilinear) or sharp presets, deinterlacing,
  supersampling.
- Colour (brightness, contrast, saturation, gamma), sharpening (AMD CAS, FSR 1 or SGSR 1), colour-blind help, black
  frame insertion on 120 Hz screens.
- Shaders: sharp pixels, smooth, CRT light and heavy, LCD grid, NTSC composite, up to 4 stacked, each adjustable,
  your own saved presets, and RetroArch .slangp presets. RetroArch's shader pack can be downloaded from inside Joey64.
- Sides of the picture: a blurred copy of the game, a Joey64 frame, your own image, or a RetroArch overlay pack
  (bezels), matched to each game by name. An overlay image can also go over everything.
- Previews in the settings, and a side panel in game that changes the picture live.

### Controls
- Up to 4 players, each with any controller, the built-in controls or touch controls. Common controllers are
  mapped to the N64 layout automatically. On handhelds with an Xbox/Nintendo layout switch (AYN Odin, Retroid
  Pocket, Anbernic RG477M), each N64 button stays on the same physical button either way. Handhelds without
  sticks get the stick on the D-pad and a hold button for the C buttons.
- Remap every button, per player and per game; one N64 button can take up to four controls. Profiles to save
  and load a mapping.
- Put the C buttons on either stick or map them individually. If you choose the left stick, you can move the N64 stick to the right.
- A controller that connects for the first time asks which player it is (once, every time, or never).
- Stick feel: range, response curve, octagon gate like a real N64 stick, invert, swap, dead zone and
  anti-dead zone, trigger threshold, with a live preview. Analog-only triggers also work as L2 / R2 for hotkeys and menus.
- Analog triggers can work as the stick, for throttle and brake in racing games. Densha de Go! 64 can use train controls on your sticks.
- One controller as two N64 controllers, for two-stick aiming in GoldenEye 007 and Perfect Dark.
- Tap to hold, turbo (5-20 presses a second) and button macros.
- Paks per player: Controller Pak, Rumble Pak (with strength, on the controller or the device), Transfer Pak,
  chosen automatically for each game (games that only use the Controller Pak never get a Rumble Pak), and
  changed from the game's options or the pause menu. The Bio Sensor (Tetris 64) and the N64 Mouse (Mario
  Artist Paint Studio) are plugged in by themselves for the games that use them.
- Touch controls with a D-pad and a layout editor (move, resize, add another D-pad, macro buttons
  and a button for any hotkey action). They hide when a controller is used and come back on a touch.
- Hotkeys (a hotkey button plus another button, or any button on its own): save and load state, change slot,
  fast-forward, rewind, slow motion, screenshot, volume, mute, resolution, pause, frame advance, reset, turbo, HDR,
  shaders, texture pack on or off, performance overlay, achievements, the GameShark button, undo load or save state, quit.
- A controller that disconnects pauses the game until it comes back (or another player takes over).

### Playing
- Save states use RetroArch's format. You get 10 slots with pictures by default, an auto save state when you quit and up to 10 older auto saves. You can undo the last load or save, give a state a name, and pin it so it's never saved over.
- **Incremental save states.** Turn on **Settings › Saves › Save states › Increment save state automatically** to make the save state hotkey create a new numbered slot each time, even past slot 10. Set **Save states to keep** to 0 to keep them all. With a limit, Joey64 deletes the oldest numbered state when a new save takes you past that limit.
- Rewind (up to 5 minutes back), fast-forward (125-400% or no limit, toggle, hold or by trigger pressure), slow motion, frame
  advance.
- Cheats: GameShark lists downloaded for each game, with notes, and a GameShark button for codes that need one.
- RetroAchievements: sign in, unlock pop-ups and sounds, progress, subsets as tabs, and a page for each achievement with its comments. Games marked
  Offline ready start with their achievements without a connection. Unlocks made offline are sent later, or through RAOfflineProxy. Unlocks count as Casual (softcore) until RetroAchievements approves Joey64 for Hardcore.
  To hide the startup warning, turn off **Settings › RetroAchievements › Notifications and sound › Unknown emulator warning**.
- Emulation settings per game: CPU overclock, CPU core, Expansion Pak, save type, limit fast-forward when hot, run-ahead, frame skip
  (when behind or every other frame, for devices that can't quite keep up).
- Audio settings: volume up to 200%, latency, mono, fast-forward sound (with Keep pitch), playing alongside music from other apps.
- On-screen stats: frame rate, speed, a frame-time graph, CPU, GPU, battery, temperature, RAM, driver and
  renderer, and whether HDR, frame interpolation or black frame insertion is on, in a corner or down the side of the picture. Simple shows FPS, VPS and speed. You can choose an extra small font and a dimmed or AMOLED black background.
- Turn pop-ups for states, screenshots and hotkeys on or off individually.

### Settings and data
- Global or one game: Video, Emulation, Audio and Controls settings are set for every game (Global), then
  changed for a single game, which keeps only what you changed. Game settings shows and resets what a game has of its own, and copies it to another game.
- Search with Y: type a few letters and jump straight to the row, in Settings, a game's settings and Controls.
- Languages: English, Simplified Chinese and Traditional Chinese (translations by zjz1012), in Settings ›
  General › Language or Android's per-app language setting.
- Data folder: saves, states, screenshots, the cheats you turned on, save backups, BIOS files, box art, texture
  packs, the GPU drivers you added and a copy of your settings, in Joey64's own storage or any folder you pick,
  moved over for you. A new install that picks the same folder brings your settings, library lists and covers back.
- Save format: keep in-game saves the way RetroArch does (.srm), or the way RMG and simple64 do, so another emulator can open them.
- Save backups on every start or daily, and a full Joey64 backup (everything, saves only or settings only) to a
  .zip you can restore.
- Save sync (experimental, off until you sign in): keeps saves and save states the same on all your devices through your own WebDAV server. I've only tried it with a test server so far, so back up your saves first.
- First run: ROM folder, where saves go, import from RetroArch or M64Plus FZ, RetroAchievements sign-in.
- Updates: the app checks this repo's releases and installs a new version when you say so (the Google Play build
  updates through Play).
- Optional, off unless you turn it on: anonymous reports (sessions per GPU and driver, the device's board and hardware names, crashes, missing covers),
  shown under a Report ID you can copy to ask for your reports to be deleted, and an occasional request to send a save state for a game I'm working on. Settings › General › About › Share logs
  makes a zip of recent session logs to send with a bug report.
