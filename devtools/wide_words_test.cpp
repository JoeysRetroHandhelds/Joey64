// PC test for app/src/main/cpp/wide_words.h. Build and run: zig c++ -std=c++17 -O2 devtools/wide_words_test.cpp -o t && ./t
#include "../app/src/main/cpp/wide_words.h"
#include <chrono>
#include <cstdio>

static int fails = 0, checks = 0;
#define CHECK(e) do { ++checks; if (!(e)) { ++fails; printf("FAIL line %d: %s\n", __LINE__, #e); } } while (0)

int main() {
    // Rogue Squadron (USA): a float on its own, and the same two instructions in two places.
    const std::vector<WideWord> rogue = {{0x3A51C, 1, 2}, {0x1DE98, 1, 2}, {0x1DE9C, 1, 2}, {0x1E160, 1, 2}, {0x1E164, 1, 2}};
    auto s = wideSpans(rogue);
    CHECK(s.size() == 2);
    CHECK(s[0].first == 0x1DE98 && s[0].last == 0x1DE9C);
    CHECK(s[1].first == 0x1E160 && s[1].last == 0x1E164);
    // Doom 64: 0x48 bytes between two words of one group.
    s = wideSpans({{0x242DC, 1, 2}, {0x24284, 1, 2}, {0x24294, 1, 2}, {0x24680, 1, 2}, {0x24684, 1, 2}});
    CHECK(s.size() == 2 && s[0].first == 0x24284 && s[0].last == 0x242DC);
    CHECK(wideSpans({}).empty());
    CHECK(wideSpans({{0x59E48, 1, 2}}).empty());

    std::vector<uint32_t> ram(0x200000, 0x12345678);
    s = wideSpans(rogue);
    const uint32_t away[3] = {0x80001000, 0x8001DE94, 0x8001DEA0};
    CHECK(!wideBetween(ram.data(), ram.size(), s, away, 3));
    for (uint32_t pc : {0x8001DE98u, 0x8001DE9Cu, 0x8001E160u, 0x8001E164u}) {
        CHECK(wideBetween(ram.data(), ram.size(), s, &pc, 1));
        for (size_t at : {(size_t)0, (size_t)0x12347, ram.size() - 1}) {
            const uint32_t old = ram[at];
            ram[at] = pc;
            CHECK(wideBetween(ram.data(), ram.size(), s, away, 3));
            ram[at] = old;
        }
    }
    ram[5] = 0x0001DE9C; // not an address the CPU runs from
    ram[6] = 0x8001E15C; // just before the second pair
    ram[7] = 0x8001E168; // just after it
    for (uint32_t k = 1; k < 4; ++k) ram[8 + k] = 0x8001DE98 + k; // no place in code
    CHECK(!wideBetween(ram.data(), ram.size(), s, away, 3));
    CHECK(!wideBetween(ram.data(), ram.size(), {}, away, 3));
    // Perfect Dark: its code runs from 0x7F000000 on, at 0x220000 in memory.
    {
        const uint32_t base = 0x7F000000u - 0x220000u;
        const auto pd = wideSpans({{0x2D4D78, 1, 2}, {0x2D4D9C, 1, 2}, {0x37CCF4, 1, 2}, {0x37CD14, 1, 2}});
        CHECK(pd.size() == 2);
        for (uint32_t pc : {0x7F0B4D78u, 0x7F0B4D9Cu, 0x7F15CD00u}) {
            CHECK(wideBetween(ram.data(), ram.size(), pd, &pc, 1, base));
            CHECK(!wideBetween(ram.data(), ram.size(), pd, &pc, 1));
            ram[70] = pc;
            CHECK(wideBetween(ram.data(), ram.size(), pd, away, 3, base));
            ram[70] = 0x7F0B5000; // between the groups, in neither
            CHECK(!wideBetween(ram.data(), ram.size(), pd, away, 3, base));
        }
    }
    auto t = std::chrono::steady_clock::now();
    volatile int n = 0;
    for (int i = 0; i < 50; ++i) n = n + wideBetween(ram.data(), ram.size(), s, away, 3);
    printf("%.2f ms a look, 2 groups\n", std::chrono::duration<double, std::milli>(std::chrono::steady_clock::now() - t).count() / 50);
    // SaveWait: looks until the save goes. [step]: a frame of the game runs every so many looks (0: none).
    auto looks = [](int step, int clearAt, bool still, long long msALook) {
        SaveWait w;
        uint32_t frame = 100;
        for (int look = 1; look < 2000; ++look) {
            if (!w.hold(!clearAt || look < clearAt, still, frame, (look - 1) * msALook)) return look;
            if (step && look % step == 0) ++frame;
        }
        return 0;
    };
    CHECK(looks(1, 2, false, 16) == 2);   // the game is out of the group a frame later
    CHECK(looks(1, 0, false, 16) == 11);  // never out: 10 frames
    CHECK(looks(2, 0, false, 16) == 21);  // Rewind, a frame every other look: 10 frames still
    CHECK(looks(4, 5, false, 16) == 5);
    CHECK(looks(0, 0, true, 16) == 1);    // paused, Rewind at its oldest moment, no window: at once
    CHECK(looks(0, 0, false, 16) == 64);  // no frame for any other reason: a second
    CHECK(looks(4, 0, false, 40) == 26);  // slow frames: a second too
    CHECK(looks(1, 1, false, 16) == 1);   // not in a group: no wait
    { SaveWait timedOut; for (int i = 0; i < 9; ++i) CHECK(timedOut.hold(true, false, 7 + i, i)); }
    CHECK(looks(1, 0, false, 16) == 11);  // a request after one that timed out has its own 10
    printf("%d checks, %d failed\n", checks, fails);
    return fails != 0;
}
