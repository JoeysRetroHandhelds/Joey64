// zig c++ -std=c++17 -I app/src/main/cpp devtools/long_frame_test.cpp -o long_frame_test
#include "long_frame.h"
#undef NDEBUG
#include <cassert>
#include <cstring>
#include <string>

using namespace longframe;

static std::string line(const Times& t) {
    char b[256];
    const int n = text(t, b, sizeof b);
    assert(n > 0 && n < (int)sizeof b);
    return b;
}
static double sum(const Parts& p) { return p.processor + p.gpu + p.slots + p.code + p.shaders + p.picture + p.saving + p.sound + p.other; }
static const char* why(const Times& t) {
    const Parts p = split(t);
    assert(std::fabs(sum(p) - std::max(t.work(), 0.0)) < 1e-9);
    assert(p.processor >= 0 && p.gpu >= 0 && p.slots >= 0 && p.code >= 0 && p.shaders >= 0 && p.picture >= 0 && p.saving >= 0 && p.sound >= 0 && p.other >= 0);
    return reason(p, t.work());
}
static bool is(const char* a, const char* b) { return !strcmp(a, b); }
static Times base() { Times t; t.loop = 210; t.pace = 10; t.cpu = 10; t.code = t.shaders = 0; return t; }

int main() {
    // Each kind by its own name.
    Times t = base(); t.cpu = 195; assert(is(why(t), "processor"));
    t = base(); t.gpu = 180; assert(is(why(t), "graphics chip"));
    t = base(); t.gpu = 185; t.slots = 180; assert(is(why(t), "pass slots") && split(t).gpu == 5); // part of the chip's waits, not on top
    // three pipelines built in play on the game's thread, at 4x: shaders, not the processor time they took
    t = Times(); t.loop = 588; t.cpu = 583; t.gpu = 2; t.code = 0; t.shaders = 581;
    assert(is(why(t), "preparing shaders") && split(t).shaders == 581 && split(t).processor == 2);
    t.cpu = 9; assert(is(why(t), "preparing shaders") && split(t).shaders == 581); // waited for while a worker built them
    t = base(); t.gpu = 185; t.slots = 0; assert(is(why(t), "graphics chip"));
    t = base(); t.gpu = 50; t.slots = 120; assert(split(t).slots == 50 && split(t).gpu == 0);
    t = base(); t.cpu = 190; t.code = 180; assert(is(why(t), "preparing code"));
    t = base(); t.cpu = 190; t.shaders = 180; assert(is(why(t), "preparing shaders"));
    t = base(); t.picture = 180; assert(is(why(t), "showing the picture"));
    t = base(); t.saving = 180; assert(is(why(t), "saving"));
    t = base(); t.sound = 180; assert(is(why(t), "sound"));
    t = base(); assert(is(why(t), "something else")); // waited, and nothing says on what
    t = base(); t.cpu = 70; t.gpu = 65; t.picture = 60; assert(is(why(t), "several things"));

    // Pipelines another thread built while this one waited for the graphics chip: shaders, not counted twice.
    t = base(); t.gpu = 185; t.otherShaders = 170;
    assert(is(why(t), "preparing shaders"));
    assert(split(t).shaders == 170 && split(t).gpu == 15);
    // Built while this thread worked on: not what it waited for.
    t = base(); t.cpu = 200; t.otherShaders = 170;
    assert(is(why(t), "processor") && split(t).shaders == 0);
    // Counters that overlap or run past the frame never make more than the frame.
    t = base(); t.gpu = 500; t.picture = 90; t.cpu = 300; t.code = 40; t.shaders = 70; t.otherShaders = 900; why(t);
    t = Times(); why(t);
    t.loop = 5; t.pace = 9; why(t);

    // The line.
    t = Times(); t.loop = 360.2; t.pace = 10; t.frame = 349; t.cpu = 28; t.gpu = 310; t.picture = 4; t.code = t.shaders = 0; t.slots = 12;
    t.gaps = 3; t.atS = 123; t.starting = true;
    assert(line(t) == "longest freeze: 350 ms at 123 s, graphics chip: processor 28, graphics chip 298, slots 12, code 0, shaders 0, "
                      "picture 4, saving 0, sound 0, other 8 ms; loop 360, frame 349, 3 sound gaps; starting");
    // What isn't known says so instead of 0.
    t.cpu = t.code = t.slots = -1; t.frame = 0; t.starting = false; t.after = true;
    assert(line(t) == "longest freeze: 350 ms at 123 s, graphics chip: processor ?, graphics chip 310, code ?, shaders ?, "
                      "picture 4, saving 0, sound 0, other 36 ms; loop 360, 3 sound gaps; just resumed");
    // The longest there can be fits in 256 bytes.
    Times big; big.loop = 9e9; big.frame = 9e9; big.cpu = 1e9; big.gpu = big.picture = big.saving = big.sound = 1e8; big.code = big.shaders = big.slots = 1e8;
    big.gaps = 4000000000u; big.atS = 4000000000u; big.starting = big.after = true;
    const size_t longest = line(big).size();
    assert(longest < 256);

    // Over 33 ms only, the longest, the first of two alike.
    Longest l;
    assert(!l.wants(33.0) && l.wants(33.1));
    t = base(); t.atS = 1; l.keep(t);
    assert(!l.wants(200) && !l.wants(150) && l.wants(200.1));
    l = {};
    assert(l.wants(34));
    printf("ok, longest line %zu bytes\n", longest);
}
