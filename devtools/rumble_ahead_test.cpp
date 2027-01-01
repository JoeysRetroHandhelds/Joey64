// rumble_ahead.h without a device: c++ -std=c++17 -I app/src/main/cpp devtools/rumble_ahead_test.cpp -o t && ./t
// A game that drives its motor frame by frame, run as libretro_host.cpp's frame loop does with both kinds of run-ahead: the
// app is told what it would be told without run-ahead. N64_RUNAHEAD's 1 to 4 frames, buttons that change now and then.
#include "rumble_ahead.h"
#include <cstdio>
#include <functional>
#include <string>
#include <vector>
static int bad, checks;
static void check(bool ok, const std::string& what) { ++checks; if (!ok) { ++bad; printf("FAIL %s\n", what.c_str()); } }

struct Game { // the core's rumble register goes with the state, and putting a state back tells the motor
    std::function<int(int frame, bool pressed)> plays; // bit 0: on at the frame's end; bit 1: a pulse inside the frame
    int frame = 0; bool reg = false;
};
struct Host {
    RumbleAhead ahead; uint16_t motor[4][2] = {}; std::vector<std::string> told; int real = 0; bool through = false;
    void set(int p, int m, uint16_t s) {
        if (ahead.waits() && !through) { ahead.set(p, m, s); return; }
        const bool was = motor[p][0] || motor[p][1]; motor[p][m] = s; const bool is = motor[p][0] || motor[p][1];
        if (is && !was) ahead.wentOn(p);
        if (is != was) told.push_back(std::to_string(real) + (is ? "+" : "-"));
    }
    void both(bool on) { set(2, 0, on ? 0xFFFF : 0); set(2, 1, on ? 0xFFFF : 0); }
    void run(Game& g, bool pressed) { const int w = g.plays(g.frame++, pressed); if (w & 2) { both(true); both(false); g.reg = false; }
        if ((w & 1) != g.reg || (w & 2)) { g.reg = w & 1; both(g.reg); } }
    void load(Game& g, const Game& s) { g.frame = s.frame; g.reg = s.reg; both(g.reg); }
};
static const int N = 400;
static bool button(int f) { return (f * 7919 / 13) % 5 < 2; }
static std::vector<std::string> plain(const Game& g0) { Game g = g0; Host h; for (int f = 0; f < N; ++f) { h.real = f; h.run(g, button(f)); } return h.told; }
static std::vector<std::string> standard(const Game& g0, int n, bool through = false) {
    Game g = g0; Host h; h.through = through;
    for (int f = 0; f < N; ++f) { h.real = f; h.run(g, button(f)); const Game s = g; h.ahead.begin(h.motor); for (int k = 0; k < n; ++k) h.run(g, button(f)); h.load(g, s); h.ahead.drop(); }
    return h.told;
}
// The motor after each real frame, against the game run with every press [n] frames early (what preemptive frames play), and pulses.
static void preemptive(const Game& g0, int n, const std::string& name) {
    Game g = g0; Host h; std::vector<Game> kept; std::vector<bool> held(N); size_t starts = 0;
    for (int f = 0; f < N; ++f) {
        h.real = f; kept.push_back(g); const bool b = button(f); held[f] = b;
        if (f && b != button(f - 1)) {
            const int from = std::max(0, f - n); h.ahead.begin(h.motor); h.load(g, kept[from]); h.ahead.stateBack();
            for (int k = from; k < f; ++k) { kept[k] = g; held[k] = b; h.run(g, b); }
            h.ahead.done((uint32_t)from, [&](int p, int m, uint16_t s) { h.set(p, m, s); });
            kept[f] = g;
        }
        h.ahead.frame((uint32_t)f); h.run(g, b);
        Game t = g0; Host q; for (int k = 0; k <= f; ++k) { q.real = k; q.run(t, held[k]); }
        check((h.motor[2][0] > 0) == (q.motor[2][0] > 0) && h.motor[2][0] == h.motor[2][1], name + ": the motor is as the game has it, frame " + std::to_string(f));
        starts = 0; for (auto& s : q.told) starts += s.back() == '+';
    }
    size_t mine = 0; for (auto& s : h.told) mine += s.back() == '+';
    check(!starts == !mine, name + ": pulses are felt when the game has any");
}
int main() {
    struct { const char* n; std::function<int(int, bool)> f; } games[] = {
        {"never", [](int, bool) { return 0; }}, {"always", [](int, bool) { return 1; }},
        {"1 frame of 3", [](int f, bool) { return f % 3 == 0 ? 1 : 0; }}, {"2 of 5 (Smash)", [](int f, bool) { return f % 5 < 2 ? 1 : 0; }},
        {"inside a frame, every 5th (Resident Evil 2)", [](int f, bool) { return f % 5 == 0 ? 2 : 0; }},
        {"while a button is held", [](int, bool b) { return b ? 1 : 0; }}, {"inside a frame while held", [](int f, bool b) { return b && f % 2 ? 2 : 0; }},
    };
    for (auto& t : games) {
        Game g; g.plays = t.f; const auto want = plain(g);
        for (int n = 1; n <= 4; ++n) {
            check(standard(g, n) == want, std::string(t.n) + ", standard " + std::to_string(n) + ": told what it is without run-ahead");
            preemptive(g, n, std::string(t.n) + ", preemptive " + std::to_string(n));
        }
    }
    { Game g; g.plays = games[2].f; check(standard(g, 1, true) != plain(g), "let through as before, the extra frames are told too"); }
    { // a press whose corrected frames hold a whole pulse: felt once
        Host h; h.ahead.begin(h.motor); h.both(false); h.ahead.stateBack(); h.both(true); h.both(false);
        h.ahead.done(10, [&](int p, int m, uint16_t s) { h.set(p, m, s); });
        check(h.told.size() == 2, "a pulse only the corrected frames have is felt");
        h.told.clear(); h.ahead.frame(12); h.both(true); h.both(false); h.told.clear();
        h.ahead.begin(h.motor); h.ahead.stateBack(); h.both(true); h.both(false); h.ahead.done(11, [&](int p, int m, uint16_t s) { h.set(p, m, s); });
        check(h.told.empty(), "one felt from those frames already isn't felt twice"); }
    { // the state didn't go back: the game goes on from the extra frame, so its motor counts
        Host h; h.ahead.begin(h.motor); h.both(true); h.ahead.stay([&](int p, int m, uint16_t s) { h.set(p, m, s); });
        check(h.motor[2][0] && h.motor[2][1] && h.told.size() == 1, "extra frames that stay keep their motor"); }
    { // the same with a whole pulse in the extra frame, long after one the player felt: another pulse
        Host h; h.ahead.frame(1); h.both(true); h.both(false); h.told.clear();
        h.ahead.frame(300); h.ahead.begin(h.motor); h.both(true); h.both(false); h.ahead.stay([&](int p, int m, uint16_t s) { h.set(p, m, s); });
        check(h.told.size() == 2, "a pulse in extra frames that stay is felt, whatever was felt before"); }
    {
        Host h;
        auto give = [&](int p, int m, uint16_t s) { h.set(p, m, s); };
        h.ahead.frame(12);
        h.both(true);
        h.both(false);
        h.told.clear();
        h.ahead.begin(h.motor);
        h.ahead.stateBack();
        h.both(true);
        h.both(false);
        check(h.told.empty(), "replayed pulse waits");
        h.ahead.done(10, give);
        check(h.told.empty(), "rollback does not repeat a pulse already felt");
        h.ahead.begin(h.motor);
        h.ahead.stateBack();
        h.both(true);
        h.ahead.drop();
        check(h.told.empty() && !h.ahead.waits(), "refused rollback discards pending rumble");
        h.ahead.frame(15);
        h.ahead.begin(h.motor);
        h.ahead.stateBack();
        h.both(true);
        h.both(false);
        h.ahead.done(13, give);
        check(h.told.size() == 2, "newly predicted pulse is given once");
    }
    printf("%d checks, %d failed\n", checks, bad);
    return bad != 0;
}
