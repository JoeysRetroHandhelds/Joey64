// Checks app/src/main/cpp/present_later_rule.h (when pictures get a present thread of their own). Runs on a PC:
// zig c++ -std=c++17 -O2 -o present_later_rule_test devtools/present_later_rule_test.cpp && ./present_later_rule_test
// Exit code 0 when every check passes.
#include "../app/src/main/cpp/present_later_rule.h"
#include <cstdio>

static int fails = 0, checks = 0;
static void check(bool ok, const char* name) {
    ++checks;
    if (!ok) ++fails;
    std::printf("%s %s\n", ok ? "ok  " : "FAIL", name);
}

// A game whose frames take [emu] ms on the CPU and [gpu] ms on the GPU: one after the other without the thread, at the same
// time with it.
struct Play {
    presentlater::Rule r;
    double hz = 60, t = 1000; // ms
    int ons = 0, offs = 0, tries = 0;
    double lost = 0, share = 1; // ms behind the clock in all; how much of the GPU's half the present waits for
    void one(double emu, double gpu, double extra = 0) {
        const double frame = 1000 / hz, busy = (r.on() ? (emu > gpu ? emu : gpu) : emu + gpu * share) + extra;
        t += busy > frame ? busy : frame;
        lost += busy > frame ? busy - frame : 0;
        presentlater::Sample s;
        s.now = (int64_t)(t * 1e6); s.fps = hz; s.emuNs = (int64_t)(emu * 1e6);
        s.heldNs = (int64_t)((r.on() ? (gpu > emu ? gpu - emu : 0) : gpu) * 1e6);
        s.laterNs = r.on() ? (int64_t)(gpu * 1e6) : 0;
        const auto st = r.frame(s);
        if (st.tried) ++tries;
        if (st.changed) { if (r.on()) ++ons; else ++offs; }
    }
    void run(double seconds, double emu, double gpu) { const double e = t + seconds * 1000; while (t < e) one(emu, gpu); }
};

int main() {
    { Play p; p.run(60, 5, 8); check(p.ons == 0, "full speed: never on"); }
    { Play p; p.run(5.3, 7, 14); check(p.ons == 1, "7 + 14 ms: on after a slow second");
      p.lost = 0; p.run(900, 7, 14);
      check(p.r.on() && p.tries == p.offs && p.tries <= 4 && p.lost < 250, "at full speed only through it: 15 minutes, tried without 4 times at most, under 60 ms lost each");
      std::printf("     %d tries, %.0f ms lost\n", p.tries, p.lost); }
    { Play p; p.run(5.3, 7, 14); p.share = 0.3; p.run(30, 7, 14); check(!p.r.on() && p.offs == 1 && p.tries == 0, "the two halves overlap by themselves: off after 20 s, for good"); }
    { Play p; p.run(60, 4, 22); check(p.r.on() && p.offs == 1, "GPU alone too slow, 26 -> 22 ms with it: on, compared anew once"); }
    { Play p; p.run(300, 4, 22); check(p.r.on() && p.offs == 5, "the same for 5 minutes: compared anew once a minute"); }
    { Play p; p.share = 0.82; double on = 0, n = 0; for (int i = 0; i < 27000; ++i) { p.one(4, 22); on += p.r.on(); ++n; }
      check(p.ons == p.offs && p.ons >= 3 && p.ons <= 6, "GPU alone too slow, nothing gained: tried, then off for 30 s and longer");
      std::printf("     on %d times in %.0f s, %.1f%% of the frames\n", p.ons, p.t / 1000, 100 * on / n); }
    { Play p; p.run(60, 21, 0.5); check(p.ons == 0, "CPU too slow, no wait in present: never on"); }
    { Play p; p.run(8, 7, 14); p.run(4, 4, 6); check(p.r.on(), "light for 4 s: still on"); p.run(3, 4, 6);
      check(!p.r.on() && p.offs == 1, "light for 5 s and more: off"); }
    { Play p; for (int i = 0; i < 20; ++i) { p.run(8, 7, 14); p.run(8, 4, 6); }
      check(p.ons <= 6, "8 s heavy, 8 s light for 5 minutes: turns at most 6 times"); std::printf("     on %d, off %d, %d s needed\n", p.ons, p.offs, p.r.secondsNeeded()); }
    { Play p; for (int i = 0; i < 6; ++i) { p.run(10, 7, 14); p.run(60, 4, 6); }
      check(p.ons == 6 && p.offs == 6 && p.r.secondsNeeded() == presentlater::kEasy, "a slow place once a minute: off in between, the wait stays 5 s"); }
    { Play p; p.share = 0.82; p.run(3.2, 4, 22); p.run(1, 12, 40); p.run(40, 4, 22); check(!p.r.on(), "nothing gained, but a slower second before it: off all the same"); }
    { Play p; p.run(2.5, 12, 18); p.run(30, 5, 8); check(p.ons == 0, "slow for the first 2.5 s only: never on"); }
    { Play p; p.run(5, 5, 8); p.one(5, 8, 140); p.run(20, 5, 8); check(p.ons == 0, "one frame of 150 ms: not slow"); }
    { Play p; for (int i = 0; i < 20; ++i) { p.run(1, 5, 8); p.one(5, 8, 24); p.one(5, 8, 36); } check(p.ons == 0, "a 37 and a 49 ms frame every second"); }
    { Play p; p.run(8, 6, 40); check(p.ons == 1, "a game at 22 frames a second: long frames, but on"); }
    { Play p; p.run(6, 7, 14); p.t += 4000; p.run(5, 7, 14); check(p.r.on() && p.ons == 1, "a pause of 4 s while on: stays on"); }
    { Play p; p.run(5, 5, 8); p.t += 1200; p.run(3, 5, 8); check(p.ons == 0, "a pause of 1.2 s at full speed: not on"); }
    { Play p; p.run(6, 7, 14); check(p.r.stop() && !p.r.on(), "stop: off at once"); check(!p.r.stop(), "stop again: nothing");
      p.run(3.5, 7, 14); check(!p.r.on(), "after a stop: the next 3 seconds say nothing"); p.run(1.8, 7, 14); check(p.r.on(), "then on again"); }
    { Play p; p.hz = 50; p.run(60, 7, 12); check(p.ons == 0, "PAL, 19 ms of 20: never on"); }
    { Play p; p.hz = 50; p.run(8, 9, 14); check(p.ons == 1, "PAL, 23 ms of 20: on"); }
    { Play p; for (int i = 0; i < 25; ++i) p.one(5, 8, i % 3 ? 20 : 300); p.run(10, 5, 8); check(p.ons == 0, "a load: long frames, then full speed"); }
    { presentlater::Ahead a; for (int i = 0; i < 100; ++i) { const double e = a.ns() / 1e6; a.held((int64_t)((e < 31 ? 31 - e : 0) * 1e6)); }
      check(a.ns() > 26000000 && a.ns() < 28000000, "held 31 ms: 27 of them move before the frame");
      for (int i = 0; i < 40; ++i) a.held(0);
      check(a.ns() == 0, "no longer held: no wait before the frame"); }
    std::printf("%d checks, %d failed\n", checks, fails);
    return fails ? 1 : 0;
}
