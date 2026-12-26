// PC test of gpu_boost_rule.h: what starts the GPU clock boost.
// zig c++ -std=c++17 -O2 -o gpu_boost_rule_test devtools/gpu_boost_rule_test.cpp && ./gpu_boost_rule_test
#include "../app/src/main/cpp/gpu_boost_rule.h"
#include <cstdio>

using R = GpuBoostRule;
static int failed = 0;
static void check(bool ok, const char* what) { printf("%s %s\n", ok ? "ok  " : "FAIL", what); failed += !ok; }
static constexpr int64_t ms(int64_t v) { return (1000000 + v) * R::kMs; } // a clock that started long ago

int main() {
    { // both kinds of start go through the same gate
        R r;
        check(r.frameOk(ms(20), ms(11)), "a frame of 9 ms may start one");
        r.start(ms(20), ms(11), R::LatePicture); r.end(ms(30), 0);
        check(!r.frameOk(ms(40), ms(11)), "the same frame doesn't start a second one, whatever the first was for");
        check(r.frameOk(ms(40), ms(35)), "the next frame may");
        check(!r.frameOk(ms(136), ms(35)), "a frame open for 101 ms doesn't start one");
        check(!r.frameOk(ms(5), 0), "nothing before the first frame");
    }
    { // late pictures
        check(R::lateCounts(ms(150), ms(0)) && !R::lateCounts(ms(151), ms(0)), "a late picture counts for 150 ms after a heavy frame");
        check(!R::lateCounts(ms(100), 0), "no heavy frame, or a driver without the GPU's time: a late picture starts nothing");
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
        R o; // a heavy frame that comes when the hold is over: seen, so waits count again, but not that hold's
        for (int i = 0; i < 3; ++i) { o.start(ms(i * 700), ms(i * 700 - 9), R::InPresent); o.end(ms(i * 700 + 500), 0); }
        check(!o.presentCounts(0) && o.presentCounts(ms(1950)), "a heavy frame after the last of three light holds: they count again");
        R w;
        for (int i = 0; i < 10; ++i) { w.start(ms(i * 700), ms(i * 700 - 9), R::InFrame); w.end(ms(i * 700 + 500), 0); }
        check(w.presentCounts(0), "holds for waits inside the frame don't use them up");
    }
    {
        // Sample n VIs over exactly one second and advance the cumulative wait count.
        GpuSpeedRule s;
        constexpr auto duration = [](int64_t n) { return n * R::kMs; };
        int64_t t = ms(1);
        unsigned waits = 0;
        auto second = [&](int n, unsigned delta, double rate = 60.) {
            bool started = false;
            for (int i = 1; i <= n; ++i)
                started |= s.frame(t + duration(1000) * i / n, rate, waits + delta * i / n);
            t += duration(1000);
            waits += delta;
            return started;
        };
        check(!s.frame(t, 60, waits), "a first sample establishes a baseline");
        check(!second(60, 100) && !second(49, 9), "full speed or nine waits cannot start a speed hold");
        check(second(49, 10) && s.deadline() == t + duration(500), "slow with ten waits starts exactly half a second");
        const auto end = s.deadline();
        for (int i = 1; i <= 49; ++i)
            s.frame(t + duration(1000) * i / 50, 60, ++waits);
        check(s.deadline() == end && end < t + duration(980), "individual waits never move the deadline");
        t += duration(1000);
        check(s.frame(t, 60, waits) && s.deadline() == t + duration(500), "only another complete slow second renews it");
        s.stop();
        check(!s.deadline(), "an excluded interval cancels the active request immediately");
        t += duration(600000);
        check(!s.frame(t, 60, waits += 500) && !s.deadline(), "600 seconds away carry no waits into the next sample");
        check(second(49, 10), "measurement resumes from scratch after a stop");
        check(!s.frame(t += duration(1501), 60, waits += 10) && !s.deadline(), "a stalled interval cannot start or keep a hold");
        check(!s.frame(t += duration(1000), 60, waits = 0), "a reset wait counter is not a burst");
        s.stop();
        s.frame(t, 100, waits);
        check(!second(97, 10, 100) && second(96, 10, 100), "strictly below 97 percent");
        check(!s.frame(t += duration(20), 50, waits) && !s.deadline(), "a rate change starts a new sample");
        check(!second(49, 10, 50) && second(48, 10, 50), "a 50 Hz game uses its own rate");
        // Same five-second average (96%) and ten waits. Only a slow second
        // that contains the waits itself should fire.
        s.stop();
        s.frame(t, 60, waits);
        const bool together = second(48, 10);
        for (int i = 0; i < 4; ++i) second(60, 0);
        bool apart = second(48, 0);
        for (int i = 0; i < 4; ++i) apart |= second(60, i ? 0 : 10);
        check(together && !apart, "same measured second, not separate slow and waiting seconds");
    }
    printf(failed ? "%d FAILED\n" : "all right\n", failed);
    return failed != 0;
}
