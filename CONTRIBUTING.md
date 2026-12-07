# Contributing to Joey64

Thanks for helping. Bug reports and ideas go in [GitHub issues](https://github.com/JoeysRetroHandhelds/joey64/issues). A report with a picture or a short video of the problem, the game, and your device gets looked at first. Settings › About › Share logs makes a zip you can attach.

## Translating Joey64

Every word Joey64 shows is in one file: [`app/src/main/res/values/strings.xml`](app/src/main/res/values/strings.xml). Joey64 doesn't translate anything itself. A new language comes in as a pull request.

### Adding a language

1. Make a folder named for your language next to `values`, using Android's names: `values-ru` (Russian), `values-zh-rCN` (Chinese, Simplified), `values-zh-rTW` (Chinese, Traditional), `values-pt-rBR` (Portuguese, Brazil), `values-ja` (Japanese).
2. Copy `values/strings.xml` into it and translate the text between the tags. Keep each `name="..."` as it is.
3. In the same folder, add `lang.xml`. Without it Joey64 stays in English on that language:

   ```xml
   <?xml version="1.0" encoding="utf-8"?>
   <resources>
       <bool name="lang_translated">true</bool>
   </resources>
   ```

4. Build and run the tests (see Building in the README): `./gradlew :app:testDebugUnitTest`. They check your file against the English one.
5. Open a pull request with the two files and a few screenshots.

Your language then appears in Android's own per-app language setting (Android 13 and newer: Settings › Apps › Joey64 › Language). Older Android versions follow the device's language.

### What to keep as it is

- **Values.** `%1$s`, `%2$d` and the like are filled in by the app: a game's name, a count, a size. Keep every one. You can move them within the sentence.
- **Apostrophes.** Write `\'`, not `'`. Quotes are `\"`.
- **Quoted strings.** Some strings are written in quotes, like `"%1$s  ›"` or `" · "`. Keep the quotes: without them Android turns two spaces into one and drops spaces at the ends.
- **Plurals.** Fill in every form your language has under `<plurals>`. Russian needs `one`, `few`, `many` and `other`, for example. A form you leave out falls back to `other`.
- **Untranslated names.** Button letters (A, B, L1, Start, Select), and the names of games, GPU drivers, shaders and other projects.
- **Partial translations.** A string you don't translate can be left out. Joey64 then shows the English one, so a partial translation still works.

### Long words

Some languages run much longer than English. Most rows and popups wrap or shrink to fit. Check the screens you changed on a real device or in the emulator, and say in the pull request if something gets cut off.

### When English changes

New features add English strings. A translation that is missing them still builds and shows English there. Later pull requests can fill in what's new: compare your file with `values/strings.xml`.

## Code

Joey64 is GPL-3.0-or-later. Code contributions are licensed the same way. For anything bigger than a fix, open an issue first so we can agree on the approach. Screens and settings follow a shared design, and new ones are drawn and agreed before they're built.
