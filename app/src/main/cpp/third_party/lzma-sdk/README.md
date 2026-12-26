# LZMA SDK 26.06 (7z reader)

7-Zip's C sources needed to read `.7z` archives (no encryption, no compressor), for the library scan's native 7z
reader (`../../sevenz_jni.c`, Kotlin `launcher/library/NativeSevenZ.kt`). Public domain; every file says so in its
header. LICENSE.txt is 7-Zip's overall licence text (other parts of 7-Zip, not used here, are LGPL).

- Source: https://github.com/ip7z/7zip, tag `26.06`, commit `d3296e3`, without `7zFile.c` / `7zFile.h`:
  the archive is read through a file descriptor instead.
- Built as `libjoey64sevenz.so` (CMakeLists.txt), with `Z7_PPMD_SUPPORT`.
