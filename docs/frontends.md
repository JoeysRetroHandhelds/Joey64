# Starting games from a frontend

Frontends (ES-DE, Daijisho, Beacon and the like) start a game with an explicit intent:

| | |
|---|---|
| Package | `com.joeysretro.joey64` |
| Activity | `com.joeysretro.joey64.MainActivity` (`com.joeysretro.joey64/.MainActivity`) |
| Action | `android.intent.action.VIEW` |
| Data | a `content://` URI of the game file, with `FLAG_GRANT_READ_URI_PERMISSION` |
| Files | .z64, .n64, .v64, plain or in a .zip or .7z (the first N64 ROM inside is played); 64DD .ndd and .d64 disks |
| Extras | none: Joey64 ignores extras from other apps |

- **Use a content URI, not a file path.** Joey64 doesn't ask for storage access, so it reads the game only through
  the URI the frontend grants it (`file://` paths can't be opened). In ES-DE that's `%DATA%=%ROMPROVIDER%`; in
  Daijisho the file's URI.
- **Saves and settings follow the file name.** The save, save states, screenshots and the game's own settings are
  named after the file's name as the frontend shows it, as RetroArch names them, so a game started from a
  frontend shares them with the same file played from Joey64's library (and with RetroArch's Mupen64Plus-Next
  saves copied in).
- **Everything automatic still applies:** the renderer, driver and per-game fixes are picked from the ROM itself,
  and Settings (Video, Controls, Audio, the game's own settings) are the ones set in Joey64.
- **Continue on Play applies.** Settings › Saves › Continue on Play works as it does in the library: Ask shows Pick
  where to start before the game starts (B goes back to the frontend), Always loads the auto save state, Never starts
  fresh. The states are the ones saved under the file's name, so they're shared with the same file in the library.
- **Play time counts.** A game in Joey64's library that a frontend starts gets its play time and goes to the top of
  Recently played.
- **Quitting goes back to the frontend.** Controls › Hotkeys' Quit game can instead close Joey64
  altogether (Quit to: Exit Joey64).
- **64DD:** a disk starts on its own with your IPL BIOS (set it up once in Joey64: Settings › Library › 64DD BIOS).
  Disks that need a cartridge too (F-Zero X Expansion Kit, Dezaemon DD) start from Joey64's library, which pairs
  them with the cartridge.

From adb, for a quick check:

```
adb shell am start -a android.intent.action.VIEW -n com.joeysretro.joey64/.MainActivity -d "content://<provider>/<path to the game>" --grant-read-uri-permission
```
