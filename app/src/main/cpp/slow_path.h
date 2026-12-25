#pragma once
#include <algorithm>

// Android's ordinary mixer path, given to a low-latency stream when an effect sits on all sound (an equalizer app, a maker's
// own sound settings) or when other programs hold every fast slot of the output: perf mode NONE, 20 ms bursts. Measured
// through speaker and microphone: 104 ms there, 42 ms on the fast path. The stream keeps the effect and plays on that path;
// only what is queued in front of it is shorter: 40 ms instead of 60, and one burst in AAudio's buffer instead of two.
// Other outputs (Bluetooth, a cable), longer bursts, the Low and Safe latency settings and netplay rooms stay as they were.
// The rules are here so they run on a PC (devtools/slow_path_test.cpp).
namespace slowpath {
constexpr int kPerfNone = 10;     // AAUDIO_PERFORMANCE_MODE_NONE; audio_out.cpp checks it against the header
constexpr int kStartMs = 40;

// [asked]: the stream asked for low latency (not the plain stream after timeouts). [speaker]: it plays on the device's own speaker.
inline bool applies(bool asked, int perfMode, bool speaker, bool autoLatency, bool netplay, int burstMs) {
    return asked && perfMode == kPerfNone && speaker && autoLatency && !netplay && burstMs >= 15 && burstMs <= 25;
}

// What the shorter queue does after a stats window with gaps at full speed: back to the length used without this rule, at
// once. The first time it may shrink again after quiet windows, as any grown target; the second time the longer one stays
// for the rest of the play, reopened streams included.
struct Fallback {
    int falls = 0;
    bool keepLong() const { return falls >= 2; }
    // The new target in ms, or 0: nothing to do here (the ordinary growth applies).
    int gaps(double targetMs, int longMs) {
        if (targetMs >= longMs) return 0;
        ++falls;
        return longMs;
    }
};
}
