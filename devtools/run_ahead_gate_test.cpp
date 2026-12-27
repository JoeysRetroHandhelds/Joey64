// run_ahead_gate.h without a device: c++ -std=c++17 -I app/src/main/cpp devtools/run_ahead_gate_test.cpp -o t && ./t
#include "run_ahead_gate.h"
#include <cstdio>
static int bad, checks;
static void check(bool ok, const char* what) { ++checks; if (!ok) { ++bad; printf("FAIL %s\n", what); } }
static std::string env(const char* k) { const char* v = getenv(k); return v ? v : "-"; }
int main() {
    const EnvList interp = {{"N64_INTERP", "1"}, {"N64_SWAP_INTERVAL", "2"}};
    for (int own = 0; own < 2; ++own) for (int voice = 0; voice < 2; ++voice) for (int ahead = 0; ahead < 2; ++ahead) for (int given = 0; given < 2; ++given) {
        unsetenv("N64_INTERP"); setenv("N64_SWAP_INTERVAL", "3", 1);
        if (ahead) setenv("N64_RUNAHEAD", "1", 1); else unsetenv("N64_RUNAHEAD");
        const bool off = runAheadGate(own, voice, given ? interp : EnvList{});
        check(off == (ahead && (own || voice)), "says that it turned run-ahead off");
        check(env("N64_RUNAHEAD") == (ahead && !off ? "1" : "-"), "run-ahead stays on only in a game that can have it");
        check(env("N64_INTERP") == (off && given ? "1" : "-"), "interpolation comes on only where run-ahead went off");
        check(env("N64_SWAP_INTERVAL") == (off && given ? "2" : "3"), "with its own pacing, and no other game's changes");
    }
    printf("%d checks, %d failed\n", checks, bad);
    return bad != 0;
}
