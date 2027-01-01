// PC test for app/src/main/cpp/tap_hold.h. Build and run: zig c++ -std=c++17 -O1 devtools/tap_hold_test.cpp -o t && ./t
#include "../app/src/main/cpp/tap_hold.h"
#include <cstdio>
#include <cstdlib>
#include <vector>

static int fails = 0, checks = 0;
#define CHECK(e) do { ++checks; if (!(e)) { ++fails; printf("FAIL line %d: %s\n", __LINE__, #e); } } while (0)

// The logic before 2026-12-24, one button.
struct Old {
    int hold = 0;
    bool poll(bool tap, bool forget, bool down, int minPress) {
        if (tap) hold = down ? minPress : 4;
        if (forget) hold = 0;
        bool held = hold > 0;
        if (held) --hold;
        return down || held;
    }
};
struct Ev { double t; bool down; };
struct Run { std::vector<bool> shown; int presses = 0; };

// One button's presses and releases against polls every [period] ms from [phase]; the app's or the old logic.
static Run play(const std::vector<Ev>& ev, double period, double phase, int minPress, bool again, bool old) {
    TapHold h; TapEdges e; Old o; Run r; size_t k = 0; int b = 0; bool was = false;
    for (double t = phase; t < ev.back().t + 12 * period; t += period) {
        for (; k < ev.size() && ev[k].t <= t; ++k) { int m = ev[k].down ? 1 : 0; e.change(m, (int64_t)(1000 + ev[k].t)); b = m; }
        const auto [taps, forget, level, bo] = e.take();
        bool s = old ? o.poll(taps & 1, false, b & 1, minPress) : h.poll(taps, forget, level, bo, minPress, again) & 1;
        r.shown.push_back(s); r.presses += s && !was; was = s;
    }
    return r;
}
static double rnd(double a, double b) { return a + (b - a) * rand() / RAND_MAX; }

int main() {
    srand(1);
    {
        TapHold h;
        TapEdges e;
        auto poll = [&]() {
            auto s = e.take();
            return h.poll(s.taps, s.forget, s.down, s.bounced, 2, true);
        };
        CHECK(poll() == 0);
        CHECK(e.change(3, 100) == 3);
        for (int i = 0; i < 5; ++i) CHECK(poll() == 3);
        e.change(0, 200);
        CHECK(poll() == 0);
        e.change(3, 240);
        e.change(0, 245);
        e.forget(2);
        CHECK(poll() == 1);
        e.forget(1);
        CHECK(poll() == 0);
        // Lever levels follow the latest detent while momentary buttons keep their hold.
        e.change(0x11, 300, 0x200f);
        CHECK(poll() == 0x11);
        e.change(0x20, 301, 0x200f);
        CHECK(poll() == 0x21);
        CHECK(poll() == 0x20);
    }
    // Single presses, and presses far enough apart: exactly as before, any length, any poll rate.
    for (int i = 0; i < 200000; ++i) {
        double period = rnd(14, 60), t = 0; int mp = 1 + rand() % 4; std::vector<Ev> ev;
        for (int n = 1 + rand() % 4; n--;) { t += 5.1 * period + 9; ev.push_back({t, true}); t += rnd(0.5, 200); ev.push_back({t, false}); }
        double ph = rnd(0, period); Run a = play(ev, period, ph, mp, true, false), b = play(ev, period, ph, mp, true, true);
        CHECK(a.shown == b.shown); CHECK(a.presses == (int)ev.size() / 2);
    }
    // Switched off: as before, whatever the presses.
    for (int i = 0; i < 100000; ++i) {
        double period = rnd(14, 60), t = 0; std::vector<Ev> ev;
        for (int n = 1 + rand() % 8; n--;) { t += rnd(0.2, 80); ev.push_back({t, true}); t += rnd(0.2, 80); ev.push_back({t, false}); }
        double ph = rnd(0, period); CHECK(play(ev, period, ph, 2, false, false).shown == play(ev, period, ph, 2, false, true).shown);
    }
    // Two fast taps are two presses; the first keeps at least one poll, the second its whole hold; at 60, 30 and 20 polls a second.
    const double hz[] = {60, 45, 30, 20}, hold[] = {10, 20, 30, 50}, gap[] = {10, 20, 30, 60};
    for (double z : hz) for (double h : hold) for (double g : gap) {
        int now = 0, before = 0, n = 2000;
        for (int i = 0; i < n; ++i) {
            std::vector<Ev> ev = {{20, true}, {20 + h, false}, {20 + h + g, true}, {20 + 2 * h + g, false}};
            double ph = rnd(0, 1000 / z); now += play(ev, 1000 / z, ph, 2, true, false).presses == 2; before += play(ev, 1000 / z, ph, 2, true, true).presses == 2;
        }
        printf("%2.0f polls/s, held %2.0f ms, %2.0f ms apart: two presses %5.1f%% (before %5.1f%%)\n", z, h, g, 100.0 * now / n, 100.0 * before / n);
        CHECK(now >= before);
        if (h + g >= 1000 / z) CHECK(now == n);
    }
    // A switch that bounces (releases under 8 ms) is one press; a real release among bounces still counts.
    for (int i = 0; i < 100000; ++i) {
        std::vector<Ev> ev; double t = 20; ev.push_back({t, true});
        for (int n = rand() % 4; n--;) { t += rnd(0.2, 6); ev.push_back({t, false}); t += rnd(0.2, 6); ev.push_back({t, true}); }
        t += rnd(1, 120); ev.push_back({t, false}); CHECK(play(ev, rnd(14, 60), rnd(0, 14), 2, true, false).presses == 1);
    }
    // Taken back (LidTouch), also while the second press waits; other buttons are left alone.
    { TapHold h; CHECK(h.poll(1, 0, 0, 0, 2, true) == 1); CHECK(h.poll(1, 0, 0, 0, 2, true) == 0); CHECK(h.poll(0, 1, 0, 0, 2, true) == 0); CHECK(h.poll(0, 0, 0, 0, 2, true) == 0); }
    { TapHold h; CHECK(h.poll(3, 0, 2, 0, 2, true) == 3); CHECK(h.poll(1, 0, 2, 0, 2, true) == 2); CHECK(h.poll(0, 0, 2, 0, 2, true) == 3); for (int i = 0; i < 3; ++i) CHECK(h.poll(0, 0, 2, 0, 2, true) == 3); CHECK(h.poll(0, 0, 2, 0, 2, true) == 2); }
    printf("%d checks, %d failed\n", checks, fails);
    return fails != 0;
}
