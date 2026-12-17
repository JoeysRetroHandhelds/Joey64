# Crash analysis

Use a local SQLite snapshot of the reports database on a trusted machine. Keep that snapshot and the unstripped binaries outside Git. The tool opens the database read-only. It sends nothing and makes no deployment changes.

    python devtools/crash_reporting/triage.py reports.sqlite --symbols private-symbols --tools NDK_LLVM_BIN --compare 0.2.15 0.2.16
    python -m unittest discover -s devtools/crash_reporting
    python devtools/crash_reporting/verify_server.py path/to/updated/server/reports

Before discarding build outputs, run the following with the exact APK and matching local unstripped libraries. Pass all available modules in one command by repeating --pair. The output directory is keyed by the APK SHA256. The command checks ELF build IDs and debug information and rejects mismatched files.

    python devtools/crash_reporting/archive_symbols.py app.apk private-symbols --tools NDK_LLVM_BIN --pair lib/arm64-v8a/libjoey64_libretro_android.so path/to/unstripped/libretro.so

The symbols directory can contain multiple builds. Archive unstripped shared libraries or separate ELF debug files per release, including app host, emulator core and drivers where available. The Android NDK tools directory must contain llvm-readelf and llvm-addr2line. Omit both options for grouping alone. A library name in a player report is never used to open a file. The lookup uses ELF build IDs and relative PCs. Keep debug files private. Function names and source basenames in the output are intended for developers.

## Reading the output

- Native groups use the signal and up to three identified frames outside common Android runtime libraries. Legacy 16-character build ID prefixes are marked separately. A unique prefix in the local archive is provisional. An ambiguous prefix cannot supply a grouping key. Addresses from different builds stay separate.
- JVM groups use exception class and up to three method names. Missing evidence appears in the ungrouped count. The output omits original summaries, install IDs and player paths.
- An event joins a session only by the same install and session ID. When no play version is available the tool uses the event's recorded version or unknown. The version of the sender is never substituted. Older rows can contribute to crash counts even if a stack was lost.
- The denominator is reported sessions with the given play version. Only sessions explicitly ended as crash enter the numerator. Unknown exits, signals, hangs and ANRs are counted independently. This avoids double counting sessions plus crash events. Very short failures without sessions can appear in the signature list alone.
- A review alert requires at least 100 sessions in each version, three affected installs on the candidate and a candidate lower 95% Wilson bound above the baseline upper bound. These are initial screening thresholds. Repeat sessions from one install are correlated and reporting coverage may change. Inspect device mix, game mix and the actual traces before attributing a regression. The absence of an alert does not establish safety.

## Verification

On December 16, synthetic records were inserted into temporary copies of the 10bb3587 schema and the proposed 0017 schema. A native frame at relative PC fad78c with build ID 40ec514786258cc39a6e4b58185646cbc8f9f436 resolved to retro_run in libretro.c line 2242 using a local unstripped arm64 test build. The legacy summary and structured frame grouped together. The old event had unknown play version and the new event joined its play version. No player database or production service was used.
