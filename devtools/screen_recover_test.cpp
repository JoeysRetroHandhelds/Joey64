// Checks app/src/main/cpp/screen_recover.h (after a screen call that failed). No device needed:
//   g++ -std=c++17 -O1 -I app/src/main/cpp devtools/screen_recover_test.cpp -o screen_recover_test && ./screen_recover_test
// Exit code 0 when every check passes.
#include "screen_recover.h"
#include <cstdio>

static int fails = 0, checks = 0;
static void check(bool ok, const char* name) {
    ++checks;
    if (!ok) ++fails;
    std::printf("%s %s\n", ok ? "ok  " : "FAIL", name);
}

int main() {
    using namespace screenrecover;
    const int64_t ms = 1000000, s = 1000 * ms;
    {
        Backoff b;
        check(b.mayTry(0), "nothing failed: a swapchain may be made");
        check(b.failed(5 * s) && b.mayTry(5 * s), "the first failure: again at once");
        check(!b.failed(5 * s + 16 * ms) && !b.mayTry(5 * s + 200 * ms) && b.mayTry(5 * s + 266 * ms), "the second: after 0.25 s");
        check(b.failed(30 * s), "10 s without one: the next is a first one again");
    }
    {   // a short run of failures
        Backoff b;
        int64_t t = 0; int left = 7;
        while (left) { t += 16 * ms; if (b.mayTry(t)) { b.failed(t); --left; } }
        check(t < 2 * s, "seven in a row: under 2 s");
    }
    {   // a driver that fails every picture
        Backoff b;
        int64_t t = 0; int made = 0;
        for (; t < 60 * s; t += 16 * ms) if (b.mayTry(t)) { ++made; b.failed(t); }
        check(made >= 18 && made <= 26, "failing for a minute: about 22 tries, not 3,700");
    }
    check(forced(nullptr, 3, 7) == 7 && forced("", 3, 7) == 7, "no list");
    check(forced("3:-1/10-12:-13", 3, 0) == -1 && forced("3:-1/10-12:-13", 11, 0) == -13 && forced("3:-1/10-12:-13", 13, 0) == 0, "one call and a stretch");
    check(forced("x", 1, 5) == 5 && forced("3", 3, 5) == 5, "not a list");
    std::printf("%d checks, %d failed\n", checks, fails);
    return fails ? 1 : 0;
}
