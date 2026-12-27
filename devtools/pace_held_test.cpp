// Checks app/src/main/cpp/pace_held.h (when timed pacing aims from now again). Runs on a PC:
//   g++ -std=c++17 -O1 -I app/src/main/cpp devtools/pace_held_test.cpp -o pace_held_test && ./pace_held_test
// Exit code 0 when every check passes.
#include <cstdio>
#include <initializer_list>
#include "pace_held.h"
static int bad = 0;
#define CHECK(x) do { if (!(x)) { printf("FAILED line %d: %s\n", __LINE__, #x); ++bad; } } while (0)
int main() {
    { pace::Held h; CHECK(!h.add(true, 0, -12, 8.3)); CHECK(!h.add(false, 0, 21.5, 8.3)); CHECK(!h.add(false, 10.1, 21.3, 8.3)); CHECK(h.add(false, 13.2, 21.0, 8.3)); CHECK(!h.add(false, 13, 20, 8.3)); } // F-Zero X after a state load
    { pace::Held h; for (int i = 0; i < 100; ++i) CHECK(!h.add(false, 0, 20, 8.3)); }     // nothing holds it: it is catching up, or too slow
    { pace::Held h; for (int i = 0; i < 100; ++i) CHECK(!h.add(i & 1, 13, 20, 8.3)); }    // it sleeps in between: on its slots
    { pace::Held h; for (int i = 0; i < 100; ++i) CHECK(!h.add(false, 13, 8.2, 8.3)); }   // held, but less than half a refresh late
    { pace::Held h; for (int i = 0; i < 100; ++i) CHECK(!h.add(false, 13, 20, 8.3, 0)); } // switched off
    for (const double limit : {500.0 / 60, 500.0 / 120}) { // half a refresh at 60 and 120 Hz; late = 1 ms more than that
        const double late = limit + 1;
        { pace::Held h; CHECK(!h.add(false, 1, late, limit)); CHECK(h.add(false, 1, late, limit)); CHECK(!h.add(false, 1, late, limit)); } // two in a row, then from the start
        { pace::Held h; for (int i = 0; i < 10000; ++i) CHECK(!h.add(false, 1, 1, limit)); }                                              // always 1 ms late
        { pace::Held h; CHECK(!h.add(false, 1, late, limit)); for (int i = 0; i < 20; ++i) CHECK(!h.add(false, 1, 0, limit)); CHECK(!h.add(false, 1, late, limit)); CHECK(h.add(false, 1, late, limit)); } // on time in between
        { pace::Held h; CHECK(!h.add(false, 1, late, limit)); CHECK(!h.add(false, 1, limit, limit)); CHECK(!h.add(false, 1, late, limit)); }  // just on the limit in between
        { pace::Held h; CHECK(!h.add(false, 1, late, limit)); CHECK(!h.add(false, 0, late, limit)); CHECK(!h.add(false, 1, late, limit)); }   // not held in between
        { pace::Held h; CHECK(!h.add(false, 1, late, limit)); CHECK(!h.add(true, 1, late, limit)); CHECK(!h.add(false, 1, late, limit)); }    // slept in between
        { pace::Held h; CHECK(!h.add(false, 1, late, limit, 0)); CHECK(!h.add(false, 1, late, limit)); CHECK(h.add(false, 1, late, limit)); } // off, then on
        { pace::Held h; CHECK(!h.add(false, 1, late, limit)); CHECK(!h.add(false, 1, late, limit, 0)); CHECK(!h.add(false, 1, late, limit)); } // on, off, on
    }
    printf(bad ? "%d failed\n" : "all passed\n", bad);
    return bad != 0;
}
