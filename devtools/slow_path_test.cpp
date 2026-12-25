// Checks app/src/main/cpp/slow_path.h (the shorter queue on Android's ordinary mixer path) and rate_control.h. Runs on a PC:
//   g++ -std=c++17 -O1 -I app/src/main/cpp devtools/slow_path_test.cpp -o slow_path_test && ./slow_path_test
#include <initializer_list>
#include <utility>
#include <algorithm>
#include <cmath>
#include <cstdio>
#include "rate_control.h"
#include "slow_path.h"

static int fails = 0, checks = 0;
static void check(bool ok, const char* what) { ++checks; if (!ok) { ++fails; printf("FAIL %s\n", what); } }

// The queue over a minute: 20 ms bursts, sound in lumps of two frames, a display a little slower than the game, the rate control
// of audio_out.cpp. Returns the swing (highest - lowest second, from 5 s on) and the least left after a burst.
static void play(bool steady, double start, double& swing, double& least, double burst = 20, double* jitter = nullptr) {
    const double target = 40, frame = 16.667 * 1.0024;
    double fill = start, learned = 0, step = 1, cb = 7, hi = 0, lo = 1e9, sum = 0; int n = 0;
    ratectl::SteadyFill s; least = 1e9;
    for (int k = 0; k < 3600; ++k) {
        for (const double t = (k + 1) * frame; cb <= t; cb += burst) { fill = std::max(0.0, fill - burst); if (k > 300) least = std::min(least, fill); }
        double e = ((steady ? s.add(fill) : fill) - target) / target; e = std::max(-1.0, std::min(1.0, e));
        if (std::fabs(e) < (steady ? ratectl::kDeadBand : 0.1)) e = 0;
        if (e > -0.75) learned = std::max(-0.01, std::min(0.01, learned + 0.0001 * e));
        const double was = step;
        step = 1 + std::max(-0.01, std::min(0.01, (steady ? ratectl::kPull : 0.005) * e + learned));
        if (jitter && k > 300) *jitter = std::max(*jitter, std::fabs(1200 * std::log2(step / was)));
        sum += fill; if (++n == 60) { if (k > 300) { hi = std::max(hi, sum / 60); lo = std::min(lo, sum / 60); } sum = 0; n = 0; }
        if (k % 2 == 0) fill += 2 * 16.667 / step;
    }
    swing = hi - lo;
}

int main() {
    using namespace slowpath;
    // asked, perf mode, speaker, auto latency, netplay, burst ms
    check(applies(true, 10, true, true, false, 20), "the ordinary path on the speaker, 20 ms bursts");
    check(!applies(true, 12, true, true, false, 20), "fast path: never");
    check(!applies(true, 12, true, true, false, 4), "fast path, short bursts: never");
    check(!applies(false, 10, true, true, false, 20), "the plain stream after timeouts keeps its queue");
    check(!applies(true, 10, false, true, false, 20), "Bluetooth, a cable or an unknown output keeps its queue");
    check(!applies(true, 10, true, false, false, 20), "Low and Safe keep theirs");
    check(!applies(true, 10, true, true, true, 20), "a netplay room keeps its queue");
    check(!applies(true, 10, true, true, false, 10), "short bursts keep theirs");
    check(!applies(true, 10, true, true, false, 41), "long bursts keep theirs");
    Floor f;
    check(f.ms == kShortMs, "may come all the way down");
    check(f.gaps(2, 0.3, 40, 60) == 50, "short gaps: 10 ms more");
    check(f.gaps(6, 8, 50, 60) == 60 && f.ms == 60, "again: the length without the rule");
    check(f.gaps(6, 8, 60, 60) == 0 && f.gaps(6, 8, 70, 60) == 0 && f.ms == 60, "never longer than that");
    f = {};
    check(f.gaps(3, 45, 40, 60) == 0 && f.ms == 40, "a frame that took too long: the ordinary growth");
    check(f.gaps(2, 1, 50, 60) == 60, "short gaps with the target grown already: 10 ms over that");
    f = {};
    check(f.gaps(2, 1, 40, 57) == 50 && f.gaps(2, 1, 50, 57) == 57, "up to a shorter burst's length");
    check(windowEdge(441, 48000) && windowEdge(-900, 48000) && !windowEdge(2400, 48000), "10 ms short of the game's time is the window's edge, 50 ms is the game");
    {   // Windows as measured on the Pocket Block: {least left, clean}. The last pair must not go lower.
        auto play = [](std::initializer_list<std::pair<double, bool>> w, int from, int& floor) {
            Room r; int t = from; floor = kShortMs; bool stay;
            for (auto& [left, ok] : w) { t = std::min(60, std::max(floor, t + r.step(left, ok, stay))); if (stay) floor = std::max(floor, t); }
            return t; };
        int f;
        check(play({{0, false}, {14.9, true}, {12.4, true}, {13.2, true}, {10.2, true}, {6.6, true}, {5.2, true}, {15, true}}, 60, f) == 45 && f == 45, "Stunt Racer: stays at 45");
        check(play({{0, false}, {13.2, true}, {16.3, true}, {15.4, true}, {12.3, true}, {5.2, true}, {12.8, true}}, 60, f) == 40 && f == kShortMs, "one window with little left only waits");
        check(play({{0, false}, {24.8, true}, {27.3, true}, {22.5, true}, {14.9, true}, {13, true}, {8.7, true}, {10.4, true}, {12, true}}, 60, f) == 40, "Cruis'n USA: all the way down");
        check(play({{0, false}, {0, false}, {6.4, true}, {24.7, true}, {19.3, true}}, 60, f) == 50 && f == kShortMs, "the window after a gap isn't looked at");
        Room r; bool stay; r.step(20, true, stay); check(r.step(20, true, stay) == -5, "down"); check(r.step(3, false, stay) == 0 && !stay, "a window with a gap isn't either");
    }
    Buffer b; int looks = 0;
    check(b.enough(1, false) && b.enough(2, false) && !b.enough(3, false), "one or two xruns before the first sound: no change");
    check(b.enough(0, true) && !b.enough(1, true), "any xrun once there is sound: more");
    for (int i = 0; i < 50; ++i) looks += b.due();
    check(b.halves == 2 && looks == 10, "looks every fifth frame");
    b.ranShort(); check(b.halves == 3 && b.enough(9, true) && !b.enough(1, true), "half a burst more; the first look after it only takes the count");
    b.ranShort(); b.ranShort(); check(b.halves == 4, "two bursts at most");
    for (looks = 0; b.halves == 4 && looks < 50; ++looks) check(!b.due(), "no more looks then");
    for (double start : {40.0, 55.0, 65.0}) {
        double s0, l0, s1, l1; play(false, start, s0, l0); play(true, start, s1, l1);
        printf("start %.0f ms: swing %.1f -> %.1f ms, least left %.1f -> %.1f ms\n", start, s0, s1, l0, l1);
        check(s1 < s0 && s1 < 12, "the steadier control swings less");
        check(l1 > 5 && l1 >= l0, "and never runs near empty");
    }
    for (double start : {25.0, 40.0, 55.0}) {   // the fast path: 2 ms bursts
        double a, b, c, d, jit = 0;
        play(false, start, a, b, 2); play(true, start, c, d, 2, &jit);
        check(c < 0.5 * a && d >= b - 1, "fast path: half the swing or less, at most 1 ms less left");
        check(jit < 5, "the pitch moves less than 5 cents from one frame to the next");
        printf("fast path, start %.0f ms: swing %.1f -> %.1f ms, least left %.1f -> %.1f ms, pitch %.1f cents a frame\n", start, a, c, b, d, jit);
    }
    printf("%d checks, %d failed\n", checks, fails);
    return fails ? 1 : 0;
}
