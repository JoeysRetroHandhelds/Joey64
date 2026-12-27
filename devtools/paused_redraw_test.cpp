// Checks app/src/main/cpp/paused_redraw.h (which frame's picture a paused game shows after a texture pack change). Runs on a PC:
//   g++ -std=c++17 -O1 -I app/src/main/cpp devtools/paused_redraw_test.cpp -o paused_redraw_test && ./paused_redraw_test
// Exit code 0 when every check passes.
#include <cstdio>
#include <functional>
#include "paused_redraw.h"
static int bad = 0;
#define CHECK(x) do { if (!(x)) { printf("FAILED line %d: %s\n", __LINE__, #x); ++bad; } } while (0)

// A game with a new picture every [every] frames, the first at frame [first]. The renderer takes a change in at a new picture.
struct Game {
    int every, first;
    bool taken = false, went = false;  // the change is in; the state went back once
    std::function<bool(int)> lost = [](int) { return false; }; // frames whose picture doesn't come
    int shown = 0;                     // the frame of the last picture, as the screen would have it
    bool round(PausedRedraw& r, int cut = 1000) {
        r.start();
        int n = 0, last = 0;
        bool ok = true;
        while (r.goesOn(taken)) {
            if (n == cut) { ok = false; break; }
            ++n;
            const bool flip = n >= first && (n - first) % every == 0;
            const bool stale = went && n == 1 && !flip; // the picture from before the pause once more
            const bool picture = (flip && !lost(n)) || stale;
            r.ran(picture);
            if (picture) last = stale ? -1 : n;
            if (flip) taken = true;
        }
        went = true;
        const bool show = r.end(ok);
        if (show) shown = last;
        return show;
    }
};

int main() {
    for (int every = 1; every <= 8; ++every) for (int first = 1; first <= every; ++first) {
        // every game: each round shows the first one's picture, never one from before the change or the pause
        Game g{every, first}; PausedRedraw r;
        CHECK(g.round(r)); CHECK(g.shown == first + every); CHECK(r.at() == g.shown); CHECK(r.shown());
        for (int i = 0; i < 5; ++i) { g.shown = 0; CHECK(g.round(r)); CHECK(g.shown == first + every); CHECK(r.lastRound()); }
        // the change was in before the first round
        Game h{every, first, true}; PausedRedraw q;
        for (int i = 0; i < 5; ++i) { h.shown = 0; CHECK(h.round(q)); CHECK(h.shown == first); }
        // another pack asked for between two rounds: from the start again, and what is on screen isn't that pack's until it is
        g.taken = false; g.shown = 0; CHECK(g.round(r)); CHECK(g.shown == first + every); CHECK(r.shown());
        g.shown = 0; CHECK(g.round(r)); CHECK(g.shown == first + every);
    }
    { // a picture every three frames: frame 6 the first time, and not frame 3 after
        Game g{3, 3}; PausedRedraw r;
        CHECK(g.round(r)); CHECK(g.shown == 6); CHECK(g.round(r)); CHECK(g.shown == 6);
    }
    { // cut short, or no picture on the way: the one on screen stays, and the next round tries again
        Game g{3, 3}; PausedRedraw r;
        CHECK(g.round(r));
        g.shown = 0; CHECK(!g.round(r, 4)); CHECK(!g.shown); CHECK(r.shown()); CHECK(!r.lastRound());
        g.lost = [](int) { return true; }; CHECK(!g.round(r)); CHECK(!g.shown); CHECK(r.shown()); CHECK(!r.lastRound());
        g.lost = [](int n) { return n == 6; }; CHECK(g.round(r)); CHECK(g.shown == 3); CHECK(r.lastRound()); // what the screen has at frame 6 then
        g.lost = [](int) { return false; }; CHECK(g.round(r)); CHECK(g.shown == 6);
    }
    { // never taken in, or a game that shows nothing new: no picture, and the rounds end
        Game g{100, 100}; PausedRedraw r;
        CHECK(!g.round(r)); CHECK(!r.shown()); CHECK(!g.round(r)); CHECK(!r.shown());
        g.taken = true; CHECK(!g.round(r)); CHECK(!r.shown()); CHECK(!r.at());
    }
    printf(bad ? "paused_redraw: %d failed\n" : "paused_redraw: ok\n", bad);
    return bad != 0;
}
