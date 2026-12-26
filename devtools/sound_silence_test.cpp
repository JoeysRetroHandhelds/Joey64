// zig c++ -std=c++17 -I app/src/main/cpp devtools/sound_silence_test.cpp -o sound_silence_test
#include "sound_silence.h"
#undef NDEBUG
#include <cassert>
#include <cstdio>

struct Counts { int heard = 0, silent = 0; };

int main() {
    // Sound every frame: never silent.
    SoundSilence s;
    for (int i = 0; i < 100; ++i) { s.sound(); assert(!s.frame()); }
    // Sound in one frame of four (a game drawing 15 fps): never silent.
    for (int i = 0; i < 100; ++i) { if (i % 4 == 0) s.sound(); assert(!s.frame()); }
    // The sound stops: silent from the sixth frame without any.
    s.sound(); s.frame();
    for (int i = 1; i < SoundSilence::kFrames; ++i) assert(!s.frame());
    assert(s.frame());
    // 25 s with no sound at 60 fps, one empty callback a frame: only the first 0.1 s counts as heard.
    SoundSilence game;
    game.sound(); game.frame();
    Counts c;
    for (int i = 0; i < 1500; ++i) { game.silent() ? ++c.silent : ++c.heard; game.frame(); }
    assert(c.heard == SoundSilence::kFrames && c.silent == 1500 - SoundSilence::kFrames);
    // Sound again: over at once, before the frame ends.
    game.sound();
    assert(!game.silent());
    // One frame that takes a second: no frame runs meanwhile, so all its empty callbacks are heard.
    SoundSilence slow;
    slow.sound(); slow.frame();
    for (int i = 0; i < 60; ++i) assert(!slow.silent());
    assert(!slow.frame());
    // A new game starts with nothing known.
    for (int i = 0; i < 10; ++i) slow.frame();
    assert(slow.silent());
    slow.reset();
    assert(!slow.silent());
    // Zeros and a DC step of a few units are no sound; one sample past the line is, either way.
    int16_t quiet[8] = {0, 0, 3, -3, 64, -64, 1, 0}, loud[4] = {0, 0, 0, -65};
    assert(!soundHeard(quiet, 8) && !soundHeard(quiet, 0) && soundHeard(loud, 4) && !soundHeard(loud, 3));
    puts("Sound silence tests passed");
}
