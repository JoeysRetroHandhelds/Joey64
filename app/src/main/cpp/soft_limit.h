#pragma once
#include <algorithm>
#include <cmath>
#include <cstddef>

// Volume above 100%: the sound is made louder, and where a loud part would pass full scale the gain comes down before it gets
// there and back up slowly after it, so quiet parts are louder and loud ones aren't cut off flat (a crackle).
// It works in blocks of about a millisecond. The gain at the edge between two blocks fits the peaks of both, and runs straight from
// edge to edge inside a block, so no sample passes the ceiling. That needs the next block's peak: inside a callback it is in
// the same buffer, at its end the caller looks at what the queue holds next. Nothing waits for it, so there is no added delay.
// If the queue had less than that, the first block of the next callback may be louder than the gain at its start fits: only
// those samples go through a bend towards full scale.
// Nothing here is Android's, so devtools/soft_limit_test.cpp checks it on a PC.
namespace softlimit {
constexpr size_t kBlock = 64;        // frames
constexpr float kCeiling = 0.98f;    // where loud parts are held
constexpr float kReleaseS = 0.25f;   // back up: 63% of the way in this time

// Under the ceiling: as it is. Over it: bends towards full scale and never reaches it.
inline float bend(float x) {
    const float a = std::fabs(x);
    if (a <= kCeiling) return x;
    constexpr float room = 1.0f - kCeiling;
    const float over = (a - kCeiling) / room, y = kCeiling + room * over / (1.0f + over);
    return x < 0 ? -y : y;
}

inline float peak(const float* s, size_t frames) {
    float p = 0;
    for (size_t i = 0; i < frames * 2; ++i) p = std::max(p, std::fabs(s[i]));
    return p;
}

class Limiter {
public:
    void setRate(int rate) { up_ = 1.0f - std::exp(-(float)kBlock / (kReleaseS * (float)std::max(rate, 8000))); }
    // Whether the sound has to go through process: louder than 100%, or the gain not all the way back up yet.
    bool on(float gain) const { return gain > 1.0f || held_ < 1.0f; }
    // [s]: [frames] stereo frames, made [gain] times louder in place. [nextPeak]: the highest value (before the gain) of the
    // kBlock frames that follow, 0 when they aren't there yet.
    // At 100% or less nothing passes full scale: what is still held back only comes up again, however loud the sound is.
    void process(float* s, size_t frames, float gain, float nextPeak) {
        const bool louder = gain > 1.0f;
        const size_t blocks = (frames + kBlock - 1) / kBlock; // of the same length, so none is only a few frames long
        for (size_t b = 0; b < blocks; ++b) {
            const size_t at = b * frames / blocks, n = (b + 1) * frames / blocks - at, left = frames - at - n;
            const float here = louder ? fits(peak(s + at * 2, n) * gain) : 1.0f;
            const float then = louder ? fits((left ? peak(s + (at + n) * 2, std::min(kBlock, left)) : nextPeak) * gain) : 1.0f;
            // Down at once to what both blocks take, up by the release's step for a block this long.
            float to = std::min(here, then);
            if (to > held_) to = std::min(to, held_ + (1.0f - held_) * up_ * (float)n / (float)kBlock);
            if (to > 0.9995f && here >= 1.0f && then >= 1.0f) to = 1.0f;
            const float step = (to - held_) / (float)n;
            for (size_t i = 0; i < n; ++i) {
                const float g = gain * (held_ + step * (float)(i + 1));
                for (float* p = s + (at + i) * 2, *e = p + 2; p < e; ++p) *p = louder ? bend(*p * g) : *p * g;
            }
            held_ = to;
        }
    }
    float held() const { return held_; } // 1: nothing held back

private:
    static float fits(float p) { return p > kCeiling ? kCeiling / p : 1.0f; }
    float up_ = 0.005f;
    float held_ = 1.0f;
};
} // namespace softlimit
