// PC test of gpu_boost_rule.h: what starts the GPU clock boost and how long a hold is.
// zig c++ -std=c++17 -O2 -o gpu_boost_rule_test devtools/gpu_boost_rule_test.cpp && ./gpu_boost_rule_test
#include "../app/src/main/cpp/gpu_boost_rule.h"
#include <cstdio>

using R = GpuBoostRule;
static int failed = 0;
static void check(bool ok, const char* what) { printf("%s %s\n", ok ? "ok  " : "FAIL", what); failed += !ok; }
static constexpr int64_t ms(int64_t v) { return (1000000 + v) * R::kMs; } // a clock that started long ago
static int64_t len(int64_t ns) { return ns / R::kMs; }

int main() {
    { // 1: a driver without the GPU's time (heavyAt stays 0)
        R r;
        check(!R::lateCounts(ms(100), 0), "no GPU time: a late picture starts nothing");
        bool grew = false;
        int64_t t = 0;
        for (int i = 0; i < 20; ++i) { const int64_t h = r.start(ms(t), ms(t - 9), R::InPresent); grew |= h != R::kHoldMin; t += len(h); r.end(ms(t), 0); t += 100; }
        check(!grew, "no GPU time: 20 waits in a row, no hold gets longer");
    }
    { // 2: only a heavy frame while the hold ran makes the next one longer
        R r;
        r.start(ms(0), ms(-9), R::InPresent); r.end(ms(500), ms(-20));
        check(len(r.start(ms(700), ms(691), R::InPresent)) == 500, "a light hold, a heavy frame before it: the next is 500 ms");
        r.end(ms(1200), 0); // the heavy frame comes at 1300, with the clock let go
        check(len(r.start(ms(1400), ms(1391), R::InPresent)) == 500, "a light hold, a heavy frame after it: the next is 500 ms");
        r.end(ms(1900), ms(1450));
        check(len(r.start(ms(2100), ms(2091), R::InPresent)) == 1000, "a heavy frame in the hold: the next is 1 s");
        r.end(ms(3100), ms(1450));
        check(len(r.start(ms(3300), ms(3291), R::InPresent)) == 500, "that frame counts once: a light 1 s hold, then 500 ms");
    }
    { // 3: both kinds of start go through the same gate
        R r;
        check(r.frameOk(ms(20), ms(11)), "a frame of 9 ms may start one");
        r.start(ms(20), ms(11), R::LatePicture); r.end(ms(30), 0);
        check(!r.frameOk(ms(40), ms(11)), "the same frame doesn't start a second one, whatever the first was for");
        check(r.frameOk(ms(40), ms(35)), "the next frame may");
        check(!r.frameOk(ms(136), ms(35)), "a frame open for 101 ms doesn't start one");
        check(!r.frameOk(ms(5), 0), "nothing before the first frame");
    }
    { // late pictures
        R r;
        check(R::lateCounts(ms(150), ms(0)) && !R::lateCounts(ms(151), ms(0)), "a late picture counts for 150 ms after a heavy frame");
        r.start(ms(0), ms(-9), R::InFrame); r.end(ms(500), ms(100));
        check(len(r.start(ms(600), ms(599), R::LatePicture)) == 500, "a late picture never gets a longer hold");
    }
    { // waits in present: three holds on trust, then only after a heavy frame
        R r;
        int64_t t = 0;
        int n = 0;
        for (int i = 0; i < 10; ++i, t += 700) if (r.presentCounts(0)) { ++n; r.start(ms(t), ms(t - 9), R::InPresent); r.end(ms(t + 500), 0); }
        check(n == 3, "waits in present with no heavy frame: three holds, then none");
        check(r.presentCounts(ms(t)), "a heavy frame: they count again");
        for (int i = 0; i < 10; ++i, t += 700) if (r.presentCounts(ms(7000))) { ++n; r.start(ms(t), ms(t - 9), R::InPresent); r.end(ms(t + 500), ms(7000)); }
        check(n == 7, "one hold with it in and three without, then none again");
        n = 0;
        for (int i = 0; i < 10; ++i, t += 700) if (r.presentCounts(ms(t - 300))) { ++n; r.start(ms(t), ms(t - 9), R::InPresent); r.end(ms(t + 500), ms(t + 40)); }
        check(n == 10, "a heavy frame in every hold: every one starts");
        R w;
        for (int i = 0; i < 10; ++i) { w.start(ms(i * 700), ms(i * 700 - 9), R::InFrame); w.end(ms(i * 700 + 500), 0); }
        check(w.presentCounts(0), "holds for waits inside the frame don't use them up");
    }
    { // the doubling's end and its way back
        R r;
        int64_t t = 0, h = 0;
        for (int i = 0; i < 8; ++i) { h = r.start(ms(t), ms(t - 9), R::InFrame); r.end(ms(t) + h, ms(t) + h / 2); t += len(h) + 100; }
        check(len(h) == 8000, "useful waits in a row: 8 s at most");
        check(len(r.start(ms(t + 2000), ms(t + 1991), R::InFrame)) == 8000, "within 5 s: as long as the last");
        r.end(ms(t + 10000), ms(t + 5000));
        check(len(r.start(ms(t + 15000), ms(t + 14991), R::InFrame)) == 500, "after 5 s: 500 ms again");
        R flat; flat.holdMax = R::kHoldMin;
        flat.start(ms(0), ms(-9), R::InFrame); flat.end(ms(500), ms(100));
        check(len(flat.start(ms(600), ms(591), R::InFrame)) == 500, "a longest hold of 500 ms: never longer");
    }
    printf(failed ? "%d FAILED\n" : "all right\n", failed);
    return failed != 0;
}
