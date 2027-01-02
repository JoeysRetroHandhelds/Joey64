<p align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="branding/joey64/out/joey64-wordmark-dark.svg">
    <img alt="Joey64" src="branding/joey64/out/joey64-wordmark.svg" width="60%">
  </picture>
</p>

<p align="center">
  <a href="https://joeysrh.link/discord"><img src="https://img.shields.io/badge/Discord-Join%20us-5865F2?style=for-the-badge&logo=discord&logoColor=white" alt="Join the Discord"></a>
  <a href="https://ko-fi.com/joeysretrohandhelds"><img src="https://img.shields.io/badge/Ko--fi-Support%20me-C73646?style=for-the-badge&logo=kofi&logoColor=white" alt="Support me on Ko-fi"></a>
  <a href="https://play.google.com/store/apps/details?id=com.joeysretro.joey64"><img src="https://img.shields.io/badge/Google%20Play-Get%20Joey64-01875F?style=for-the-badge&logo=googleplay&logoColor=white" alt="Get Joey64 on Google Play"></a>
  <a href="https://apps.obtainium.imranr.dev/redirect?r=obtainium://add/https://github.com/JoeysRetroHandhelds/joey64"><img src="https://img.shields.io/badge/Obtainium-Add%20Joey64-7C4DFF?style=for-the-badge&logo=android&logoColor=white" alt="Add to Obtainium"></a>
</p>

A Nintendo 64 emulator for Android handhelds, with its own N64 core
([joey64-core](https://github.com/JoeysRetroHandhelds/joey64-core), a fork of Mupen64Plus-Next) and an app made for
playing with a gamepad. Touch and TV remotes work too.

**AI disclosure:** I used AI throughout development of the app. I use Anthropic's Claude Code and OpenAI Codex to write code for the app and core and to run device tests. I decide what goes in, design the screens and play on real handhelds.

**[Get it on Google Play](https://play.google.com/store/apps/details?id=com.joeysretro.joey64)** or **[download the latest APK](https://github.com/JoeysRetroHandhelds/Joey64/releases/latest)** · Android 10 or newer on 64-bit ARM.

**[What's new in 0.4.0](https://github.com/JoeysRetroHandhelds/Joey64/releases/tag/v0.4.0)** · The second screen is on by default and covers 389 games, game saves can be shared with RetroArch, your own box art, disk changes in 64DD games, and many fixes.

| Automatic widescreen | Second screen |
|---|---|
| <img src="docs/pictures/0.3.0/widescreen-on-super-mario-64.jpg" alt="Super Mario 64 with automatic widescreen" width="100%"> | <img src="docs/pictures/0.3.0/second-screen-super-mario-64-play.jpg" alt="Super Mario 64, second screen while you play" width="100%"> |
| **Settings for each game** | **Pause menu** |
| <img src="docs/pictures/0.3.0/game-settings-video-widescreen.jpg" alt="Game settings, Video tab" width="100%"> | <img src="docs/pictures/0.3.0/pause-menu.jpg" alt="The pause menu over Super Mario 64" width="100%"> |

**[Video guide](https://youtu.be/C5irosIq14s)** · **[Every feature](docs/features.md)** · **[Game compatibility](https://joeysretrohandhelds.github.io/joey64-data/compat/)** · **[Second screen games](https://joeysretrohandhelds.github.io/joey64-data/second-screen/)**

## Features

- **Sets itself up.** Joey64 picks the renderer, GPU driver and tuning for your device, and the fixes a game needs. You can change all of it.
- **Library.** Box art, collections, search, ROM hacks and patches, and one tile for all copies of a game.
- **Picture.** Up to 9x resolution where the GPU allows it, texture packs, shaders, bezels, TV output and 60 fps codes.
- **Widescreen** (experimental, off by default). Shows more at the sides instead of stretching, in more than 240 games.
- **Second screen** (experimental, on by default). A live page for your game: maps, lives, scores. It also works below the game in portrait.
- **HDR and frame interpolation** (experimental, off by default).
- **Controls.** Up to 4 players, remapping for each game, touch controls, hotkeys, turbo, macros, and every pak, including the Transfer Pak.
- **Saves.** Save states with pictures, rewind, undo, automatic backups, and recovery if the app closes. Save sync with your own WebDAV server is experimental, so back up your saves first.
- **Works with RetroArch.** Uses its saves, save states, shader presets and overlays. M64Plus FZ saves and states can be imported.
- **Netplay.** Up to 4 players with a room code, on your Wi-Fi or online.
- **RetroAchievements,** in Casual (softcore) until Joey64 is approved for Hardcore.
- **Cheats, 64DD disks and the N64 microphone.** 64DD disks need [your own BIOS](docs/features.md#bios).
- **Languages.** English, Simplified Chinese and Traditional Chinese (translations by zjz1012).

## Google Play or GitHub

Both have the same features and built-in GPU drivers. Google Play updates by itself. The GitHub version updates in the app or with Obtainium, and can also use GPU drivers you add yourself.

## Devices

Joey64 runs on many Android devices. I test on handhelds from AYN, Retroid Pocket, Anbernic, MANGMI and KONKR.

<details>
<summary>The devices I test on</summary>

| Device | Chip / GPU |
|---|---|
| AYN Thor | Snapdragon 8 Gen 2, Adreno 740 |
| AYN Odin 2 Portal | Snapdragon 8 Gen 2, Adreno 740 |
| AYN Odin 3 | Snapdragon 8 Elite, Adreno 830 |
| AYN Odin 3 Portal | Snapdragon 8 Elite, Adreno 830 |
| Retroid Pocket Duo | Adreno 722 |
| Retroid Pocket Duo Lite | Adreno 610 |
| Retroid Pocket Flip | Unisoc T618, Mali-G52 |
| Retroid Pocket 5 | Snapdragon 865, Adreno 650 |
| MANGMI AIR X Pro | Snapdragon 865, Adreno 650 |
| Anbernic RG DDS | Qualcomm SG6275P, Adreno 22 |
| Anbernic RG477M | Dimensity 8300, Mali-G615 |
| Anbernic RG 476H | Unisoc T820, Mali-G57 |
| Anbernic RG 55G1 | Qualcomm SG4250P, Adreno 613 |
| Anbernic RG 47G1 | Qualcomm SG4250P, Adreno 613 |
| Anbernic RG353P | Rockchip RK3566, Mali-G52 |
| KONKR Pocket Block | MediaTek MT8786, Mali-G52 |

</details>

## Something wrong?

Open a [GitHub issue](https://github.com/JoeysRetroHandhelds/Joey64/issues) or tell me on [Discord](https://joeysrh.link/discord). A log helps a lot: Settings › General › About › Share logs.

## Starting games from a frontend

ES-DE, Daijisho, Beacon and others can start games in Joey64. Use the activity `com.joeysretro.joey64/.MainActivity`, the action `android.intent.action.VIEW` and a `content://` URI of the game. [All the details](docs/frontends.md).

## For developers

[How to build Joey64](docs/building.md) and where things are in this repo.

## Licence

Joey64 is GPL-3.0-or-later (`LICENSE`). The core is GPLv2+ and compiles in GNU lightning (LGPLv3+); the launcher's
AndroidX and Compose libraries are Apache-2.0, so the app as shipped is GPLv3. Third-party notices are in the app
(Settings › General › About › Licences) and under `app/src/main/cpp/third_party/`.

Built on mupen64plus and mupen64plus-next, parallel-RDP and parallel-RSP (with beebono's aarch64 recompiler), GLideN64, Mesa Turnip, libadrenotools,
librashader, rcheevos, miniupnpc and libnatpmp. Box art from ScreenScraper; cheat lists and Joey64's own covers
from [joey64-data](https://github.com/JoeysRetroHandhelds/joey64-data).
