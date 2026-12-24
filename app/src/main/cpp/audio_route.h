#pragma once
#include <cstdint>

// What to do with an output stream whose device may have gone while the game was paused. A paused stream's callback thread
// is stopped, so AAudio reports the route change through its state (or a start that fails), not the error callback.
// Values are AAudio's own (AAUDIO_STREAM_STATE_*, AAUDIO_OK), repeated so the rules run on a PC (devtools/audio_route_test.cpp);
// audio_out.cpp checks them against the header.
namespace audioroute {
constexpr int kOk = 0, kOpen = 2, kStarting = 3, kStarted = 4, kDisconnected = 13;

// After requestStart on a resume: the stream is gone. A start of a stream that already runs is refused too (a second
// resume), and that one must stay.
inline bool lostAtStart(int result, int state) {
    if (state == kDisconnected) return true;
    return result != kOk && state != kStarting && state != kStarted;
}

// While paused: reopen now, so the resume doesn't pay for it. [lost]: an error callback already said so. [changed]: Android
// said a sound device came or went during this pause; a paused stream's own state often doesn't show it before the start
// (RG477M). [retryNs] != 0: opening failed before; the resume tries again, not every second of a long pause.
inline bool reopenWhilePaused(bool paused, bool haveStream, bool lost, bool changed, int state, int64_t retryNs) {
    return paused && !retryNs && haveStream && (lost || changed || state == kDisconnected);
}

// A stream that was never started (opened during a pause) is closed as it is: a stop would run the clock model that
// never got a timestamp (report 1268, see AudioOut::endStream).
inline bool stopBeforeClose(bool broken, int state) { return !broken && state != kOpen; }
}
