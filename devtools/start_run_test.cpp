// zig c++ -std=c++17 -I app/src/main/cpp devtools/start_run_test.cpp -o start_run_test
#include "start_run.h"
#undef NDEBUG
#include <cassert>
#include <cstdio>

using End = StartRun::End;

int main() {
    // Warm from the first frame: ten frames and done.
    StartRun fast(1000.0 / 60, StartRun::kMs);
    for (int i = 1; i < StartRun::kInTime; ++i) assert(fast.frame(4) == End::None);
    assert(fast.frame(4) == End::InTime && fast.frames() == 10 && fast.total() == 40);
    // A long frame starts the count again.
    StartRun mixed(1000.0 / 60, StartRun::kMs);
    for (int i = 0; i < 9; ++i) assert(mixed.frame(5) == End::None);
    assert(mixed.frame(120) == End::None);
    for (int i = 0; i < 9; ++i) assert(mixed.frame(5) == End::None);
    assert(mixed.frame(5) == End::InTime && mixed.slowest() == 120);
    // A game that never gets there stops at the time, or at the frames.
    StartRun slow(1000.0 / 60, StartRun::kMs);
    int n = 0;
    End e;
    while ((e = slow.frame(30)) == End::None) ++n;
    assert(e == End::Time && slow.total() >= 700 && slow.total() < 730);
    StartRun uneven(1000.0 / 60, StartRun::kMs);
    n = 1;
    while ((e = uneven.frame(n % 9 ? 5 : 20)) == End::None) ++n;
    assert(e == End::Frames && uneven.frames() == StartRun::kFrames);
    // Longer than that is a test's: that long, fast frames or not.
    StartRun longer(1000.0 / 60, 2000);
    while ((e = longer.frame(5)) == End::None) {}
    assert(e == End::Time && longer.frames() == 400);
    // A PAL game's frame is 20 ms: 18 ms is in time there and not in a 60 Hz one.
    StartRun pal(1000.0 / 50, StartRun::kMs), ntsc(1000.0 / 60, StartRun::kMs);
    for (int i = 0; i < 9; ++i) { assert(pal.frame(18) == End::None); assert(ntsc.frame(18) == End::None); }
    assert(pal.frame(18) == End::InTime && ntsc.frame(18) == End::None);
    puts("start_run_test: ok");
}
