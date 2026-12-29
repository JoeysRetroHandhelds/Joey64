#pragma once
#include <algorithm>
#include <cstdint>

// Android's ordinary mixer path, given to a low-latency stream when an effect sits on all sound (an equalizer app, a maker's
// own sound settings) or when other programs hold every fast slot of the output: perf mode NONE, 20 ms bursts. Measured
// through speaker and microphone: 104 ms there, 42 ms on the fast path. The stream keeps the effect and plays on that path;
// only what is queued in front of it gets shorter: one burst in AAudio's buffer instead of two, and a queue that starts at its
// usual 60 ms and comes down to 40 over the first half minute, 5 ms a stats window, while enough is left in it (a start or a
// state load leaves the queue low for a few seconds, and only the longer one covers that).
// Other outputs (Bluetooth, a cable), longer bursts, the Low and Safe latency settings and netplay rooms stay as they were.
// The rules are here so they run on a PC (devtools/slow_path_test.cpp).
namespace slowpath {
constexpr int kPerfNone = 10;     // AAUDIO_PERFORMANCE_MODE_NONE; audio_out.cpp checks it against the header
constexpr int kShortMs = 40;

// A 20 ms callback can hold a 60 fps game past the next timed slot.
// Allow one callback of phase error on the measured 120 Hz mixer path.
inline bool timedRoom(bool slow, int rate, int burstFrames, uint64_t refreshNs, bool timed) {
    return slow && timed && rate == 48000 && burstFrames == 960 &&
           refreshNs >= 1000000000ULL / 121 && refreshNs <= 1000000000ULL / 119;
}

// [asked]: the stream asked for low latency (not the plain stream after timeouts). [speaker]: it plays on the device's own speaker.
inline bool applies(bool asked, int perfMode, bool speaker, bool autoLatency, bool netplay, int burstMs) {
    return asked && perfMode == kPerfNone && speaker && autoLatency && !netplay && burstMs >= 15 && burstMs <= 25;
}

// Gaps the game itself causes (it hands over less sound than it should) don't count against a queue. With this short one a
// few real gaps can look like that when the window ends between two of the game's pieces: up to 25 ms short is no sign of it.
inline bool windowEdge(double deficitFrames, int rate) { return deficitFrames < rate * 0.025; }

// How far down the queue may come. After a stats window with gaps at full speed on the way down: 10 ms above where it was, kept
// for the rest of the play (reopened streams included), up to the length used without this rule. So a game that can't hold it
// pays with two such windows at most.
// Gaps longer than those 10 ms (a frame that took too long) say nothing about the queue: for them the target grows and
// shrinks back as anywhere else.
struct Floor {
    int ms = kShortMs;
    // The new floor, or 0: not for this rule. [n] gaps with [shortMs] missing in all, [targetMs] queued, [longMs] the length without it.
    int gaps(int n, double shortMs, double targetMs, int longMs) {
        if (n <= 0 || targetMs >= longMs || shortMs >= 10.0 * n) return 0;
        return ms = std::min(longMs, std::max(ms, (int)(targetMs + 0.5)) + 10);
    }
};

// Looks before each step down: the least sound left in the queue after any callback of the window. Pocket Block at 45 ms: the
// games that later ran short at 40 had 5 to 11 ms left, the ones that held it 15 to 19. The RG DDS gets down to 3 to 5 ms without
// ever running short, so little left only stops the way down; only a gap (Floor) brings the queue back up.
struct Room {
    static constexpr double kEnough = 8;
    int low = 0;
    bool clean = false;     // the window before had no gap, of any cause: the queue takes seconds to fill up again after one
    // What to do after a window: -5 or 0 ms on the target; [stay]: twice too little there, no lower for the rest of the play.
    int step(double leftMs, bool cleanNow, bool& stay) {
        stay = false;
        const bool both = clean && cleanNow;
        clean = cleanNow;
        if (!both) { low = 0; return 0; }
        if (leftMs >= kEnough) { low = 0; return -5; }
        if (++low == 2) stay = true;
        return 0;
    }
};

// AAudio's buffer there, in half bursts: 2 (one burst) to start. On some devices the mixer finds one burst too little every
// time (Pocket Block: 50 xruns a second), so the count is read every few frames, not every 5 s; mostly it shows in the
// silence before the game's first sound.
struct Buffer {
    static constexpr int kSteady = 3;   // xruns between two looks (83 ms, about four bursts): short every time, not once
    int halves = 2, wait = 0;
    bool settling = false;             // it just grew: the next look only takes the count, the change needs a few bursts
    // Before each frame: true when the count should be read now.
    bool due() { if (halves >= 4) return false; if (wait > 0) { --wait; return false; } wait = 4; return true; }
    // [xruns] since the last look: false when more of it is needed. One alone in the silence before the first sound isn't heard.
    bool enough(int xruns, bool heard) {
        if (settling) { settling = false; return true; }
        return xruns < (heard ? 1 : kSteady);
    }
    // It ran short: half a burst more.
    void ranShort() { halves = std::min(4, halves + 1); settling = true; }
    // After a stats window of play at normal speed settings: true when the game has been too slow for its own sound in two
    // windows running. The same sound is missing whatever is queued then, but one burst in the buffer cuts it into more gaps
    // (Smash Bros. on an RG 47G1 at 57 fps: 730 in a play against 440), so the lengths used without all this come back.
    static constexpr int kMany = 10;    // gaps a window
    int slowRun = 0;
    bool gameSlow = false;              // it did, for the rest of the play
    bool gameTooSlow(bool tooSlow, int gaps) {
        slowRun = tooSlow && gaps >= kMany ? slowRun + 1 : 0;
        if (gameSlow || slowRun < 2) return false;
        halves = 4; return gameSlow = true;
    }
    // The stream was lost: the windows are counted anew on the next one. What was settled for the play stays.
    void lost() { slowRun = 0; }
};
}
