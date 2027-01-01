// g++ -std=c++17 -Wall -o hold_test devtools/framegen_hold_test.cpp && ./hold_test
#include "../app/src/main/cpp/framegen_hold.h"
#include <cassert>
#include <cstdio>
#include <initializer_list>
int main() {
    auto run = [](FramegenHold& h, int n, auto f) { for (int i = 0; i < n; i++) { auto [r, e] = f(i); h.picture(r, e); } };
    struct P { unsigned r; bool e; };
    { FramegenHold h; run(h, 600, [](int) { return P{2, true}; }); assert(!h.hold && !h.switches); }               // SM64: early
    { FramegenHold h; run(h, 31, [](int) { return P{2, false}; }); assert(!h.hold); run(h, 1, [](int) { return P{2, false}; }); assert(h.hold && h.switches == 1);
      run(h, 600, [](int) { return P{2, false}; }); assert(h.hold && h.switches == 1);                              // Paper Mario: hold, stays
      run(h, 64, [](int) { return P{2, true}; }); assert(!h.hold && h.switches == 2); }                             // early again: back
    { FramegenHold h; run(h, 600, [](int) { return P{1, false}; }); assert(!h.hold && !h.switches); }               // 60 fps: no refresh to fill
    { FramegenHold h; run(h, 3000, [](int i) { return P{i % 5 ? 1u : 2u, false}; }); assert(!h.hold && !h.switches); } // GoldenEye: mostly 60
    // 20 and 60 fps in turns: one switch, not one a turn
    { FramegenHold h; run(h, 3000, [](int i) { return P{i % 200 < 100 ? 3u : 1u, false}; }); assert(h.hold && h.switches == 1); }
    // a slow scene, then GoldenEye's mix: the hold ends, once
    { FramegenHold h; run(h, 100, [](int) { return P{3, false}; }); assert(h.hold); run(h, 1000, [](int i) { return P{i % 5 ? 1u : 2u, true}; }); assert(!h.hold && h.switches == 2); }
    { FramegenHold h; run(h, 3000, [](int i) { return P{2, i % 10 < 3}; }); assert(h.hold && h.switches == 1); }    // Tsumi with LS, a third early: hold, once
    { FramegenHold h; run(h, 3000, [](int i) { return P{2, i % 2 == 0}; }); assert(h.hold && h.switches == 1); }    // half early: hold, once
    { FramegenHold h; run(h, 3000, [](int i) { return P{2, i % 5 != 0}; }); assert(!h.hold && !h.switches); }       // four of five early: no hold
    { FramegenHold h; run(h, 40, [](int) { return P{30, false}; }); assert(!h.hold); }                              // loading screens
    // Off in a game it cannot fill. A game: refreshes each picture is up, and how many generated ones came in that time.
    auto play = [](FramegenFill& f, unsigned& r, unsigned& g, int pics, unsigned per, auto game) {
        for (int i = 0; i < pics; i++) { auto [up, gen] = game(i); for (unsigned k = 0; k + 1 < up; k++) f.refresh(per, r, g); r++; g += gen; f.refresh(per, r, g); } };
    struct Q { unsigned up, gen; };
    { FramegenFill f; unsigned r = 0, g = 0;
      play(f, r, g, 250, 1, [](int) { return Q{2, 0}; }); // still validating
      play(f, r, g, 200, 1, [](int) { return Q{2, 1}; }); assert(!f.off && !f.bad && !f.tries); }
    { FramegenFill f; unsigned r = 0, g = 0;
      play(f, r, g, 250, 1, [](int) { return Q{2, 0}; });
      play(f, r, g, 200, 1, [](int i) { return Q{2, unsigned(i % 30 == 0)}; }); assert(f.off); }
    { FramegenFill f; unsigned r = 0, g = 0; play(f, r, g, 3000, 1, [](int) { return Q{2, 1}; }); assert(!f.off && !f.tries); }                 // filled
    { FramegenFill f; unsigned r = 0, g = 0; play(f, r, g, 3000, 2, [](int) { return Q{3, 5}; }); assert(!f.off && !f.tries); }                 // 20 fps at 120
    { FramegenFill f; unsigned r = 0, g = 0; play(f, r, g, 6000, 1, [](int) { return Q{1, 0}; }); assert(!f.off && !f.tries); }                 // 60 fps: nothing to judge
    { FramegenFill f; unsigned r = 0, g = 0; play(f, r, g, 3000, 1, [](int i) { return Q{2, i % 5 < 3 ? 1u : 0u}; }); assert(!f.off); }         // 3 of 5 filled: stays
    { FramegenFill f; unsigned r = 0, g = 0; play(f, r, g, 200, 1, [](int) { return Q{2, 0}; }); play(f, r, g, 3000, 1, [](int) { return Q{2, 1}; }); assert(!f.off && !f.tries); } // a slow start
    { FramegenFill f; unsigned r = 0, g = 0; play(f, r, g, 60, 1, [](int) { return Q{40, 0}; }); assert(!f.off); }                              // loading screens
    { FramegenFill f; unsigned r = 0, g = 0; play(f, r, g, 310, 1, [](int) { return Q{2, 0}; }); assert(f.off && f.tries == 1);                 // not filled: off in 10 s
      play(f, r, g, 1700, 1, [](int) { return Q{2, 0}; }); assert(f.off);                                                                       // still waiting
      play(f, r, g, 200, 1, [](int) { return Q{2, 0}; }); assert(!f.off);                                                                       // a minute on: a new try
      play(f, r, g, 200, 1, [](int) { return Q{2, 1}; }); assert(!f.off && !f.tries); }                                                         // which works
    { FramegenFill f; unsigned r = 0, g = 0; play(f, r, g, 40000, 1, [](int i) { return Q{i % 4 ? 1u : 2u, 0}; }); assert(f.off && f.tries == 1); } // GoldenEye, 48 fps: off, no more tries
    { FramegenFill f; unsigned r = 0, g = 0; for (int i = 0; i < 50; i++) { play(f, r, g, 100, 1, [](int) { return Q{2, 0}; }); f.skip(r, g); } assert(!f.off); } // short stretches do not count
    // The game itself too slow with it: off. ms: how long each frame takes, at 60 a second.
    auto pace = [](FramegenFill& f, int64_t& t, unsigned& r, unsigned& g, int n, double ms) {
        for (int i = 0; i < n; i++) { t += int64_t(ms * 1e6); if (i & 1) { r++; if (!f.off) g++; } if (!f.refresh(1, r, g)) f.paced(t, 60); } };
    { FramegenFill f; int64_t t = 1; unsigned r = 0, g = 0; pace(f, t, r, g, 6000, 16.7); assert(!f.off); pace(f, t, r, g, 110, 40); pace(f, t, r, g, 600, 16.7); assert(!f.off); } // one slow stretch
    { FramegenFill f; int64_t t = 1; unsigned r = 0, g = 0; pace(f, t, r, g, 6000, 17.0); assert(!f.off); }                                    // 2% slow: stays
    { FramegenFill f; int64_t t = 1; unsigned r = 0, g = 0; for (int i = 0; i < 40; i++) { pace(f, t, r, g, 100, 16.7); t += 400000000; } assert(!f.off); } // full speed, loading in between
    { FramegenFill f; int64_t t = 1; unsigned r = 0, g = 0; for (int i = 0; i < 40; i++) { pace(f, t, r, g, 100, 24); t += 400000000; } assert(f.off && f.behind); } // two thirds of its speed, loading in between
    // Far too slow with a longer frame now and then: off within 15 s, however often it comes.
    for (int every : {5, 10, 20, 29, 30, 31, 60}) for (int extra : {100, 160, 400, 1500}) {
        FramegenFill f; int64_t t = 1; unsigned r = 0, g = 0; double play = 0;
        for (int i = 1; i < 1000 && !f.off; i++) { if (i % every == 0) t += int64_t(extra) * 1000000; pace(f, t, r, g, 1, 107); play += 0.107; }
        assert(f.off && f.behind && play < 15); }
    { FramegenFill f; int64_t t = 1; unsigned r = 0, g = 0; pace(f, t, r, g, 700, 50); assert(f.off && f.behind);                              // a third of its speed
      pace(f, t, r, g, 28000, 16.7); assert(f.off); pace(f, t, r, g, 1500, 16.7); assert(!f.off);                                             // eight minutes on: one try
      pace(f, t, r, g, 700, 50); assert(f.off); pace(f, t, r, g, 90000, 16.7); assert(f.off); }                                               // slow again: stays off
    { FramegenFill f; int64_t t = 1; unsigned r = 0, g = 0; pace(f, t, r, g, 1300, 17.3); assert(!f.off);                                  // 57.8 of 60: not at once
      pace(f, t, r, g, 300, 17.3); assert(f.off && f.behind); }
    { FramegenFill f; int64_t t = 1; unsigned r = 0, g = 0; for (int i = 0; i < 9; i++) { pace(f, t, r, g, 360, 17.6); pace(f, t, r, g, 120, 16.7); } assert(f.off); } // a good stretch now and then
    { FramegenFill f; int64_t t = 1; unsigned r = 0, g = 0; for (int i = 0; i < 60; i++) { pace(f, t, r, g, 120, 17.6); pace(f, t, r, g, 240, 16.7); } assert(!f.off); } // slow a third of the time
    { FramegenFill f; int64_t t = 1; unsigned r = 0, g = 0; pace(f, t, r, g, 20000, 16.9); assert(!f.off); }                                 // 59.2: full speed
    { FramegenFill f; int64_t t = 1; unsigned r = 0, g = 0; pace(f, t, r, g, 60000, 22); assert(f.off && f.behinds == 1); }                   // slow without it too: no tries
    // At 120: 60 first, then off. How long each step takes at a given frame time, in seconds.
    for (double ms : {50.0, 33.4, 22.0, 18.4, 17.3}) {
        FramegenFill f; int64_t t = 1; unsigned r = 0, g = 0; double at[2] = {};
        for (int i = 0; i < 20000 && !f.off; i++) {
            const bool was = !f.down; f.two = was; pace(f, t, r, g, 1, ms);
            if (was && f.down) { at[0] = t / 1e9; assert(f.down == FramegenFill::Behind && !f.off); }
        }
        at[1] = t / 1e9; assert(f.off && f.behind && f.down == FramegenFill::Behind);
        printf("%.1f ms a frame: 60 after %.1f s, off after %.1f s\n", ms, at[0], at[1]);
        assert(at[1] < (ms > 17.5 ? 25 : 45));
    }
    { FramegenFill f; int64_t t = 1; unsigned r = 0, g = 0; f.two = true; pace(f, t, r, g, 120, 24); pace(f, t, r, g, 1200, 16.7); assert(!f.down && !f.off); } // one slow stretch
    { FramegenFill f; unsigned r = 0, g = 0; f.two = true; play(f, r, g, 400, 2, [](int) { return Q{2, 1}; }); assert(f.down == FramegenFill::Unfilled && !f.off); // a third filled at 120
      play(f, r, g, 3000, 1, [](int) { return Q{2, 1}; }); assert(!f.off); }                                                                 // all of it at 60
    // 57 of 60 a second: off within 14 s, down to 60 within 10, and a slow stretch of 10 s (6 at 120) that ends by itself changes nothing.
    for (bool two : {false, true}) {
        { FramegenFill f; f.two = two; int64_t t = 1; unsigned r = 0, g = 0; pace(f, t, r, g, two ? 550 : 780, 17.5); assert(two ? f.down == FramegenFill::Behind : f.off); }
        { FramegenFill f; f.two = two; int64_t t = 1; unsigned r = 0, g = 0; pace(f, t, r, g, two ? 330 : 550, 18.2); pace(f, t, r, g, 1200, 16.7); assert(!f.down && !f.off); }
    }
    { FramegenFill f; f.to60(FramegenFill::Waits); int64_t t = 1; unsigned r = 0, g = 0; pace(f, t, r, g, 1200, 50); assert(f.off && f.down == FramegenFill::Waits); }
    // 2.5 frames a second (an Adreno 613 at 4x): every frame is as long as a load, and still 60, then off, within 20 s.
    { FramegenFill f; int64_t t = 1; unsigned r = 0, g = 0; f.two = true; pace(f, t, r, g, 17, 400); assert(f.down == FramegenFill::Behind && !f.off); f.two = false; pace(f, t, r, g, 25, 400); assert(f.off && f.behind); assert(t < 20000000000); }
    { FramegenFill f; int64_t t = 1; unsigned r = 0, g = 0; for (int i = 0; i < 40; i++) { pace(f, t, r, g, 5, 400); pace(f, t, r, g, 200, 16.7); } assert(!f.off); } // five long loads now and then
    // A 30 fps game there: 516 ms for a drawn frame, 186 ms for the other.
    { FramegenFill f; int64_t t = 1; unsigned r = 0, g = 0; f.two = true; int n = 0;
      for (; n < 60 && !f.off; n++) { pace(f, t, r, g, 1, 516); pace(f, t, r, g, 1, 186); }
      assert(f.off && f.behind); printf("516 and 186 ms: off after %.1f s\n", t / 1e9); assert(t < 32000000000); }
    // The game draws 60 by itself (its 60 fps setting): 120 or nothing, never 60.
    { FramegenFill f; f.only120 = f.two = true; int64_t t = 1; unsigned r = 0, g = 0; pace(f, t, r, g, 1200, 22); assert(f.off && f.behind && !f.down); }
    { FramegenFill f; f.only120 = f.two = true; unsigned r = 0, g = 0; play(f, r, g, 700, 2, [](int) { return Q{1, 0}; }); assert(f.off && !f.behind && !f.down); }
    { FramegenFill f; f.only120 = f.two = true; unsigned r = 0, g = 0; play(f, r, g, 3000, 2, [](int) { return Q{1, 1}; }); assert(!f.off && !f.down); }
    // ... not filled there: tried again after a minute, then 2, 4, 8 and 8 when it still can't be, and a minute once it was filled.
    { FramegenFill f; f.only120 = f.two = true; unsigned r = 0, g = 0; int from = 0, n = 0; bool was = false; const int waits[] = {60, 120, 240, 480, 480};
      for (int i = 0; n < 5; i++) { play(f, r, g, 1, 2, [](int) { return Q{1, 0}; }); if (f.off != was) { if (f.off) from = i; else { const int s = (i - from) / 60; assert(s >= waits[n] - 1 && s <= waits[n] + 1); n++; } was = f.off; } assert(i < 200000); }
      play(f, r, g, 700, 2, [](int) { return Q{1, 1}; }); assert(!f.off && !f.tries); }
    // ... while off for that, a picture that stands still or loads isn't tried; off because the game fell behind stays off.
    { FramegenFill f; f.only120 = f.two = true; unsigned r = 0, g = 0; play(f, r, g, 700, 2, [](int) { return Q{1, 0}; }); assert(f.off); play(f, r, g, 200, 2, [](int) { return Q{40, 0}; }); assert(f.off); }
    { FramegenFill f; f.only120 = f.two = true; int64_t t = 1; unsigned r = 0, g = 0; pace(f, t, r, g, 1200, 22); assert(f.off && f.behind);
      for (int i = 0; i < 60000; i++) { t += 16700000; r++; if (!f.refresh(2, r, g)) f.paced(t, 60); } assert(f.off && f.behinds == 1); }
    { FramegenFill f; f.only120 = f.two = true; f.to60(FramegenFill::Waits); assert(f.off && f.behind && !f.down); }
    // The 60 fps setting and no second picture a refresh (the screen went to 60 Hz): nothing made, nothing judged, and it goes on where it was.
    { FramegenFill f; f.only120 = f.two = true; unsigned r = 0, g = 0; play(f, r, g, 250, 2, [](int) { return Q{1, 1}; }); assert(!f.idle(true, r, g));
      for (int i = 0; i < 72000; i++) { r++; assert(f.idle(false, r, g)); }                                       // 20 minutes
      assert(!f.off && !f.bad && !f.tries && !f.slots && !f.late);
      for (int i = 0; i < 3000; i++) { r++; g++; assert(!f.idle(true, r, g)); f.refresh(2, r, g); } assert(!f.off && !f.bad && f.good); }
    // off already (the game fell behind): the wait stands still too, and it stays off when the screen is back
    { FramegenFill f; f.only120 = f.two = true; unsigned r = 0, g = 0; f.tooHeavy(); const unsigned w = f.wait; for (int i = 0; i < 40000; i++) assert(f.idle(false, ++r, g)); assert(f.off && f.wait == w); }
    // any other game has its 60: never idle
    { FramegenFill f; f.two = true; assert(!f.idle(false, 5, 5) && !f.idle(true, 5, 5) && !f.lastReal); }
    // 120 not filled in the flat screens before a game (Tony Hawk's Pro Skater 2): down to 60, and 120 again within 12 s of the first level.
    auto live = [&](FramegenFill& f, unsigned& r, unsigned& g, int pics, auto game) { for (int i = 0; i < pics; i++) { f.two = !f.down; const bool two = f.two; play(f, r, g, 1, two ? 2 : 1, [&](int) { return game(two); }); } };
    { FramegenFill f; unsigned r = 0, g = 0; live(f, r, g, 900, [](bool) { return Q{2, 0}; }); assert(f.down == FramegenFill::Unfilled && f.off);
      live(f, r, g, 4000, [&](bool) { return f.off ? Q{2, 0} : Q{2, f.two ? 3u : 1u}; }); assert(!f.off && !f.down && f.tries120 == 1); }
    { FramegenFill f; unsigned r = 0, g = 0; live(f, r, g, 400, [](bool) { return Q{2, 0}; }); assert(f.down == FramegenFill::Unfilled && !f.off);
      live(f, r, g, 360, [](bool two) { return Q{2, two ? 3u : 1u}; }); assert(!f.down && f.tries120 == 1); }
    // ... a game that 60 fills and 120 never does: tried after 10 s, then 1, 2, 4, 8 and 8 minutes; one down for another reason, never.
    { FramegenFill f; unsigned r = 0, g = 0; int from = 0, n = 0; unsigned was = 0; const int waits[] = {10, 60, 120, 240, 480, 480};
      for (int i = 0; n < 6; i++) { live(f, r, g, 1, [](bool) { return Q{2, 1}; }); if (f.down != was) { if (f.down) from = i; else { const int s = (i - from) / 30; assert(s >= waits[n] - 1 && s <= waits[n] + 6); n++; } was = f.down; } assert(!f.off && i < 200000); } }
    for (auto why : {FramegenFill::Behind, FramegenFill::Waits}) { FramegenFill f; unsigned r = 0, g = 0; f.to60(why); live(f, r, g, 9000, [](bool) { return Q{2, 1}; }); assert(f.down == why && !f.tries120); }
    // A 60 fps game resumes moving after a static window. It must sustain the recovery.
    for (bool code : {false, true}) for (int tail : {0, 1, 59, 60, 79, 80, 90, 120}) for (bool sustained : {false, true}) {
        FramegenFill f; unsigned r = 0, g = 0; f.only120 = code; f.two = true;
        play(f, r, g, 300, 2, [](int) { return Q{1, 1}; });
        play(f, r, g, 300, 2, [](int) { return Q{1, 0}; });
        play(f, r, g, 300, 2, [tail](int i) { return Q{1, unsigned(i >= 300 - tail)}; });
        if (!code) { assert(f.down == FramegenFill::Unfilled); continue; }
        if (tail < 60) { assert(f.off); continue; }
        assert(!f.off && f.bad == 1);
        play(f, r, g, 300, 2, [sustained](int) { return Q{1, unsigned(sustained)}; });
        assert(f.off == !sustained);
    }
    // A weak window with some output is not an empty one. Recovery must be recent.
    for (bool empty : {false, true}) for (bool recent : {false, true}) {
        FramegenFill f; unsigned r = 0, g = 0; f.only120 = f.two = true;
        play(f, r, g, 300, 2, [](int) { return Q{1, 1}; });
        play(f, r, g, 300, 2, [empty](int i) { return Q{1, unsigned(!empty && i == 1)}; });
        play(f, r, g, 300, 2, [recent](int i) { return Q{1, unsigned(recent ? i >= 200 : i < 100)}; });
        assert(f.off == !(empty && recent));
    }
    // When a game picture lasts two VIs, there are three spare refreshes per picture.
    for (int made : {89, 90}) {
        FramegenFill f; unsigned r = 0, g = 0; f.only120 = f.two = true;
        play(f, r, g, 300, 2, [](int) { return Q{1, 1}; });
        play(f, r, g, 300, 2, [](int) { return Q{1, 0}; });
        play(f, r, g, 90, 2, [](int) { return Q{2, 0}; });
        play(f, r, g, 60, 2, [made](int i) { return Q{2, 1u + unsigned(i < made - 60)}; });
        assert(f.off == (made < 90));
    }
    puts("ok");
}
