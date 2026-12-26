// Checks app/src/main/cpp/soft_limit.h (volume above 100%) on a PC:
//   g++ -std=c++20 -O1 -I app/src/main/cpp devtools/soft_limit_test.cpp -o soft_limit_test && ./soft_limit_test
#include <cstdio>
#include <vector>
#include "soft_limit.h"
using softlimit::Limiter;
static int fails = 0, checks = 0;
static void check(bool ok, const char* what, double v = 0) { ++checks; if (!ok) { ++fails; printf("FAIL %s (%g)\n", what, v); } }
constexpr int kRate = 48000;
constexpr double kPi = 3.14159265358979;

// Plays [in] in callbacks of [frames]; [seen] false: the queue never holds anything ahead.
static std::vector<float> play(Limiter& l, std::vector<float> s, float gain, size_t frames, bool seen = true) {
    const size_t total = s.size() / 2;
    for (size_t at = 0; at < total; at += frames) {
        const size_t n = std::min(frames, total - at), left = total - at - n;
        const float next = seen && left ? softlimit::peak(s.data() + (at + n) * 2, std::min(softlimit::kBlock, left)) : 0;
        if (l.on(gain)) l.process(s.data() + at * 2, n, gain, next);
        else for (size_t i = at * 2; i < (at + n) * 2; ++i) s[i] *= gain;
    }
    return s;
}
static std::vector<float> tone(double hz, double level, double seconds) {
    std::vector<float> s;
    for (int i = 0; i < (int)(seconds * kRate); ++i) { const float v = (float)(level * std::sin(2 * kPi * hz * i / kRate)); s.push_back(v); s.push_back(v * 0.5f); }
    return s;
}
// What isn't the tone, against the tone, over the last half (0.01 = 1%).
static double distortion(const std::vector<float>& s, double hz) {
    double a = 0, b = 0, e = 0; size_t n = 0;
    const size_t total = s.size() / 2, periods = (size_t)(total / 2 * hz / kRate), len = (size_t)(periods * kRate / hz), from = total - len;
    for (size_t i = from; i < total; ++i, ++n) { const double w = 2 * kPi * hz * (double)i / kRate; a += s[i * 2] * std::sin(w); b += s[i * 2] * std::cos(w); e += s[i * 2] * s[i * 2]; }
    a *= 2.0 / (double)n; b *= 2.0 / (double)n; e /= (double)n;
    const double t = (a * a + b * b) / 2;
    return std::sqrt(std::max(0.0, e - t) / t);
}

int main() {
    for (const size_t cb : {48, 96, 144, 192, 240, 480, 960, 1024}) {
        { // 100% and below: untouched, bit for bit
            Limiter l; l.setRate(kRate);
            check(!l.on(1.0f) && !l.on(0.25f), "not used up to 100%");
            const auto in = tone(440, 1.0, 0.2);
            check(play(l, in, 1.0f, cb) == in, "100% changes nothing");
        }
        for (const float gain : {1.1025f, 1.44f, 2.25f, 4.0f}) {
            { // a quiet part is exactly that much louder
                Limiter l; l.setRate(kRate);
                const auto in = tone(440, 0.9 / gain, 0.3), out = play(l, in, gain, cb);
                float worst = 0;
                for (size_t i = 0; i < in.size(); ++i) worst = std::max(worst, std::fabs(out[i] - in[i] * gain));
                check(worst < 1e-6f, "a quiet part gets the whole gain", worst);
            }
            { // loud from the first sample on, with sudden peaks: never past the ceiling, no bend needed
                Limiter l; l.setRate(kRate);
                auto in = tone(440, 0.1, 1.0);
                for (size_t at = 3000; at + 40 < in.size() / 2; at += 7013) for (size_t i = 0; i < 40; ++i) in[(at + i) * 2] = in[(at + i) * 2 + 1] = (i & 8) ? -1.0f : 1.0f;
                const auto out = play(l, in, gain, cb);
                check(softlimit::peak(out.data(), out.size() / 2) <= softlimit::kCeiling + 1e-5f, "never past the ceiling", softlimit::peak(out.data(), out.size() / 2));
            }
            for (const double hz : {60.0, 200.0, 1000.0, 5000.0}) { // a loud tone stays a tone
                Limiter l; l.setRate(kRate);
                const auto out = play(l, tone(hz, 0.95, 2.0), gain, cb);
                const double d = distortion(out, hz), level = softlimit::peak(out.data() + out.size() / 2, out.size() / 4);
                check(d < 0.03, "a loud tone keeps its shape", d);
                check(level > 0.9 && level <= softlimit::kCeiling + 1e-5, "and is as loud as it can be", level);
            }
            { // the queue is empty at every callback's end: still nothing at or past full scale
                Limiter l; l.setRate(kRate);
                auto in = tone(440, 1.0, 1.0);
                std::fill(in.begin(), in.begin() + 9000, 0.0f);
                const auto out = play(l, in, gain, cb, false);
                check(softlimit::peak(out.data(), out.size() / 2) < 1.0f, "nothing ahead to look at: under full scale");
            }
        }
        { // back to 100% while it holds a loud part: no jump, and then it is out of the way
            Limiter l; l.setRate(kRate);
            play(l, tone(440, 1.0, 0.5), 4.0f, cb);
            const float was = l.held();
            check(was < 0.3f && l.on(1.0f), "still on its way back up", was);
            auto s = tone(440, 0.5, 0.01); play(l, s, 1.0f, cb);
            check(l.held() < was + 0.1f, "no jump", l.held());
            play(l, tone(440, 0.5, 4.0), 1.0f, cb);
            check(!l.on(1.0f), "off again within 4 s", l.held());
        }
        for (const float gain : {1.0f, 0.81f}) { // the same with sound that stays at full scale: it still lets go
            Limiter l; l.setRate(kRate);
            play(l, tone(440, 1.0, 0.5), 4.0f, cb);
            const auto in = tone(440, 1.0, 5.0), out = play(l, in, gain, cb);
            check(!l.on(gain), "off again within 5 s of full-scale sound", l.held());
            size_t changed = 0;
            for (size_t i = in.size() - kRate * 2; i < in.size(); ++i) changed += out[i] != in[i] * gain;
            check(changed == 0, "and the last second is untouched", (double)changed);
        }
    }
    printf("%d checks, %d failed\n", checks, fails);
    return fails ? 1 : 0;
}
