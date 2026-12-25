// g++ -std=c++17 -Wall -o clock_test devtools/framegen_clock_test.cpp && ./clock_test
#include "../app/src/main/cpp/framegen_clock.h"
#include <cassert>
#include <cstdio>
using C = FramegenClock;
static int run(C& c, int n, double speed, bool on = true, bool hot = false) { int steps = 0; for (int i = 0; i < n; i++) steps += c.second(on, hot, speed) != C::Keep; return steps; }
int main() {
    { C c; run(c, 3600, 1.0); assert(!c.holds && c.onS == 3600); }                                        // full speed: never
    { C c; run(c, 3600, 0.8, false); assert(!c.holds && !c.onS); }                                        // interpolation off: never
    { C c; run(c, 600, 0.8, true, true); assert(!c.holds); }                                              // hot: never
    { C c; run(c, 2, 0.5); assert(!c.held); run(c, 1, 0.88); assert(c.held); }                            // far behind: the first second after the start
    { C c; run(c, 3, 1); run(c, 1, 0.95); assert(!c.held); run(c, 1, 0.95); assert(c.held); }             // a little behind: two in a row
    { C c; run(c, 3, 1); for (int i = 0; i < 200; i++) { c.second(true, false, 0.96); run(c, 7, 1); } assert(!c.holds); } // one slow second now and then: never
    { C c; run(c, 3, 0.8); run(c, 29, 1); assert(c.held); assert(c.second(true, false, 1) == C::LetGo && !c.held); // kept up for 30 s: let go
      run(c, 1, 0.96); assert(c.held && c.holdS == 120); run(c, 120, 1); assert(!c.held);                 // behind again: at once, for longer
      run(c, 1, 0.96); assert(c.holdS == 480); run(c, 480, 1); run(c, 1, 0.96); assert(c.holdS == 480);
      run(c, 480, 1); assert(!c.held); run(c, 61, 1); run(c, 2, 0.95); assert(c.held && c.holdS == 30); }  // long after: starts over
    { C c; run(c, 3, 0.8); assert(c.held && c.second(true, true, 1) == C::LetGo); }                       // hot, off, paused: let go at once
    { C c; run(c, 3, 0.8); assert(c.second(false, false, 1) == C::LetGo && !c.held); }
    { C c; run(c, 3, 0.8); assert(c.drop() == C::LetGo && !c.held && c.drop() == C::Keep); }
    { C c; run(c, 3, 0.8); run(c, 50, 0.95); assert(c.held && c.heldS == 50); run(c, 20, -1); assert(c.held); } // still behind, or not measured: stays
    { C c; run(c, 3, 1); run(c, 20, 0.983); assert(c.held && c.holds == 1); run(c, 30, 1); assert(!c.held);        // 59.0 of 60 for good: held
      run(c, 10, 0.983); assert(c.held && c.holdS == 120); }                                              // and again, for longer
    { C c; run(c, 3600, 0.995); assert(!c.holds); }                                                        // 59.7: never
    { C c; run(c, 2, 1); int n = 0; while (!c.held && n < 60) { c.second(true, false, n % 3 ? 1.0 : 0.96); n++; } assert(c.held && n == 10); } // 98.6% in bursts: in ten seconds
    { C c; run(c, 60, 1); run(c, 1, 0.91); run(c, 60, 1); assert(!c.holds); }                              // one hitch: never
    { C c; run(c, 60, 1); run(c, 3, 0.98); run(c, 60, 1); assert(!c.holds); }                              // three slow seconds that end: never
    { C c; run(c, 3, 1); for (int i = 0; i < 300; i++) { run(c, 1, 0.976); run(c, 9, 1); } assert(!c.holds); } // one slow second in ten: never
    puts("ok");
}
