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

// The queue over a minute and the rate control of audio_out.cpp: a game that needs [off] more time than its sound (0.017: a
// 98.3% screen), sound in lumps of two frames, nothing for the first [silent] frames and then [rush] ms at once (a loaded
// state), one frame [late] ms late at 30 s. The pitch is counted while there is sound.
struct Play { double off = 0.0024, burst = 20, target = 40; int silent = 0; double rush = 40, late = 0, extra = 0, drift = 0.01; int extraAt = 90, extraFor = 10; };
struct Out { double swing = 0, least = 1e9, startCents = 0, cents = 0, lateCents = 0, frameCents = 0, gaps = 0; };
static Out play(bool steady, const Play& p) {
    const double frame = 16.667 * (1 + p.off);
    double fill = p.silent ? p.target : p.rush, learned = 0, step = 1, cb = 7, hi = 0, lo = 1e9, sum = 0, held = 0; int n = 0;
    ratectl::SteadyFill s; Out o; double ring[60] = {}; int have = 0;
    for (int k = 0; k < 3600; ++k) {
        if (k == 1800) held += p.late;
        const bool quiet = k < p.silent;
        for (const double t = (k + 1) * frame + held; cb <= t; cb += p.burst) {
            if (fill < p.burst && k > p.silent) o.gaps += p.burst - fill;
            fill = std::max(0.0, fill - p.burst); if (k > 300 && k < 1800) o.least = std::min(o.least, fill);
        }
        if (p.silent && k == p.silent) fill = p.rush;
        double e = ((steady ? s.add(fill, p.target) : fill) - p.target) / p.target; e = std::max(-1.0, std::min(1.0, e));
        if (std::fabs(e) < (steady ? ratectl::kDeadBand : 0.1)) e = 0;
        if (e > -0.75) learned = std::max(-p.drift, std::min(p.drift, learned + 0.0001 * (steady ? s.learn(e) : e)));
        const double was = step;
        step = 1 + std::max(-p.drift, std::min(p.drift, (steady ? s.pull(e) : 0.005 * e) + learned));
        if (k > 300) o.frameCents = std::max(o.frameCents, std::fabs(1200 * std::log2(step / was)));
        if (quiet && fill <= 0) have = 0;
        else {
            ring[have++ % 60] = 1200 * std::log2(step); const int m = std::min(have, 60);
            const double c = *std::max_element(ring, ring + m) - *std::min_element(ring, ring + m);
            double& to = k < 600 ? o.startCents : k < 1800 ? o.cents : o.lateCents; to = std::max(to, c);
        }
        sum += fill; if (++n == 60) { if (k > 300 && k < 1800) { hi = std::max(hi, sum / 60); lo = std::min(lo, sum / 60); } sum = 0; n = 0; }
        if (!quiet && k % 2 == 0) fill += 2 * 16.667 / step;
        if (p.extra && k >= p.extraAt && k < p.extraAt + p.extraFor) fill += p.extra / p.extraFor; // the game comes faster than it plays for a moment
    }
    o.swing = hi - lo; return o;
}

int main() {
    using slowpath::timedRoom;
    check(timedRoom(true, 48000, 960, 8333333, true), "120 Hz ordinary mixer");
    check(timedRoom(true, 48000, 960, 8310000, true), "120.34 Hz ordinary mixer");
    check(!timedRoom(false, 48000, 960, 8333333, true), "ineligible stream");
    check(!timedRoom(true, 48000, 960, 8333333, false), "audio paces");
    for (int burst : {0, 192, 256, 720, 1024, 1200})
        check(!timedRoom(true, 48000, burst, 8333333, true), "untested callback or opt out");
    for (int rate : {0, 6944444, 11111111, 16666667})
        check(!timedRoom(true, 48000, 960, rate, true), "other display");
    check(!timedRoom(true, 44100, 960, 8333333, true), "other sample rate");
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
    {
        auto play = [](std::initializer_list<std::pair<bool, int>> w) { // the window it came back in (0 never, -1 twice), then the half bursts
            Buffer c; int at = 0, n = 0;
            for (auto& [slow, gaps] : w) { ++n; if (c.gameTooSlow(slow, gaps)) at = at ? -1 : n; }
            return at * 10 + c.halves; };
        check(play({{false, 0}, {false, 16}, {true, 82}, {true, 151}, {true, 212}, {false, 0}, {true, 89}, {true, 96}}) == 44, "Smash at 57 fps: all of it back after two slow windows, once");
        check(play({{true, 82}, {false, 0}, {true, 89}, {false, 0}}) == 2, "one slow window at a time: stays short");
        check(play({{false, 20}, {false, 30}, {false, 25}}) == 2, "gaps at full speed are the Floor's");
        check(play({{true, 3}, {true, 0}, {true, 9}}) == 2, "slow without many gaps: stays short");
        Buffer c; c.gameTooSlow(true, 82); c.lost();
        check(!c.gameTooSlow(true, 82) && c.halves == 2, "a slow window before a lost stream and one after it aren't two running");
        check(c.gameTooSlow(true, 82) && c.halves == 4, "two on the new stream are");
        c.lost(); check(c.gameSlow && c.halves == 4 && !c.gameTooSlow(true, 82) && !c.gameTooSlow(true, 82), "and that stays when a stream is lost again");
    }
    auto show = [](const char* what, const Out& a, const Out& b) {
        printf("%-44s swing %4.1f -> %4.1f ms, least left %4.1f -> %4.1f, gaps %4.1f -> %4.1f, cents in a second: first 10 s %4.1f -> %4.1f, then %3.1f -> %3.1f, late frame %4.1f -> %4.1f\n",
            what, a.swing, b.swing, a.least, b.least, a.gaps, b.gaps, a.startCents, b.startCents, a.cents, b.cents, a.lateCents, b.lateCents); };
    for (double start : {40.0, 55.0, 65.0}) {
        Play p; p.rush = start; const Out a = play(false, p), b = play(true, p);
        show("20 ms bursts", a, b);
        check(b.swing < a.swing && b.swing < 12, "the steadier control swings less");
        check(b.least > 5 && b.least >= a.least, "and never runs near empty");
    }
    for (double start : {25.0, 40.0, 55.0}) {
        Play p; p.rush = start; p.burst = 2; const Out a = play(false, p), b = play(true, p);
        show("fast path, 2 ms bursts", a, b);
        check(b.swing < 0.6 * a.swing && b.least >= a.least - 1, "fast path: much less swing, at most 1 ms less left");
        check(b.frameCents < 5, "the pitch moves less than 5 cents from one frame to the next");
    }
    for (double off : {0.003, 0.0024, -0.0024, 0.0121}) for (double burst : {2.0, 20.0}) { // a loaded state, then a late frame
        Play p; p.off = off; p.burst = burst; p.silent = 14; p.rush = 58; p.late = 17; p.drift = 0.02; const Out a = play(false, p), b = play(true, p);
        show(off > 0.01 ? "a loaded state, 98.8% screen" : "a loaded state", a, b);
        check(b.startCents < 17, "the first 10 s: the pitch moves less than 17 cents (1%) in a second");
        check(b.cents < 7 && b.cents <= a.cents, "then less than before");
        check(b.lateCents < 13, "a late frame: about as much as before");
        check(b.gaps <= a.gaps + 0.1, "no more gaps than before");
    }
    for (double off : {0.0, 0.0024, -0.0145}) { // Stunt Racer 64: 40 ms more than it plays, a second and a half into a loaded state
        Play p; p.off = off; p.burst = 4; p.silent = 14; p.rush = 45; p.extra = 45; p.drift = 0.02; const Out a = play(false, p), b = play(true, p);
        show(off < -0.01 ? "a sudden 45 ms, 101.5% screen" : "a sudden 45 ms", a, b);
        check(b.startCents < 13, "the first 10 s: less than 13 cents in a second"); check(b.least > 15 && b.gaps <= a.gaps + 0.1, "and no swing back towards empty");
    }
    for (double burst : {2.0, 20.0}) { // Perfect Dark and Conker: no sound for half a second after a loaded state, then it takes 6 frames to the target
        Play p; p.burst = burst; p.silent = 32; p.rush = 5; p.extra = 45; p.extraAt = 32; p.extraFor = 6; p.drift = 0.02; const Out a = play(false, p), b = play(true, p);
        show("sound after half a second without", a, b);
        check(b.startCents < 17, "the first sound isn't slowed down by 2% for a moment"); check(b.gaps <= a.gaps + 2, "for at most 2 ms more missing");
    }
    { Play p; p.off = 0.0173; p.silent = 14; p.rush = 0; p.burst = 2; p.drift = 0.02; const Out a = play(false, p), b = play(true, p);
      show("98.3% screen, no extra sound at the start", a, b); check(b.gaps < 0.2 * a.gaps, "hardly runs dry while it learns"); }
    printf("%d checks, %d failed\n", checks, fails);
    return fails ? 1 : 0;
}
