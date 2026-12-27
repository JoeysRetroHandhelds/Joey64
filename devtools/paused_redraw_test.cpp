// Checks app/src/main/cpp/paused_redraw.h (which frame's picture a paused game shows after a texture pack change). Runs on a PC:
//   g++ -std=c++17 -O1 -I app/src/main/cpp devtools/paused_redraw_test.cpp -o paused_redraw_test && ./paused_redraw_test
// Exit code 0 when every check passes.
#include <cstdio>
#include <functional>
#include <vector>
#include "paused_redraw.h"
#include "wide_words.h"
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

// The host around the rounds, with the renderer's few images handed out in turn: a picture stays only until its image is used again.
struct Screen {
    int every = 3, first = 3;          // the game: a new picture every [every] frames
    int rounds = 3;                    // how many the textures take
    int cutRound = 0, cutAt = 0;       // that round is cut short after so many frames, for good
    int lost = 0;                      // from that round on no picture comes
    bool never = false;                // the change is never taken in
    int images[3] = {}, next = 0;
    int* image = nullptr;              // the host's picture: what drawing it again shows
    int noCopy = 0, noShow = 0;        // the copy, or the repaint, that fails (counted from 1)
    int kept = 0, shown = 0, copies = 0, shows = 0;
    int n = 0, at = 0;
    bool in = false, cut = false, over = false;
    void give(int frame) { image = &images[next++ % 3]; *image = frame; }
    Screen() { give(-1); shown = -1; } // the picture from before the pause
    bool goOn() { return !cut; }
    bool inTime() { return n < 50; }
    bool taken() { return in; }
    void begin() { ++n; at = 0; }
    bool frame(bool& picture) {
        ++at;
        if (at >= first && (at - first) % every == 0 && !(lost && n >= lost)) { give(at); picture = true; if (!never) in = true; }
        if (n == cutRound && at == cutAt) cut = true;
        return true;
    }
    void end() {}
    bool back() { return !over; }
    bool show() { if (++shows == noShow) return false; shown = *image; return true; }
    bool waiting() { return n < rounds; }
    void rest() {}
    bool keep() { if (++copies == noCopy) { kept = -99; return false; } kept = *image; return true; }
    void putBack() { static int copy; copy = kept; image = &copy; }
    int beside() { return 0; }
    void besideBack(int) {}
    int again() { return *image; }     // the Picture panel, or the window back
};

// The same with a widescreen change that waits (wide_words.h, ChangeWait) on an old address: the frames unseen count too, and
// the core's signal, which isn't in the state, stays as the last of them left it.
struct Wide : Screen {
    ChangeWait wait;
    bool signal = false;
    int turnsAt = 0;                   // the signal turns in that frame of every round
    std::vector<std::vector<int>> did; // per round and frame: 0 waits, 1 the wide words, 2 the game's own
    int step() {
        const bool own = wait.towards(signal);
        if (wait.hold(false, true)) return 0;
        wait.done();
        return own ? 2 : 1;
    }
    void begin() { Screen::begin(); did.push_back({}); }
    bool frame(bool& picture) {
        did.back().push_back(step());
        const bool ok = Screen::frame(picture);
        if (at == turnsAt) signal = !signal;
        return ok;
    }
    ChangeWait beside() { return wait.kept(signal); }
    void besideBack(const ChangeWait& was) { wait = was; }
};

int main() {
    { // as it goes: frame 6 each time, and drawn again it is the same; one round copies once
        Screen s; PausedRedraw r; const PausedRounds e = pausedRounds(r, s);
        CHECK(e.pictures == 3); CHECK(s.shown == 6); CHECK(s.again() == 6); CHECK(s.copies == 3); CHECK(!e.waiting);
        Screen o; o.rounds = 1; PausedRedraw q; pausedRounds(q, o); CHECK(o.shown == 6); CHECK(o.again() == 6); CHECK(o.copies == 1);
    }
    for (int every = 1; every <= 5; ++every) for (int round = 1; round <= 3; ++round) for (int at = 1; at <= 12; ++at) {
        // cut short anywhere in any round: drawn again, it is what was on screen, though the round gave other pictures
        Screen s; s.every = s.first = every; s.rounds = 4; s.cutRound = round; s.cutAt = at;
        PausedRedraw r; pausedRounds(r, s);
        CHECK(s.again() == s.shown); CHECK(s.shown == (round == 1 && at < 2 * every ? -1 : 2 * every));
    }
    { // the case from the review: frame 6 shown, the next round gives 3 and is cut at 4
        Screen s; s.cutRound = 2; s.cutAt = 4; PausedRedraw r; const PausedRounds e = pausedRounds(r, s);
        CHECK(e.pictures == 1); CHECK(s.shown == 6); CHECK(s.again() == 6);
    }
    for (int cut = 0; cut <= 12; ++cut) { // no copy: no frame is run after that, so drawn again it is what is on screen
        Screen s; s.noCopy = 1; s.cutRound = 1; s.cutAt = cut; PausedRedraw r; const PausedRounds e = pausedRounds(r, s);
        CHECK(!e.copied); CHECK(!e.frames); CHECK(s.shown == -1); CHECK(s.again() == -1);
        Screen l; l.noCopy = 2; l.cutRound = 2; l.cutAt = cut; PausedRedraw q; const PausedRounds f = pausedRounds(q, l);
        CHECK(!f.copied); CHECK(f.frames == 6); CHECK(l.shown == 6); CHECK(l.again() == 6);
    }
    for (int show = 1; show <= 3; ++show) { // a finished picture that didn't get on screen: it ends there, and it is the one drawn next
        Screen s; s.noShow = show; PausedRedraw r; const PausedRounds e = pausedRounds(r, s);
        CHECK(!e.shown); CHECK(e.pictures == show - 1); CHECK(e.frames == 6 * show); CHECK(s.again() == 6); CHECK(s.copies == show);
    }
    { // never taken in: frames ran and gave the old pack's pictures, the one from before the pause stays. No picture later: the same
        Screen s; s.never = true; PausedRedraw r; const PausedRounds e = pausedRounds(r, s);
        CHECK(!e.pictures); CHECK(s.shown == -1); CHECK(s.again() == -1);
        Screen l; l.lost = 2; PausedRedraw q; pausedRounds(q, l); CHECK(l.shown == 6); CHECK(l.again() == 6);
    }
    { // the state didn't go back: it ends there, nothing shown
        Screen s; s.over = true; PausedRedraw r; const PausedRounds e = pausedRounds(r, s);
        CHECK(!e.back); CHECK(!e.pictures); CHECK(s.shown == -1); CHECK(s.again() == -1);
    }
    for (int old : {0, 30, 55, 57, 59, 60}) for (bool own : {false, true}) for (int turnsAt = 0; turnsAt <= 6; ++turnsAt)
        for (int cut = 0; cut <= 6; ++cut) {
            // a widescreen change waits: every round does what the first did, frame by frame, and then the game does too, though
            // the signal turned unseen or a round was cut short
            Wide s; s.rounds = 4; s.turnsAt = turnsAt; s.signal = s.wait.own = own; s.wait.frames = 70; s.wait.old = old;
            s.cutRound = cut ? 3 : 0; s.cutAt = cut;
            Wide game = s; std::vector<int> plays; // the game itself from here, no redraw
            for (int f = 1; f <= 6; ++f) { plays.push_back(game.step()); if (f == turnsAt) game.signal = !game.signal; }
            PausedRedraw r; pausedRounds(r, s);
            CHECK(s.did.size() == (cut ? 3u : 4u));
            for (size_t i = 0; i < s.did.size(); ++i) {
                CHECK(s.did[i].size() == (i == 2 && cut ? (size_t)cut : 6u));
                // the frame after a turn asks the core again, and the core's signal is the unseen frames' until it draws
                const size_t same = turnsAt && i ? 1 : s.did[i].size();
                for (size_t f = 0; f < same; ++f) CHECK(s.did[i][f] == plays[f]);
            }
            CHECK(s.wait.old == old); CHECK(s.wait.frames == 70); CHECK(s.wait.own == own);
            // another pack picked in the same pause: still the signal from before the first
            CHECK(s.wait.kept(!own).said == own);
            CHECK(s.step() == plays[0]);
        }
    { // the case from the review: 59 of the 60, and the first frame of every round waits, as the game's own next frame does
        Wide s; s.every = s.first = 1; s.rounds = 3; s.wait.frames = s.wait.old = 59; PausedRedraw r; pausedRounds(r, s);
        CHECK(s.did.size() == 3); for (const auto& d : s.did) CHECK(d[0] == 0);
        CHECK(s.wait.old == 59); CHECK(s.step() == 0); CHECK(s.step() == 1);
    }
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
