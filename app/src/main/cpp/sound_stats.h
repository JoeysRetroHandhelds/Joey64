#pragma once
#include <algorithm>
#include <cstdint>

// Send reports: how late the sound ran in this play, small numbers only, added up once per stats window (5 s) where the
// window's other numbers are taken; the audio callback isn't involved. -1: not known, left out of the report.
// Checked in devtools/sound_stats_test.cpp.
namespace soundstats {
enum Out { kUnknown = 0, kSpeaker = 1, kWired = 2, kBluetooth = 3, kUsb = 4, kOther = 5 }; // MainActivity tells which id is which

struct Path { // what Android gave the stream
    int mode = -1;        // AAudio's performance mode: 12 low latency, 10 none
    double burstMs = -1;
    int exclusive = -1;   // 1 exclusive, 0 shared
    int out = kUnknown;
    int opens = 0;        // how often a stream was opened, so a new stream's target isn't read as raised
};

struct Session {
    double start = -1, high = -1, low = -1, end = -1; // our own target, ms
    int raised[3] = {0, 0, 0};                        // by the window's speed: under 97.5%, up to 99%, 99% and more
    double deviceMax = -1;
    Path path;
    int changes = 0;                                  // Android gave another path or output during the play

    // speed: percent of the game's own rate; settled: past the start, at normal speed; deviceMs: -1 unknown.
    void window(double targetMs, double speed, bool settled, double deviceMs, const Path& p) {
        if (p.opens <= 0 || targetMs <= 0) return;
        if (start < 0) { start = high = low = targetMs; }
        else {
            if (p.opens == path.opens && targetMs > end + 0.5) ++raised[speed < 97.5 ? 0 : speed < 99 ? 1 : 2];
            if (p.mode != path.mode || (int)(p.burstMs * 10) != (int)(path.burstMs * 10) || p.exclusive != path.exclusive ||
                (p.out != kUnknown && lastOut_ != kUnknown && p.out != lastOut_)) ++changes;
        }
        high = std::max(high, targetMs); low = std::min(low, targetMs); end = targetMs;
        // Not known for a moment: the same stream keeps its output, a new one (a reopen) doesn't take the last one's.
        const int known = p.opens == path.opens ? path.out : kUnknown;
        path = p; if (path.out == kUnknown) path.out = known;
        if (path.out != kUnknown) lastOut_ = path.out;
        if (settled && deviceMs >= 0) {
            deviceMax = std::max(deviceMax, deviceMs);
            ++hist_[std::min(kBuckets - 1, (int)(deviceMs / kBucketMs))]; ++windows_;
        }
    }
    // The device's part of the delay in the middle window, to 5 ms.
    double device() const {
        if (!windows_) return -1;
        uint32_t seen = 0;
        for (int i = 0; i < kBuckets; ++i) if ((seen += hist_[i]) * 2 >= windows_) return (i + 0.5) * kBucketMs;
        return -1;
    }
private:
    static constexpr int kBuckets = 200, kBucketMs = 5;
    uint32_t hist_[kBuckets] = {}, windows_ = 0;
    int lastOut_ = kUnknown; // the last known output, for changes
};
}
