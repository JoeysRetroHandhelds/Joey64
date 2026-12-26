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
    auto t = std::chrono::steady_clock::now();
    volatile int n = 0;
    for (int i = 0; i < 50; ++i) n = n + wideBetween(ram.data(), ram.size(), s, away, 3);
    printf("%.2f ms a look, 2 groups\n", std::chrono::duration<double, std::milli>(std::chrono::steady_clock::now() - t).count() / 50);
    printf("%d checks, %d failed\n", checks, fails);
    return fails != 0;
}
