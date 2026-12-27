// g++ -std=c++17 -I app/src/main/cpp devtools/late_stop_test.cpp -o late_stop_test && ./late_stop_test
#include "late_stop.h"
#include <cstdio>

static int failed = 0, checks = 0;
static void is(LateStop::Left got, LateStop::Left want, const char* what) {
    ++checks;
    if (got != want) { ++failed; printf("FAILED %s: %d, not %d\n", what, got, want); }
}
static int64_t c(int64_t done, int running) { return done << 16 | running; }

int main() {
    using L = LateStop;
    { L s; s.begin(0, c(68, 0)); s.note(3000, c(68, 0));
      is(s.left(3000, false), L::Stuck, "no compile: stuck at once, as before");
      is(s.left(3000, true), L::Ended, "no compile, ended"); }
    { L s; s.begin(0, c(68, 1));
      for (int64_t t = 100; t <= 7000; t += 100) { s.note(t, c(68, 1)); is(s.left(t, false), L::Closing, "one long compile"); }
      s.note(7100, c(69, 0)); is(s.left(7100, false), L::Closing, "just done");
      s.note(10000, c(69, 0)); is(s.left(10000, false), L::Closing, "the core closes");
      s.note(10100, c(69, 0)); is(s.left(10100, false), L::Stuck, "done for 3 s and still there");
      is(s.left(10100, true), L::Ended, "ended"); }
    { L s; s.begin(0, c(5, 0)); s.note(2900, c(6, 0));
      is(s.left(3000, false), L::Closing, "a compile seen only by its count"); }
    { L s; s.begin(0, c(5, 1)); s.note(100, c(6, 0)); s.note(3000, c(6, 0));
      is(s.left(3000, false), L::Closing, "2.9 s after the last");
      is(s.left(3100, false), L::Stuck, "3 s after the last"); }
    { L s; s.begin(1000, c(5, 1));
      for (int64_t t = 1100; t < 31000; t += 100) { s.note(t, c(5, 1)); is(s.left(t, false), L::Closing, "within the limit"); }
      s.note(31000, c(5, 1)); is(s.left(31000, false), L::Stuck, "a driver that never comes back"); }
    { L s; s.begin(0, -1); s.note(3000, -1); is(s.left(3000, false), L::Stuck, "an older core"); }
    { L s; s.begin(0, c(5, 1)); s.note(100, c(5, 1)); s.begin(50000, c(9, 0));
      is(s.left(53000, false), L::Stuck, "the next quit starts anew"); }
    printf("late_stop: %d checks, %d failed\n", checks, failed);
    return failed != 0;
}
