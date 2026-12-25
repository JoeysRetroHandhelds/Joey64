// rumble_hold.h without a device: c++ -std=c++17 -I app/src/main/cpp devtools/rumble_hold_test.cpp -o t && ./t
// The app's thread is played as it runs: it wakes a little after each change, and when a held motor is due to go off.
#include "rumble_hold.h"
#include <cstdio>
#include <vector>
struct Edge { int64_t t; bool on; };
struct Pulse { int64_t on, off; };
static int bad;
static void check(bool ok, const char* what) { printf("%s %s\n", ok ? "ok  " : "FAIL", what); if (!ok) ++bad; }
// [edges] from the game, the app's thread [late] us behind each: the pulses the app is told.
static std::vector<Pulse> play(const std::vector<Edge>& edges, int64_t late, int64_t end) {
    RumbleHold h; std::vector<Pulse> out; size_t i = 0; int64_t wake = -1, due = 0; int told = 0;
    for (int64_t t = 0; t < end; t += 100) {
        while (i < edges.size() && edges[i].t <= t) { h.set(0, edges[i].on, edges[i].t); ++i; if (wake < 0) wake = t + late; }
        if ((wake >= 0 && t >= wake) || (due && t >= due)) {
            wake = -1;
            if (!h.news(t)) { due = h.next(); continue; }
            const int m = h.tell(t);
            due = h.next();
            if ((m & 1) && !(told & 1)) out.push_back({t, end});
            if (!(m & 1) && (told & 1)) out.back().off = t;
            told = m;
        }
    }
    return out;
}
int main() {
    const int64_t F = 16700;
    std::vector<Edge> e;
    for (int i = 0; i < 20; ++i) { e.push_back({i * 5 * F, true}); e.push_back({i * 5 * F + 300, false}); }
    auto p = play(e, 1000, 110 * F);
    bool len = true; for (auto& x : p) len &= x.off - x.on >= RumbleHold::kHoldUs && x.off - x.on < RumbleHold::kHoldUs + 200;
    check(p.size() == 20 && len, "20 pulses over before the app's thread woke: 20 told, a frame long each");
    e.clear(); for (int i = 0; i < 20; ++i) { e.push_back({i * 5 * F, true}); e.push_back({i * 5 * F + 2 * F, false}); }
    p = play(e, 1000, 110 * F);
    len = true; for (auto& x : p) len &= x.off - x.on == 2 * F || (x.off - x.on > 2 * F - 200 && x.off - x.on < 2 * F + 200);
    check(p.size() == 20 && len, "2 frames on, 3 off (Smash): 20 told, their length unchanged");
    e.clear(); for (int i = 0; i < 20; ++i) { e.push_back({i * 2 * F, true}); e.push_back({i * 2 * F + F, false}); }
    p = play(e, 500, 50 * F);
    bool gap = true; for (size_t i = 1; i < p.size(); ++i) gap &= p[i].on - p[i - 1].off > F - 1500;
    check(p.size() == 20 && gap, "a frame on, a frame off: 20 told, the rests still there");
    e.clear(); for (int i = 0; i < 20; ++i) { e.push_back({i * 2 * F, true}); e.push_back({i * 2 * F + 300, false}); }
    p = play(e, 500, 50 * F); gap = true; for (size_t i = 1; i < p.size(); ++i) gap &= p[i].on - p[i - 1].off > F - 1500;
    check(p.size() == 20 && gap, "short pulses every second frame: 20 told, apart");
    p = play({{0, true}, {F / 2, false}, {F / 2 + 100, true}, {90 * F, false}}, 1000, 100 * F);
    check(p.size() == 1 && p[0].off >= 90 * F, "on again while held: stays on until the game's end");
    // Resident Evil 2 as the RG477M logged it: a 14 ms pulse, off and on again within a millisecond, a 16 ms rest, the next
    e.clear(); for (int i = 0; i < 10; ++i) for (Edge x : {Edge{0, true}, {14000, false}, {14700, true}, {15000, false}}) e.push_back({i * 31000 + x.t, x.on});
    p = play(e, 1000, 40 * F); gap = true; for (size_t i = 1; i < p.size(); ++i) gap &= p[i].on - p[i - 1].off > 12000;
    check(p.size() == 10 && gap, "a pulse with a blip at its end: one pulse, the rest after it still there");
    e.clear(); for (int i = 0; i < 10; ++i) for (Edge x : {Edge{0, true}, {40000, false}, {42000, true}, {42200, false}}) e.push_back({i * 100000 + x.t, x.on});
    p = play(e, 500, 70 * F); gap = true; for (size_t i = 1; i < p.size(); ++i) gap &= p[i].on - p[i - 1].off < 2500 || p[i].on - p[i - 1].off > 30000;
    check(p.size() == 20 && gap, "a blip after the app was told off: told on its own");
    p = play({{0, true}}, 1000, 100 * F);
    check(p.size() == 1 && p[0].off == 100 * F, "left on: stays on");
    RumbleHold h; h.set(2, true, 0); h.set(7, true, 0); check(h.news(0) && h.tell(0) == 4 && !h.news(1), "player 3's motor alone, a wrong port ignored");
    h.set(2, false, 90); h.set(0, true, 90); h.set(0, false, 100); check(h.tell(100) == 5 && h.tell(RumbleHold::kHoldUs) == 1 && h.tell(RumbleHold::kHoldUs + 100) == 0, "two motors held, each its own time");
    printf("%s\n", bad ? "FAILED" : "all right"); return bad;
}
