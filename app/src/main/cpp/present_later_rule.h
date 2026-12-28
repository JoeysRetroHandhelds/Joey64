#pragma once
// When pictures are presented by a thread of their own (N64_PRESENT_LATER=2, VkContext::laterLoop): only while the game runs
// behind and the present is what holds it. A driver that keeps the caller in vkQueuePresentKHR until the GPU is done (Mali)
// lets the CPU's and the GPU's half of a frame only follow each other; with the thread they overlap, for a picture more of
// delay. No Android or Vulkan in it: devtools/present_later_rule_test.cpp checks it on a PC.
#include <algorithm>
#include <cstdint>
#include <utility>

namespace presentlater {

constexpr int64_t kSecondNs = 1000000000ll;
constexpr int64_t kSkipNs = 1500000000ll;  // a longer window had a pause in it: not the game's speed
constexpr int64_t kStallNs = 34000000ll;   // a frame this long is a stall (a scene change, shaders), not a slow game
constexpr int kStallsMax = 2;              // more of them in a second are a slow game
constexpr int64_t kLoadNs = 100000000ll;   // a frame this long is a load: the second starts over after it
constexpr int64_t kLoadsNs = 5000000000ll; // this long without a second free of them: no load, a very slow game, and they count
constexpr int kSettle = 3;                 // seconds after a start or a loaded state that say nothing (shaders, code compiled)
constexpr double kBehind = 0.97;           // the GPU clock boost's limit (GpuSpeedRule)
constexpr double kFull = 0.995;
constexpr double kHeldShare = 0.10;        // of the second, in present: less and the thread has nothing to give
constexpr double kFits = 0.90;             // both halves one after the other take this much of a frame: it does without
constexpr int kEasy = 5, kEasyMost = 80;   // seconds in a row that do without before it ends; doubled when that was too soon
constexpr int kTooSoon = 30;               // seconds: on again within them, it was
// Where the GPU alone needs the whole frame there is nothing to overlap, and the thread only adds delay (Mali-G52, every slow
// scene tried): the seconds after it came on must be faster than the slow one before by this much, or be at full speed
// (kFull: a little under it is no proof, a slow second of 96.8% passes 97% by itself).
constexpr double kGain = 1.03;
constexpr int kProve = 3;                  // seconds compared, after a first one that isn't
constexpr int kBlock = 30, kBlockMost = 480; // seconds without it when they weren't; doubled each time in a row
constexpr int kRecheck = 60;               // slow seconds in a row with it on: compared anew
constexpr int kRecheckFirst = 10;          // the first time: the slow second before it may have been a load's
// The two halves in a row are only an estimate (a driver may let them overlap by itself, the GPU's clock may be low because it
// has time): not behind for this long, it is tried without anyway. Four times as long after each try that failed.
constexpr int kTry = 20, kTryMost = 1280;
constexpr int64_t kTryNs = 3000000000ll;   // how long a try is watched frame by frame
// Frames behind that end it: less than the sound buffer holds. Behind the speed there was with the thread (a game at 98% goes
// on losing time without it too), and only by what the present held: a stall of the CPU says nothing about the thread.
constexpr double kTryLate = 2.0;
// early() (N64_PRESENT_LATER=3): the first seconds after a start or a loaded state count too, where the sound buffer empties
// before a slow second has been seen. A game the thread helped before has it from the first frame. Any other gets it once this
// many frames in a row, none of them a stall, took longer than the game's frame through the present, with the CPU's half
// fitting by itself (while shaders and code are compiled it doesn't, and the thread wouldn't help).
constexpr int kQuick = 60; // of 20, the load itself still counted: The New Tetris, at full speed without it, got it each time
constexpr double kQuickCpu = 0.80;         // of a frame, the CPU's half at most

struct Sample { // one emulated frame
    int64_t now = 0;       // CLOCK_MONOTONIC, ns
    double fps = 60;       // the game's own rate
    int64_t emuNs = 0;     // the frame's work on the emulation thread, without the present
    int64_t heldNs = 0;    // what the present kept that thread
    int64_t laterNs = 0;   // the present thread's wait for the GPU and its call, 0 while off
};

struct Step {
    bool changed = false;
    bool useless = false; // off: no faster with it
    bool tried = false; // on again: the try without it failed
    bool known = false; // on from the first frame: it helped this game before
    bool quick = false; // on within the first seconds
    double speed = 0, held = 0, serial = 0; // the second's: speed, share in present, both halves in a row against the time there is
};

class Rule {
public:
    Step frame(const Sample& f) {
        Step s;
        const int64_t gap = last_ ? f.now - last_ : 0;
        last_ = f.now;
        if (!whole_ || gap >= kSkipNs) whole_ = f.now;
        if (fresh_) {
            fresh_ = false;
            if (early_ && helped_ && !on_) {
                on_ = s.changed = s.known = true; easy_ = full_ = slow_ = prove_ = 0; need_ = kEasy; tryNeed_ = kTry;
                window(f);
                return s;
            }
        }
        if (early_ && !on_ && settle_ > 0 && !tryFrom_ && second_ >= blocked_ && quick(f, gap)) {
            on_ = s.changed = s.quick = true; easy_ = full_ = slow_ = 0; need_ = kEasy; tryNeed_ = kTry;
            s.speed = base_ = quickN_ * 1e9 / f.fps / quickNs_; s.held = (double)quickHeld_ / quickNs_;
            s.serial = (quickEmu_ + quickHeld_) * f.fps / 1e9 / quickN_;
            prove_ = kProve + 1; proved_ = 0; quickN_ = 0;
            window(f);
            return s;
        }
        if (!from_ || f.fps != fps_ || gap < 0 || gap >= kSkipNs || (gap >= kLoadNs && f.now - whole_ < kLoadsNs)) {
            tryFrom_ = 0; window(f); return s;
        }
        if (tryFrom_) {
            const double frame = 1e9 / f.fps;
            // Ahead of the clock counts for one frame at most: catching up after a stall is no credit.
            tryLate_ = std::max(tryLate_ + std::min(gap - frame / trySpeed_, (double)f.heldNs), -frame);
            if (tryLate_ > kTryLate * frame) {
                on_ = s.changed = s.tried = true;
                helped_ = sure_ = true; // slower without it: the one proof a game is kept on
                tryFrom_ = 0; easy_ = full_ = slow_ = prove_ = 0;
                need_ = std::min(need_ * 2, kEasyMost);
                tryNeed_ = std::min(tryNeed_ * 4, kTryMost);
                window(f);
                return s;
            }
            if (f.now - tryFrom_ >= kTryNs) {
                tryFrom_ = 0;
                if (!sure_ && !light_) helped_ = false; // as heavy as before and it does without; a light place says nothing
            }
        }
        ++frames_; emu_ += f.emuNs; held_ += f.heldNs; later_ += f.laterNs;
        if (gap >= kStallNs) { ++stalls_; stallNs_ += gap; }
        if (gap >= kLoadNs) ++loads_;
        const int64_t dt = f.now - from_;
        if (dt < kSecondNs) return s;
        if (!loads_) whole_ = f.now;
        if (dt < kSkipNs && settle_ > 0) --settle_;
        else if (dt < kSkipNs) {
            ++second_;
            const double frame = 1e9 / f.fps;
            s.speed = frames_ * frame / dt;
            s.held = (double)held_ / dt;
            s.serial = (emu_ + later_) / (frames_ * frame);
            double rest = s.speed;
            if (stalls_ && stalls_ <= kStallsMax && dt > stallNs_) rest = (frames_ - stalls_) * frame / (dt - stallNs_);
            if (!on_) {
                const bool slow = s.speed < kBehind && rest < kBehind;
                base_ = slow ? slow_ ? (base_ + s.speed) / 2 : s.speed : 0;
                slow_ = slow ? slow_ + 1 : 0;
                if (slow && s.held >= kHeldShare && second_ >= blocked_) {
                    const bool soon = endedAt_ && second_ - endedAt_ <= kTooSoon;
                    need_ = soon ? std::min(need_ * 2, kEasyMost) : kEasy;
                    tryNeed_ = soon ? std::min(tryNeed_ * 4, kTryMost) : kTry;
                    on_ = s.changed = true; easy_ = full_ = slow_ = 0; tryFrom_ = 0;
                    prove_ = kProve + 1; proved_ = 0;
                }
            } else if (prove_ > 0) {
                if (prove_-- <= kProve) proved_ += s.speed / kProve;
                if (!prove_) {
                    s.speed = proved_;
                    if (proved_ >= kFull || proved_ >= base_ * kGain) block_ = kBlock; // no reason to keep the game: one slow second at its start looks the same
                    else {
                        on_ = helped_ = sure_ = false; s.changed = s.useless = true;
                        blocked_ = second_ + block_;
                        block_ = std::min(block_ * 2, kBlockMost);
                    }
                    slow_ = 0;
                }
            } else {
                slow_ = s.speed < kBehind ? slow_ + 1 : 0;
                if (slow_ >= recheck_) { on_ = false; s.changed = true; slow_ = 0; recheck_ = kRecheck; window(f); return s; }
                easy_ = s.speed >= kFull && s.serial <= kFits ? easy_ + 1 : 0;
                fullSum_ = full_ ? fullSum_ + s.speed : s.speed; // of the seconds full_ counts, whatever set that to 0
                full_ = s.speed >= kBehind ? full_ + 1 : 0;      // a little under full speed too: nothing else looks at it again
                if (easy_ >= need_ || full_ >= tryNeed_) {
                    on_ = false; s.changed = true; endedAt_ = second_;
                    tryFrom_ = f.now; tryLate_ = 0; light_ = easy_ >= need_;
                    trySpeed_ = fullSum_ / full_ >= kFull ? 1.0 : fullSum_ / full_;
                }
            }
        }
        window(f);
        return s;
    }
    // Fast-forward, a rewind, a loaded state, a room: off at once, the seconds start over. True when it was on.
    bool stop() {
        const bool was = on_;
        fresh_ = true; quickN_ = 0;
        on_ = false; easy_ = full_ = slow_ = prove_ = 0; from_ = last_ = tryFrom_ = whole_ = 0; settle_ = kSettle; recheck_ = kRecheckFirst;
        return was;
    }
    bool on() const { return on_; }
    // Before the first frame, and when the Resolution changes: [helped] as kept from an earlier play.
    void early(bool helped) { early_ = true; helped_ = helped; sure_ = false; }
    bool helped() const { return helped_; } // to keep for the next play
    int secondsNeeded() const { return need_; }
    int secondsToTry() const { return tryNeed_; }
    int secondsBlocked() const { return blocked_ > second_ ? blocked_ - second_ : 0; }
    double before() const { return base_; } // the speed before it came on

private:
    bool quick(const Sample& f, int64_t gap) {
        if (gap <= 0 || gap >= kStallNs) { quickN_ = 0; return false; }
        if (!quickN_) quickNs_ = quickEmu_ = quickHeld_ = 0;
        ++quickN_; quickNs_ += gap; quickEmu_ += f.emuNs; quickHeld_ += f.heldNs;
        if (quickN_ < kQuick) return false;
        const double there = quickN_ * 1e9 / f.fps;
        if (there / quickNs_ < kBehind && quickEmu_ <= kQuickCpu * there && quickHeld_ >= kHeldShare * quickNs_ && quickEmu_ + quickHeld_ > there) return true;
        quickN_ = 0;
        return false;
    }
    void window(const Sample& f) { from_ = f.now; fps_ = f.fps; frames_ = stalls_ = loads_ = 0; emu_ = held_ = later_ = stallNs_ = 0; }
    bool on_ = false, early_ = false, helped_ = false, sure_ = false, fresh_ = true, light_ = false;
    int quickN_ = 0;
    int64_t quickNs_ = 0, quickEmu_ = 0, quickHeld_ = 0;
    int frames_ = 0, stalls_ = 0, easy_ = 0, need_ = kEasy, second_ = 0, endedAt_ = 0, full_ = 0, tryNeed_ = kTry, loads_ = 0, settle_ = kSettle;
    int slow_ = 0, prove_ = 0, block_ = kBlock, blocked_ = 0, recheck_ = kRecheckFirst;
    double base_ = 0, proved_ = 0, fullSum_ = 0, tryLate_ = 0, trySpeed_ = 1;
    int64_t from_ = 0, last_ = 0, whole_ = 0, emu_ = 0, held_ = 0, later_ = 0, stallNs_ = 0, tryFrom_ = 0;
    double fps_ = 0;
};

// How long a frame waits before it starts, and so before the buttons are read, for the picture the present thread still has.
// Where the GPU alone needs more than a frame, the emulation is held for it sooner or later: held after its work, the
// picture it holds is already old. So that wait moves to the front, all but kLeft of it, which keeps the GPU fed.
class Ahead {
public:
    static constexpr int64_t kLeft = 4000000ll, kMost = 40000000ll;
    int64_t ns() const { return ns_; }
    // [heldNs]: what the emulation was still held at the next picture.
    void held(int64_t heldNs) { ns_ = std::clamp(ns_ + (heldNs - kLeft) / 4, (int64_t)0, kMost); }
    void reset() { ns_ = 0; }

private:
    int64_t ns_ = 0;
};

// What the present thread's calls gave, until the emulation thread has dealt with it: the worst one stays. Whatever waits for
// the thread (a resize, a skipped frame, the end of the game) may come by first, so looking at it takes nothing away.
enum class Result { Ok, Rebuild, Recover, SurfaceLost, GpuLost };
class Results {
public:
    void put(Result r) { worst_ = std::max(worst_, r); }
    bool gpuLost() const { return worst_ == Result::GpuLost; } // for good
    // The emulation thread rebuilds the swapchain or makes the surface again for it.
    Result take() { return gpuLost() ? worst_ : std::exchange(worst_, Result::Ok); }
    // The swapchain is gone anyway: rebuilt already. True: its surface has to go too.
    bool swapchainGone() { return take() == Result::SurfaceLost; }

private:
    Result worst_ = Result::Ok;
};

} // namespace presentlater
