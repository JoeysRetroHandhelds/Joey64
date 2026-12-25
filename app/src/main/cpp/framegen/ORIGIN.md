# Joey64 private frame generation pilot

Modified December 21, 2026 from [DroidDeck 31a17fa3](https://github.com/Droid-Deck/DroidDeck/tree/31a17fa3f07c7de8b734057510c8ec7f7203968d/app/src/main/cpp/framegen/lsfg) under GPLv3 with individual notices retained. Thanks to Camille LaVey and the Eden Emulator Project, PancakeTAS, Max (@maxjivi05), WinNative, Bannerlator and DroidDeck contributors.

Joey64 replaces the file mapping and all persistent module caches with a bounded in-memory reader. It omits the NPU bridge and reader diagnostics. The player's software and shaders are outside this source tree.

DXVK DXBC 2.6.2 is the unmodified source subset from the same DroidDeck revision under cpp/thirdparty/dxbc. See [zlib terms and credits](dxbc/LICENSE.md) and the Khronos notices in dxbc/include/spirv/thirdparty.
