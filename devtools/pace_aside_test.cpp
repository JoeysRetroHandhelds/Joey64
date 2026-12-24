// Checks app/src/main/cpp/pace_aside.h (when 60 Hz timed pacing steps aside and comes back). Runs on a PC:
//   g++ -std=c++17 -O1 -I app/src/main/cpp devtools/pace_aside_test.cpp -o pace_aside_test && ./pace_aside_test
// Exit code 0 when every check passes.
#include "pace_aside.h"
#include <cstdio>

static int fails = 0, checks = 0;
static void check(bool ok, const char* name) {
    ++checks;
    if (!ok) ++fails;
    std::printf("%s %s\n", ok ? "ok  " : "FAIL", name);
}

struct Play {
    paceaside::Rule r;
    bool comeBack;
    double hz;
    int64_t t = 1000000000ll;
    int off = 0, on = 0;
    double backAt = 0; // when it last came back
    int windows, held = 0;
    explicit Play(bool b, double h = 60.0, int w = 1) : comeBack(b), hz(h), windows(w) {}
    void one(double ms) {
        t += (int64_t)(ms * 1e6);
        const auto s = r.frame(t, hz, comeBack, windows);
        if (s.held) ++held;
        if (s.changed) { if (r.aside()) ++off; else { ++on; backAt = now(); } }
    }
    double now() const { return (double)t / 1e9; }
    void run(double seconds, double speed) { const double e = now() + seconds; while (now() < e) one(1000.0 / hz / speed); }
    // A slow stretch, then full speed until pacing is back (at most limit seconds); the seconds it took, or -1.
    double slowThenBack(double slow, double limit) {
        run(slow, 0.8);
        const double from = now(); const int had = on;
        while (on == had && now() < from + limit) one(1000.0 / hz);
        return on > had ? backAt - from : -1;
    }
};

int main() {
    { Play p(true); p.run(600, 1.0); check(p.off == 0 && !p.r.aside(), "full speed for 10 minutes: never off"); }
    { Play p(true); p.run(8, 0.8); p.run(10, 1.0); check(p.off == 1 && p.on == 1 && p.r.counted() == 0, "a slow load isn't counted"); }

    // A game that slows down now and then.
    { Play p(true); p.run(20, 1.0);
      const double a = p.slowThenBack(6, 300), b = p.slowThenBack(6, 300), c = p.slowThenBack(6, 300), d = p.slowThenBack(6, 300),
                   e = p.slowThenBack(6, 300), f = p.slowThenBack(6, 300);
      check(a > 0 && a < 5 && b > 0 && b < 5, "the first two: back within 5 s");
      check(c > 27 && c < 35, "the third: back after about 30 s");
      check(d > 57 && d < 65, "the fourth: about 60 s");
      check(e > 117 && e < 125 && f > 117 && f < 125, "from the fifth: about 120 s, no longer"); }
    { Play p(false); p.run(20, 1.0);
      const double a = p.slowThenBack(6, 300), b = p.slowThenBack(6, 300), c = p.slowThenBack(6, 600);
      check(a > 0 && b > 0 && c < 0 && p.r.aside(), "comeBack off: the third lasts for the play"); }

    // Stalls: one 0.25 s frame at a time, as a resolution change makes.
    { Play p(true); p.run(20, 1.0); for (int i = 0; i < 10; ++i) { p.one(250); p.run(9, 1.0); }
      check(p.off >= 9 && p.r.counted() == 0 && !p.r.aside(), "ten resolution changes: none counted, paced again after each"); }
    { Play p(false); p.run(20, 1.0); for (int i = 0; i < 10; ++i) { p.one(250); p.run(9, 1.0); }
      check(p.r.counted() == 3 && p.r.aside(), "comeBack off: the third resolution change ends pacing for the play"); }
    { Play p(true); p.run(20, 1.0); for (int i = 0; i < 5000; ++i) p.one(60);
      check(p.off == 1 && p.on == 0, "every frame 60 ms for 5 minutes: a slow game, stays off"); }
    { Play p(true); p.run(20, 1.0); for (int i = 0; i < 100; ++i) { for (int k = 0; k < 130; ++k) p.one(60); p.run(8, 1.0); }
      check(p.off <= 8 && p.r.counted() >= 3 && p.r.aside(), "stretches of 60 ms frames: too many stalls to excuse, stays off"); }

    // Games that can't hold their speed.
    { Play p(true); p.run(1800, 0.9); check(p.off == 1 && p.on == 0, "90% for 30 minutes: off once, stays off"); }
    { Play p(true); p.run(1800, 0.98); check(p.off == 0, "98%: inside the limits, stays paced as before"); }
    { Play p(true); p.run(20, 1.0); for (int i = 0; i < 120; ++i) { p.run(8, 0.85); p.run(8, 1.0); }
      check(p.off <= 3 && p.r.aside(), "32 minutes of 8 s slow, 8 s fast: off three times at most, then stays off"); }
    { Play p(true); p.run(20, 1.0); for (int i = 0; i < 30; ++i) { p.run(6, 0.85); p.run(50, 1.0); }
      check(p.off <= 4 && p.r.aside(), "slow for 6 s every minute: no more than one 30 s return"); }

    // A pause is one very long window: it says nothing about speed.
    { Play p(true); p.run(20, 1.0); p.one(600000); p.run(20, 1.0); check(p.off == 0, "a ten minute pause: still paced"); }
    { Play p(true, 50.0); p.run(20, 1.0); p.run(6, 0.8); p.run(10, 1.0); check(p.off == 1 && p.on == 1, "a 50 Hz game: the same rule"); }

    // Two slow windows in a row to step aside (slowWindows 2).
    { Play p(true), q(true, 60.0, 2);
      for (Play* x : {&p, &q}) { x->run(20.5, 1.0); x->one(48.6); x->one(37.3); x->one(33.4); x->run(20, 1.0); }
      check(p.off == 1 && q.off == 0 && q.held == 1, "three late frames in a window: off with 1, stays paced with 2"); }
    { Play p(true, 60.0, 2); p.run(20, 1.0); for (int i = 0; i < 10; ++i) { p.one(250); p.run(9, 1.0); }
      check(p.off == 0 && p.r.counted() == 0, "2: ten resolution changes never switch it off"); }
    { Play p(true, 60.0, 2); p.run(20, 1.0); p.run(10, 0.9); check(p.off == 1 && p.r.aside(), "2: a slow stretch of 10 s: off"); }
    { Play p(true, 60.0, 2); p.run(20, 1.0); const double from = p.now(); while (!p.off && p.now() < from + 20) p.one(20);
      check(p.now() - from < 6.5, "2: off within 6.5 s of a game turning slow"); }
    { Play p(true, 60.0, 2); p.run(20.5, 1.0); p.run(1, 0.8); check(p.held == 0, "2: 1 s at 80% isn't a load"); p.run(1.6, 1.0);
      check(p.off == 1 && p.held == 0, "2: it steps aside at once, as with 1"); }
    { Play p(true, 60.0, 2); p.run(20, 1.0); const double from = p.now(); while (!p.off && p.now() < from + 20) p.one(1000.0 / 60 / 0.95);
      check(p.off == 1 && p.now() - from < 6.5 && p.held == 1, "2: a steady 95%: held once, off within 6.5 s"); }
    { Play p(true, 60.0, 2); p.run(1800, 0.9); check(p.off == 1 && p.on == 0, "2: 90% for 30 minutes: off once, stays off"); }
    { Play p(true, 60.0, 2); p.run(20, 1.0); for (int i = 0; i < 120; ++i) { p.run(8, 0.85); p.run(8, 1.0); }
      check(p.off <= 3 && p.r.aside(), "2: 8 s slow, 8 s fast: off three times at most, then stays off"); }

    std::printf("%d checks, %d failed\n", checks, fails);
    return fails ? 1 : 0;
}
