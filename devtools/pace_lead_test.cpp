// Checks app/src/main/cpp/pace_lead.h (the present lead's floor and adaptive extra). Pure arithmetic, so it runs on a PC:
//   g++ -std=c++17 -O1 -I app/src/main/cpp devtools/pace_lead_test.cpp -o pace_lead_test && ./pace_lead_test
// (MSYS2's C:/msys64/ucrt64/bin/g++ on Windows, or any host compiler.) Exit code 0 when every check passes.
#include "pace_lead.h"
#include <cmath>
#include <cstdio>

static int fails = 0, checks = 0;
static void check(bool ok, const char* name) {
    ++checks;
    if (ok) std::printf("ok   %s\n", name);
    else { ++fails; std::printf("FAIL %s\n", name); }
}
static bool near(double a, double b, double tol = 1.0) { return std::fabs(a - b) <= tol; }

using namespace pacelead;

int main() {
    const uint64_t r60 = 16666667, r61 = 16393443, r90 = 11111111, r120 = 8333333;

    // Floor = deadline + 1.5 ms; none without a deadline.
    check(floorNs(0) == 0 && floorNs(-5) == 0, "no deadline, no floor");
    check(floorNs(15670) == 17170000ull, "Flip / RG353P: 15.67 ms deadline -> 17.17 ms floor");
    check(floorNs(27600) == 29100000ull, "Pocket Block: 27.6 ms -> 29.1 ms floor");
    check(floorNs(10300) == 11800000ull, "120 Hz: 10.3 ms -> 11.8 ms floor");

    // Under 65 Hz only.
    check(adaptiveApplies(r60) && adaptiveApplies(r61), "60 and 61 Hz: adaptive applies");
    check(!adaptiveApplies(r90) && !adaptiveApplies(r120), "90 and 120 Hz: pacing as today");
    check(!adaptiveApplies(15384615) && adaptiveApplies(15400000), "the 65 Hz edge");
    check(!adaptiveApplies(0), "no refresh known: off");

    // Fast pacing kept only while the floor is at most 13.5 ms.
    check(fastAllowed(0) && fastAllowed(11800000ull) && fastAllowed(13500000ull), "fast pacing kept at 0 / 11.8 / 13.5 ms");
    check(!fastAllowed(17170000ull), "fast pacing off at a 17.17 ms floor");

    // The base never goes under the floor, nor the floor under today's base.
    check(baseWithFloor(14000000ull, 17170000ull) == 17170000ull, "base 14 ms, floor 17.17 -> 17.17");
    check(baseWithFloor(14000000ull, 11800000ull) == 14000000ull, "base 14 ms, floor 11.8 -> 14");
    check(baseWithFloor(14000000ull, 0) == 14000000ull, "no floor: today's base");
    check(lead(14000000ull, 29100000ull, 4166666.0) == 33266666ull, "lead = floor + extra");
    check(lead(14000000ull, 29100000ull, -5.0) == 29100000ull, "a negative extra counts as 0");

    // Grow: a quarter refresh a late frame, capped at two refreshes.
    Tuning t;
    Adaptive a;
    a.grow(r60, t);
    check(near(a.extraNs, r60 * 0.25) && a.grows == 1 && a.sinceGrow == 0, "one grow = a quarter refresh");
    for (int i = 0; i < 20; ++i) a.grow(r60, t);
    check(near(a.extraNs, 2.0 * r60), "capped at two refreshes");

    // Hold: no decay for holdFrames presents after a grow.
    a.reset();
    a.grow(r60, t); a.grow(r60, t);
    const double held = a.extraNs;
    for (int i = 0; i < t.holdFrames; ++i) a.onTime(t);
    check(a.extraNs == held && a.decays == 0, "held for 300 presents after a grow");
    a.onTime(t);
    check(near(a.extraNs, held * t.decay) && a.decays == 1, "then one decay step of 0.999");

    // A late frame during the decay starts the hold again.
    for (int i = 0; i < 100; ++i) a.onTime(t);
    a.grow(r60, t);
    const double regrown = a.extraNs;
    for (int i = 0; i < 299; ++i) a.onTime(t);
    check(a.extraNs == regrown, "a grow restarts the hold");

    // Decay goes back to the floor and never below: extra reaches exactly 0, the lead the floor.
    a.reset();
    for (int i = 0; i < 3; ++i) a.grow(r60, t);
    for (int i = 0; i < 200000; ++i) a.onTime(t);
    check(a.extraNs == 0.0, "decays all the way to 0 extra");
    check(lead(14000000ull, floorNs(27600), a.extraNs) == floorNs(27600), "the lead ends on the floor");
    const int decaysAtZero = a.decays;
    a.onTime(t);
    check(a.decays == decaysAtZero, "no decay counted at 0");

    // Pocket Block arithmetic: 3 grows reach 29.1 + 12.5 = 41.6 ms; with a 300-present hold and 0.999 the extra stays
    // over the 8.9 ms needed for 38 ms for 300 + ln(8.9/12.5)/ln(0.999) presents, about 640 (10.7 s at 60 presents/s).
    a.reset();
    for (int i = 0; i < 3; ++i) a.grow(r60, t);
    check(near(lead(14000000ull, floorNs(27600), a.extraNs) / 1e6, 41.6, 0.01), "Pocket Block: 3 grows -> 41.6 ms");
    int frames = 0;
    while (floorNs(27600) + a.extraNs >= 38000000.0 && frames < 100000) { a.onTime(t); ++frames; }
    check(frames > 600 && frames < 700, "Pocket Block: over 38 ms for about 640 presents after the last grow");

    // The old rule for comparison: 0.98 a frame with no hold kept it for ln(8.9/12.5)/ln(0.98), about 17 presents.
    Tuning old; old.decay = 0.98; old.holdFrames = 0;
    Adaptive o;
    for (int i = 0; i < 3; ++i) o.grow(r60, old);
    int oldFrames = 0;
    while (floorNs(27600) + o.extraNs >= 38000000.0 && oldFrames < 100000) { o.onTime(old); ++oldFrames; }
    check(oldFrames >= 16 && oldFrames <= 18, "old rule: about 17 presents");

    // Black frame insertion's dropped picture: half a refresh, the same cap, the hold restarted.
    Adaptive b;
    b.growBy(r60 / 2.0, r60, t);
    check(near(b.extraNs, r60 / 2.0) && b.sinceGrow == 0 && b.grows == 1, "growBy half a refresh");
    for (int i = 0; i < 10; ++i) b.growBy(r60 / 2.0, r60, t);
    check(near(b.extraNs, 2.0 * r60), "growBy capped at two refreshes");

    // Tunables: hold 0 decays at once; decay 1 never decays.
    Tuning t0; t0.holdFrames = 0;
    Adaptive c; c.grow(r60, t0); c.onTime(t0);
    check(near(c.extraNs, r60 * 0.25 * t0.decay), "hold 0: decays on the next present");
    Tuning t1; t1.decay = 1.0; t1.holdFrames = 0;
    Adaptive d; d.grow(r60, t1);
    for (int i = 0; i < 1000; ++i) d.onTime(t1);
    check(near(d.extraNs, r60 * 0.25), "decay 1.0: the lead stays");

    // The late test's reasons: each missed frame in the first that applies; frames on time aren't counted.
    LateTally lt;
    lt.note(false, true, true, true);     // not missed
    lt.note(true, false, true, true);     // earliest on time: compositor, even when behind or held
    lt.note(true, false, false, false);   // compositor
    lt.note(true, true, true, true);      // behind before hold
    lt.note(true, true, true, false);     // behind
    lt.note(true, true, false, true);     // hold
    lt.note(true, true, false, false);    // counted
    check(lt.missed == 6 && lt.compositor == 2 && lt.behind == 2 && lt.held == 1 && lt.counted == 1, "late tally by reason");
    check(lt.missed == lt.compositor + lt.behind + lt.held + lt.counted, "late tally: the reasons add up to the missed frames");
    lt.reset();
    check(lt.missed == 0 && lt.compositor == 0 && lt.behind == 0 && lt.held == 0 && lt.counted == 0, "late tally reset");

    return fails ? 1 : 0;
}
