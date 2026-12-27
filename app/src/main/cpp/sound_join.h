#pragma once
#include <cstddef>
#include <cstdint>

// The first sound after a paused picture was drawn again (redrawPaused). The frames run for it went through the core's sample rate
// converter, whose memory of them (32 samples at most) isn't part of the state that goes back, so the first of the game's own
// frames would carry a trace of them. Those are samples at the game's own rate: at 8 kHz each is six of these frames, and a game can
// go down to 3 kHz. The last frame from before the pause is held over them, then the game's sound comes in: 7 ms in all.
class SoundJoin {
public:
    static constexpr int kHold = 256, kBlend = 64;
    void arm() { at_ = 0; }
    bool armed() const { return at_ < kHold + kBlend; }
    // What the game heard last, kept for it (interleaved stereo).
    void heard(const int16_t* d, size_t frames) { if (frames) { last_[0] = d[2 * frames - 2]; last_[1] = d[2 * frames - 1]; } }
    void apply(int16_t* d, size_t frames) {
        for (size_t i = 0; i < frames && armed(); ++i, ++at_) {
            const int in = at_ < kHold ? 0 : at_ - kHold + 1;
            for (int c = 0; c < 2; ++c) d[2 * i + c] = (int16_t)((last_[c] * (kBlend - in) + d[2 * i + c] * in) / kBlend);
        }
    }

private:
    int at_ = kHold + kBlend;
    int16_t last_[2] = {0, 0};
};
