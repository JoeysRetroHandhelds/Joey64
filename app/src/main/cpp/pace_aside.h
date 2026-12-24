#pragma once
// When 60 Hz timed pacing steps aside for a game that runs behind, and when it comes back. Pure arithmetic with no Android
// or Vulkan in it, so devtools/pace_aside_test.cpp can check it on a PC. Used by VkContext::paceFrame.
#include <algorithm>
#include <cstdint>

namespace paceaside {

constexpr int64_t kWindowNs = 2000000000ll;   // speed is judged over 2 s
constexpr int64_t kSkipNs = 2500000000ll;     // a longer window had a pause in it: not the game's speed
constexpr int64_t kStallNs = 50000000ll;      // a frame this long is a stall (a resolution change: 0.1 to 0.3 s)
constexpr int kStallsMax = 3;                 // more of them in one window is a slow game
constexpr int kLoadFrames = 600;              // a load's slow seconds aren't counted
constexpr int kFree = 3;                      // step-asides that end with the first window at full speed
constexpr int kBackWindows = 15;              // from then on: 30 s at full speed, then 60 s, then 120 s at most
constexpr double kBehind = 0.97, kFull = 0.995;
constexpr double kNear = 0.93;                // a slow window this fast without its stalls was a load: slowWindows may hold it

struct Step {
    bool changed = false; // timed pacing went off or came back with this frame
    double speed = 0.0, rest = 0.0; // the window's speed, and without its stalls
    int stalls = 0;
    bool held = false; // a slow window, but not yet slowWindows of them in a row: timed pacing stays
};

class Rule {
public:
    // One frame begun at ns, for a game of hz frames a second. comeBack false: the third counted step-aside lasts for the
    // play, and stalls count as slow (the rule up to 0.2.18.1). slowWindows: how many slow windows in a row it takes to
    // step aside when each was near full speed without its stalls (kNear); 1 lets two late frames (37 and 49 ms: 96.8% over
    // 2 s) do it. A window slower than that steps aside at once.
    Step frame(int64_t ns, double hz, bool comeBack, int slowWindows = 1) {
        Step s;
        ++frames_; ++begun_;
        if (last_ && ns - last_ >= kStallNs) { ++stalls_; stallNs_ += ns - last_; }
        last_ = ns;
        if (!from_) { from_ = ns; return s; }
        if (ns - from_ < kWindowNs) return s;
        const double dt = (double)(ns - from_);
        if (dt < (double)kSkipNs) {
            s.stalls = stalls_;
            s.speed = s.rest = frames_ / (dt / 1e9) / hz;
            if (stalls_ && stalls_ <= kStallsMax && dt > (double)stallNs_)
                s.rest = (frames_ - stalls_) / ((dt - (double)stallNs_) / 1e9) / hz;
            // Between the two limits the row neither grows nor ends.
            if (s.speed >= kFull) ++full_; else if (s.speed < kBehind) full_ = 0;
            if (s.speed < kBehind) ++slow_; else slow_ = 0;
            if (!aside_ && s.speed < kBehind && slow_ < slowWindows && s.rest >= kNear) s.held = true;
            else if (!aside_ && s.speed < kBehind) {
                aside_ = s.changed = true;
                if (begun_ >= kLoadFrames && !(comeBack && s.rest >= kBehind)) ++counted_;
            } else if (aside_ && s.speed >= kFull && (counted_ < kFree || (comeBack && full_ >= windowsToWait()))) {
                aside_ = false; s.changed = true;
            }
        }
        from_ = ns; frames_ = 0; stalls_ = 0; stallNs_ = 0;
        return s;
    }
    bool aside() const { return aside_; }
    int counted() const { return counted_; }
    int fullWindows() const { return full_; }
    int windowsToWait() const { return counted_ < kFree ? 1 : kBackWindows << std::min(counted_ - kFree, 2); }

private:
    bool aside_ = false;
    int frames_ = 0, begun_ = 0, stalls_ = 0, counted_ = 0, full_ = 0, slow_ = 0;
    int64_t from_ = 0, last_ = 0, stallNs_ = 0;
};

} // namespace paceaside
