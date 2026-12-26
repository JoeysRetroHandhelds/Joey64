// Checks app/src/main/cpp/speed_hold.h (when a game below full speed gets the clocks held up). Runs on a PC:
//   g++ -std=c++17 -O1 -I app/src/main/cpp devtools/speed_hold_test.cpp -o speed_hold_test && ./speed_hold_test
// Exit code 0 when every check passes.
#include "speed_hold.h"
#include <cmath>
#include <cstdio>

using speedhold::Event;
static int fails = 0, checks = 0;
static void check(bool ok, const char* name) {
    ++checks;
    if (!ok) ++fails;
    std::printf("%s %s\n", ok ? "ok  " : "FAIL", name);
}

struct Play {
    speedhold::Rule r;
    int64_t t = 1000000;
    int ons = 0, backs = 0, noHelps = 0, staysOff = 0, heldS = 0, seconds = 0;
    Event last = Event::None;
    /** [s] seconds of a game at [low] of its speed without the hold and [high] with it. */
    void run(int s, double low, double high, unsigned waits = 60) {
        for (int i = 0; i < s; i++) {
            t += 1000; ++seconds;
            if (r.on()) ++heldS;
            const Event e = r.second(t, r.on() ? high : low, waits >= speedhold::kWaits);
            if (e == Event::None) continue;
            last = e;
            ons += e == Event::On; backs += e == Event::BackOn; noHelps += e == Event::NoHelp; staysOff += e == Event::StaysOff;
        }
    }
};

int main() {
    { Play p; p.run(600, 1.0, 1.0); check(p.heldS == 0 && p.last == Event::None, "full speed: never on"); }
    { Play p; p.run(600, 0.975, 1.0); check(p.heldS == 0, "97.5%: not on"); }
    { Play p; p.run(600, 0.82, 1.0, 9); check(p.heldS == 0, "slow without GPU waits: not on"); }
    { Play p; p.run(1, 0.82, 1.0); check(p.r.on(), "one slow second turns it on"); }
    { Play p; p.run(600, 0.82, 1.0); check(p.ons == 1 && p.noHelps == 0 && p.heldS > 578 && p.r.holdS() == 120, "slow and helped: held but for the tests, hold 120 s"); }
    { Play p; p.run(13, 0.82, 1.0); check(p.backs == 1 && p.r.on() && p.r.holdS() == 20, "the first test takes it back after 10 s, hold 20 s"); }
    { Play p; p.r.second(p.t, 0.965, true); p.run(60, 0.82, 0.88); check(p.noHelps == 0 && p.r.on(), "half of the first slow second was at full speed: still seen to help"); }
    { Play p; p.run(600, 0.82, 0.9); check(p.noHelps == 0 && p.heldS > 578, "helped but still slow: held"); }
    { Play p; p.run(1800, 0.82, 0.82); check(p.backs == 0 && p.noHelps >= 8 && p.heldS < 110, "not helped: held for a few tries only"); check(p.r.awayS() == 240, "not helped: 240 s between tries at the end"); }
    { Play p; p.run(1, 0.82, 1); p.run(60, 1.0, 1.0); check(!p.r.on() && p.staysOff == 1 && p.heldS <= 10, "one slow second: 10 s, then off"); }
    { Play p; p.run(60, 0.82, 1.0); p.run(5, 1.0, 1.0, 0); check(!p.r.on() && p.last == Event::Ended, "no GPU waits for 5 s: off"); }
    { Play p; p.run(11, 0.82, 1.0); check(p.last == Event::LetGo && p.r.busy() && !p.r.on(), "let go after 10 s, still busy with its test"); }
    { Play p; p.run(100, 0.82, 0.82); const int n = p.noHelps; p.run(400, 0.82, 1.0); check(n >= 2 && p.r.on() && p.r.awayS() == 0, "helped later: held again"); }
    { Play p; p.run(5, 0.82, 1.0); check(p.r.stop() && !p.r.on() && !p.r.stop(), "fast-forward lets go once"); }
    { // helped once, then the scene is slow whatever the clocks: 0.90 held, 0.90 without
        Play p; p.run(40, 0.82, 1.0); p.run(400, 0.9, 0.9); check(p.noHelps >= 1 && !p.r.on(), "help that stopped: let go"); }
    { Play p; p.run(100, 0.82, 0.82); const int away = p.r.awayS(); p.r.stop(); p.run(5, 0.82, 0.82); check(away >= 60 && p.r.awayS() == away && !p.r.on(), "a pause doesn't bring back a hold that didn't help"); }
    { // the window: one sample per emulated frame
        speedhold::Window w;
        int64_t t = 5000000000;
        unsigned n = 0;
        auto play = [&](double seconds, double fps, unsigned waitsPerSecond, double rate = 60) { // true once a second under 97% with 10 waits is seen; [at] when
            int64_t at = -1;
            const int frames = (int)(seconds * fps + 0.5);
            double due = 0;
            for (int i = 0; i < frames; ++i) {
                t += (int64_t)(1e9 / fps);
                due += waitsPerSecond / fps;
                if (due >= 1) { n += (unsigned)due; due -= (unsigned)due; }
                if (w.frame(t, rate, n) && at < 0 && w.still() && w.speed() < speedhold::kShort && w.waits() >= speedhold::kWaits) at = (int64_t)((i + 1) * 1000.0 / fps);
            }
            return at;
        };
        check(play(60, 60, 30) < 0 && std::fabs(w.speed() - 1) < 0.001 && w.waits() >= 29 && w.waits() <= 32, "60 s at full speed: seen as full speed");
        const int64_t late = play(5, 49, 30);
        check(late > 0 && late <= 800, "49 of 60 fps: seen within 0.8 s");
        w.stop();
        check(play(5, 49, 5) < 0, "slow with 5 waits a second: not the clocks");
        w.stop();
        check(play(0.9, 49, 30) < 0 && play(0.4, 49, 30) > 0, "after a pause nothing is said before a second has run");
        t += 700000000; play(0.1, 60, 30);
        check(play(0.8, 60, 30) < 0 && play(3, 60, 30) < 0, "a load of 0.7 s: starts over, no slow second");
        w.stop(); play(1.2, 60, 30); play(0.7, 5, 0);
        check(play(5, 60, 30) < 0, "a load of 0.7 s at 5 fps, then full speed: over by the time it could count");
        w.stop(); play(1.2, 60, 30); t += 200000000;
        check(play(5, 60, 30) < 0, "one frame of 0.2 s: nothing");
        w.stop(); play(1.2, 50, 30, 50);
        check(play(10, 50, 30, 50) < 0 && play(3, 48, 30, 50) > 0, "a 50 Hz game is measured at its own rate");
        play(2, 60, 30); n = 0;
        check(play(3, 60, 30) < 0, "a new core's counter from 0: starts over");
        int wholes = 0; w.stop();
        for (int i = 0; i < 601; ++i) { t += 16666667; if (w.frame(t, 60, n += 1) && w.whole()) ++wholes; }
        check(wholes == 9 || wholes == 10, "10 s hold 10 seconds that share nothing");
    }
    { // A game that stands still again and again: 15 frames of 20 ms and one of 510 ms, over and over, after a hold has started
        speedhold::Window w; speedhold::Rule r; int64_t t = 5000000000; unsigned n = 0; int heldS = 0;
        auto frame = [&](int64_t ms) {
            t += ms * 1000000;
            if (w.frame(t, 60, ++n)) { if ((r.busy() ? w.whole() : w.still()) && r.second(t / 1000000, w.speed(), w.waited()) != Event::None) w.fresh(); }
            else if (w.lost()) r.stop();
        };
        for (int i = 0; i < 80; ++i) frame(20);
        const bool on = r.on(); const int64_t from = t;
        for (int k = 0; k < 180; ++k) { for (int i = 0; i < 15; ++i) { frame(20); heldS += r.on(); } frame(510); }
        check(on && !r.busy() && heldS <= 15 && t - from > 140000000000, "a game that stands still again and again: the hold ends at the first stop");
        for (int i = 0; i < 1000 && !(r.busy() && !r.on()); ++i) frame(20);
        const bool test = r.busy() && !r.on(); frame(510);
        check(test && !r.busy(), "a stop in the test ends that too");
    }
    { // waits that aren't counted, only timed (run-ahead): [every] nth frame waits [ms]
        auto seen = [](double fps, int every, double ms, double seconds = 5) {
            speedhold::Window w; int64_t t = 5000000000; uint64_t ns = 0; bool any = false;
            for (int i = 0; i < (int)(seconds * fps); ++i) {
                t += (int64_t)(1e9 / fps);
                if (i % every == 0) ns += (uint64_t)(ms * 1e6);
                if (w.frame(t, 60, 0, ns) && w.still() && w.speed() < speedhold::kShort && w.waited()) any = true;
            }
            return any;
        };
        check(seen(35, 1, 17), "run-ahead, 35 fps, 17 ms a frame: seen");
        check(seen(49, 2, 10), "a state every second frame, 10 ms: seen");
        check(!seen(49, 1, 0.8), "0.8 ms a frame: not the clocks");
        check(!seen(49, 5, 4), "4 ms every fifth frame: not the clocks");
        check(!seen(49, 60, 400), "one stall a second: not the clocks");
        check(!seen(60, 1, 12), "12 ms a frame at full speed: nothing");
    }
    { // the missed pictures' hold: [bad] says for each frame whether it is missed (1) or near (2), given the clock
        struct M {
            speedhold::MissHold h; int64_t t = 1000000; int on = 0, frames = 0, ons = 0, noHelps = 0;
            void run(double s, int (*bad)(int frame, bool up)) {
                for (int i = 0; i < (int)(s * 60); ++i) {
                    t += i % 3 ? 17 : 16; ++frames; on += h.on();
                    const int b = bad(i, h.on());
                    const Event e = h.frame(t, b == 1, b == 2);
                    ons += e == Event::On || e == Event::BackOn; noHelps += e == Event::NoHelp;
                }
            }
        };
        { M m; m.run(600, [](int, bool) { return 0; }); check(m.on == 0, "no missed frame: never held"); }
        { M m; m.run(600, [](int i, bool) { return i % 20 ? 0 : 2; }); check(m.on == 0, "frames nearly missed alone start nothing"); }
        { M m; m.run(60, [](int i, bool) { return i == 5 ? 1 : 0; }); check(m.ons == 1 && m.on <= 602, "one missed frame: 10 s, then off"); }
        { M m; m.run(600, [](int i, bool up) { return !up && i % 60 == 0 ? 1 : 0; }); check(m.on > 0.97 * m.frames && m.h.holdS() == 120, "missed whenever the clock is down: held but for the tests"); }
        { M m; m.run(1800, [](int i, bool) { return i % 90 == 0 ? 1 : 0; }); check(m.noHelps >= 8 && m.on < 0.07 * m.frames && m.h.awayS() == 240, "missed with the clock up too: a few tries only"); }
        { M m; m.run(1, [](int i, bool) { return i == 5 ? 1 : 0; }); check(m.h.on() && m.h.stop() && !m.h.on() && !m.h.stop(), "a pause lets go once"); }
    }
    std::printf("%d checks, %d failed\n", checks, fails);
    return fails ? 1 : 0;
}
