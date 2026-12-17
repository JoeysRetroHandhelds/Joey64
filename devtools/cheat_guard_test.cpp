// Checks app/src/main/cpp/cheat_guard.h. Runs on a PC:
//   g++ -std=c++17 -O1 -I app/src/main/cpp devtools/cheat_guard_test.cpp -o cheat_guard_test && ./cheat_guard_test
#include "cheat_guard.h"
#include <cstdio>
#include <cstring>

static int fails = 0, checks = 0;
static void check(bool ok, const char* name) {
    ++checks;
    if (ok) std::printf("ok   %s\n", name);
    else { ++fails; std::printf("FAIL %s\n", name); }
}
// Stores N64 bytes the way the core does on a little-endian host.
static void put8(uint8_t* ram, uint32_t a, uint8_t v) { ram[a ^ 3] = v; }
static void put16(uint8_t* ram, uint32_t a, uint16_t v) { put8(ram, a, v >> 8); put8(ram, a + 1, v & 0xFF); }

int main() {
    static uint8_t ram[0x100000];
    using namespace cheatguard;
    // Asteroids Hyper 64 (USA): 80081FD3 0001 + 80082003 0001, originals 02.
    const std::string cheat = "80081FD3 0001,80082003 0001";
    auto g = parse("80081FD3=02,80082003=02,80081FD0=0000", cheat);
    check(g.size() == 3, "parse three words");
    check(g[0].written && g[0].cheatVal == 1 && g[0].size == 1, "written byte knows the cheat's value");
    check(!g[2].written && g[2].size == 2, "context halfword is not written by the cheat");
    check(!check(g, ram, sizeof ram), "zero RAM (code not loaded yet) fails");
    put8(ram, 0x081FD3, 2); put8(ram, 0x082003, 2);
    check(check(g, ram, sizeof ram), "originals pass");
    put8(ram, 0x081FD3, 1);
    check(check(g, ram, sizeof ram), "the cheat's own value passes at a written address");
    put16(ram, 0x081FD0, 0x1234);
    const Word* bad = nullptr; uint32_t seen = 0;
    check(!check(g, ram, sizeof ram, &bad, &seen) && bad == &g[2] && seen == 0x1234, "context change fails and names the word");
    put16(ram, 0x081FD0, 0);
    put8(ram, 0x082003, 7);
    check(!check(g, ram, sizeof ram), "a third value at a written address fails (another build)");
    // Halfword reads.
    put16(ram, 0x000400, 0xBEEF);
    uint32_t v; read(ram, sizeof ram, 0x400, 2, v);
    check(v == 0xBEEF, "halfword read at an aligned address");
    read(ram, sizeof ram, 0x402, 2, v); check(v == 0, "next halfword untouched");
    auto h = parse("81000400=BEEF", "81000400 0001");
    check(h.size() == 1 && check(h, ram, sizeof ram), "81 halfword guard passes");
    // Malformed guards give no guard.
    check(parse("", cheat).empty(), "empty guard");
    check(parse("80081FD3=2", cheat).empty(), "odd digit count");
    check(parse("80081FD3", cheat).empty(), "missing value");
    check(parse("81000401=0000", cheat).empty(), "odd halfword address");
    check(parse("80ZZ=00", cheat).empty(), "non-hex address");
    // Out of range reads fail.
    auto far = parse("807FFFFF=00", cheat);
    check(!check(far, ram, sizeof ram), "address past the RAM fails");
    std::printf("%d of %d checks passed\n", checks - fails, checks);
    return fails ? 1 : 0;
}
