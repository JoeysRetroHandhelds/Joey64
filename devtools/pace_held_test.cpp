// Checks app/src/main/cpp/pace_held.h (when timed pacing aims from now again). Runs on a PC:
//   g++ -std=c++17 -O1 -I app/src/main/cpp devtools/pace_held_test.cpp -o pace_held_test && ./pace_held_test
// Exit code 0 when every check passes.
#include <cstdio>
#include "pace_held.h"
static int bad = 0;
#define CHECK(x) do { if (!(x)) { printf("FAILED line %d: %s\n", __LINE__, #x); ++bad; } } while (0)
int main() {
    { pace::Held h; CHECK(!h.add(true, 0, -12, 8.3)); CHECK(!h.add(false, 0, 21.5, 8.3)); CHECK(!h.add(false, 10.1, 21.3, 8.3)); CHECK(h.add(false, 13.2, 21.0, 8.3)); CHECK(!h.add(false, 13, 20, 8.3)); } // F-Zero X after a state load
    { pace::Held h; for (int i = 0; i < 100; ++i) CHECK(!h.add(false, 0, 20, 8.3)); }     // nothing holds it: it is catching up, or too slow
    { pace::Held h; for (int i = 0; i < 100; ++i) CHECK(!h.add(i & 1, 13, 20, 8.3)); }    // it sleeps in between: on its slots
    { pace::Held h; for (int i = 0; i < 100; ++i) CHECK(!h.add(false, 13, 8.2, 8.3)); }   // held, but less than half a refresh late
    { pace::Held h; for (int i = 0; i < 100; ++i) CHECK(!h.add(false, 13, 20, 8.3, 0)); } // switched off
    printf(bad ? "%d failed\n" : "all passed\n", bad);
    return bad != 0;
}
