# Building Joey64

Android Studio's JDK and the NDK (27.3); from the repo root:

```
./gradlew assembleDebug
```

The core is built separately from [JoeysRetroHandhelds/joey64-core](https://github.com/JoeysRetroHandhelds/joey64-core)
(a fork of [libretro/mupen64plus-libretro-nx](https://github.com/libretro/mupen64plus-libretro-nx)).
`devtools/bundle-core.sh` copies a core build into `app/src/main/jniLibs/arm64-v8a/` and records the core
commit it came from in `core-version.txt`. A build stops when the commit id inside the core isn't the one recorded there
(`-PanyCore` packs a test core all the same). Release builds: [releasing.md](releasing.md).

## Layout

```
app/src/main/java/com/joeysretro/joey64/   the app: game screen (MainActivity), launcher/, controls/, video/, ...
app/src/main/cpp/                          the libretro host: core loading, Vulkan/GLES video, audio, run loop
gamedb/                                    what each game needs (games.json; see gamedb/README.md)
server/                                    the opt-in reports server and the netplay rooms list (Cloudflare Workers)
devtools/                                  core bundling, driver checks, shader and data builders
branding/                                  the icon and wordmark
```
