#pragma once
#include <cstddef>
#include <cstdint>

// Whether any of this can be heard (over -54 dB): a game that boots hands over zeros for a while, and an empty ring among
// them is no gap.
inline bool soundHeard(const int16_t* s, size_t n) {
    for (size_t i = 0; i < n; ++i) if (s[i] > 64 || s[i] < -64) return true;
    return false;
}

// Whether an empty audio ring is the game's own silence or a gap the player hears. A game that starts no sound for a
// while (a loading screen, a stopped sound engine), and a fast-forward or slow motion with its sound off, hand nothing to
// the ring, so every callback finds it empty: some 60 "underruns" a second in a play with nothing wrong. Told by frames
// run, not by time: a frame that takes long runs no further frame meanwhile, so its gap still counts.
// Emulation thread only.
class SoundSilence {
public:
    // This many frames in a row with no sound handed over (0.1 s at 60 fps). Games that start sound once a drawn frame, at
    // 15 fps or more, stay below it.
    static constexpr int kFrames = 6;
    void reset() { wrote_ = false; frames_ = 0; }
    // Sound handed to the ring: the silence is over at once.
    void sound() { wrote_ = true; frames_ = 0; }
    // A frame has run. True while the ring is empty because nothing is handed over.
    bool frame() {
        if (wrote_) { wrote_ = false; frames_ = 0; }
        else if (frames_ < kFrames) ++frames_;
        return silent();
    }
    bool silent() const { return frames_ >= kFrames; }
private:
    bool wrote_ = false;
    int frames_ = 0;
};
