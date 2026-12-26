#pragma once
#include <algorithm>
#include <cstdint>

/**
 * When a game below full speed gets the clocks held up (GpuClockBoost::speedHold, the GPU wait spin), judged by the speed
 * itself: a second under 97% of the game's rate in which the core waited on the GPU 10+ times, or was blocked by it for a
 * millisecond a frame. Reads of a drawing (smart sync) are counted; the time also has the waits in taking and putting back a
 * state: run-ahead has no others (F-Zero X, Adreno 650 at 2x: 35 fps with the GPU at 305 of 670 MHz, 17 ms of waits a frame
 * and not one counted). The clock pin's and the spin's
 * own rules count frames whose retro_run is long, so work outside it (a rewind moment, a picture's shader) made a game slow
 * without either of them seeing a long frame, while the governors read the waits as idle and kept the clocks down.
 *
 * On for holdS seconds, then off for a test: the first second is left out (the governor takes some hundreds of ms), and a
 * second still slow takes it back with the hold doubled (10 s to 120 s). A game the clocks can't help isn't held for good:
 * a hold no faster than the seconds without it, before and after, stays off for 30 s, then twice as long each time (240 s
 * at most).
 *
 * The host stops both for anything but normal play (a pause, a state, slow motion, going back, a room). No threads and no
 * clock of their own: devtools/speed_hold_test.cpp checks them on the PC.
 */
namespace speedhold {

constexpr double kShort = 0.97;       // under this share of the game's rate a second counts as slow
constexpr unsigned kWaits = 10;       // GPU waits in it
constexpr unsigned kBlocked = 3;      // or this many frames that waited 1 ms or more, and as much a frame on average,
constexpr double kBlockedMs = 1.0;    // no frame's wait counting for more than a frame (one long stall isn't a slow game)
constexpr double kHelps = 0.01;       // a hold this much of the game's rate faster than without it helps
/**
 * The speed of the last second, looked at every quarter of one, so a slowdown of a few seconds (after a scene change) is seen
 * in 0.5 to 0.8 s and not at the end of the next whole one. One sample per emulated frame, after everything it did,
 * with the time between two frames in it. Emulated frames count, not pictures: a game that draws 20 a second isn't slow.
 */
class Window {
public:
    static constexpr int64_t kQuarter = 250000000;
    void stop() { start_ = 0; fresh(); }
    /** The next second starts now: what is behind it was measured with other clocks. */
    void fresh() { n_ = 0; }
    /** True at the end of a quarter with a second behind it. [nowNs] monotonic, [waits] and [waitNs] the core's GPU waits so
     *  far, counted and timed (0: a core that doesn't time them). */
    bool frame(int64_t nowNs, double fps, unsigned waits, uint64_t waitNs = 0) {
        const int64_t took = nowNs - start_;
        // The first sample, a gap of a load or a pause, another rate, a new core's counter: from here on.
        lost_ = !start_ || took < 0 || took > 2 * kQuarter || waits < before_ || waitNs < ns_ || fps != rate_;
        if (lost_) {
            stop();
            start_ = nowNs; before_ = waits; ns_ = waitNs; rate_ = fps; frames_ = blocked_ = 0; ms_ = 0;
            return false;
        }
        ++frames_;
        const double ms = std::min((waitNs - ns_) / 1e6, 1000 / fps);
        ns_ = waitNs; ms_ += ms; blocked_ += ms >= 1;
        if (took < kQuarter) return false;
        q_[n_ % 4] = {took, frames_, waits - before_, blocked_, ms_};
        ++n_;
        start_ = nowNs; before_ = waits; frames_ = blocked_ = 0; ms_ = 0;
        return n_ >= 4;
    }
    /** The last sample started over: a hold or a test from before it has nothing to go by any more and ends (Rule::stop). */
    bool lost() const { return lost_; }
    /** The second behind shares nothing with the one given before it. */
    bool whole() const { return n_ % 4 == 0; }
    double speed() const {
        int64_t ns = 0; double f = 0;
        for (const auto& q : q_) { ns += q.ns; f += q.frames; }
        return f * 1e9 / (rate_ * ns);
    }
    /** Its last two quarters are slow too and wait on the GPU: one long frame, a load, or one that is over by now starts nothing. */
    bool still() const {
        for (unsigned i = 1; i <= 2; ++i) { const Quarter& q = q_[(n_ - i) % 4]; if ((!q.waits && !q.blocked) || q.frames * 1e9 >= kShort * rate_ * q.ns) return false; }
        return true;
    }
    unsigned waits() const { return q_[0].waits + q_[1].waits + q_[2].waits + q_[3].waits; }
    /** What a frame waited on the GPU, ms on average. */
    double waitMs() const {
        double ms = 0; unsigned f = 0;
        for (const auto& q : q_) { ms += q.ms; f += q.frames; }
        return f ? ms / f : 0;
    }
    /** The GPU's clock may be why the second was slow. */
    bool waited() const {
        return waits() >= kWaits || (q_[0].blocked + q_[1].blocked + q_[2].blocked + q_[3].blocked >= kBlocked && waitMs() >= kBlockedMs);
    }

private:
    struct Quarter { int64_t ns = 0; unsigned frames = 0, waits = 0, blocked = 0; double ms = 0; };
    Quarter q_[4];
    int64_t start_ = 0;
    unsigned n_ = 0, frames_ = 0, before_ = 0, blocked_ = 0;
    uint64_t ns_ = 0;
    double rate_ = 0, ms_ = 0;
    bool lost_ = false;
};

constexpr int kHoldS = 10, kHoldMaxS = 120, kAwayS = 30, kAwayMaxS = 240;

enum class Event { None, On, LetGo, BackOn, StaysOff, NoHelp, Ended };

class Rule {
public:
    bool on() const { return state_ == Held; }
    /** Held, or let go for its test: nothing else starts a clock now. */
    bool busy() const { return state_ != Off; }
    int holdS() const { return holdS_; }
    int awayS() const { return awayS_; }
    double without() const { return without_; }
    double with() const { return with_; }

    /**
     * One second of play: [speed] the frames run as a share of the game's rate (1 = full speed), [waited] the core waited on
     * the GPU in it (Window::waited). Off, the seconds may overlap (Window, every quarter); held and in the test each is a new one.
     */
    Event second(int64_t nowMs, double speed, bool waited) {
        const bool slow = waited && speed < kShort;
        switch (state_) {
            case Off:
                if (!slow || nowMs < awayUntil_) return Event::None;
                return hold(nowMs, 0, Event::On); // no speed to compare with: part of that second may have been at full speed
            case Held:
                if (skip_ > 0) --skip_;
                else { sum_ += speed; ++n_; }
                // Nothing waits on the GPU any more (a menu, another scene): neither the clock nor the spin has work.
                if (!waited) { if (++quiet_ >= 5) { forget(); return Event::Ended; } }
                else quiet_ = 0;
                if (nowMs - since_ < holdS_ * 1000LL || !n_) return Event::None;
                with_ = sum_ / n_; state_ = Test; skip_ = 1;
                return Event::LetGo;
            case Test: {
                if (skip_ > 0) { --skip_; return Event::None; }
                if (!slow) { forget(); return Event::StaysOff; }
                without_ = before_ > 0 ? (before_ + speed) / 2 : speed;
                if (with_ < without_ + kHelps) {
                    state_ = Off; holdS_ = kHoldS;
                    awayS_ = awayS_ ? std::min(awayS_ * 2, kAwayMaxS) : kAwayS;
                    awayUntil_ = nowMs + awayS_ * 1000LL;
                    return Event::NoHelp;
                }
                awayS_ = 0;
                holdS_ = std::min(holdS_ * 2, kHoldMaxS);
                return hold(nowMs, speed, Event::BackOn);
            }
        }
        return Event::None;
    }

    /** Not normal play any more: let go, and start over after it. How long a hold that didn't help stays off is kept. */
    bool stop() {
        const bool was = state_ != Off;
        state_ = Off; holdS_ = kHoldS;
        return was;
    }

private:
    enum State { Off, Held, Test };
    Event hold(int64_t nowMs, double speed, Event e) {
        state_ = Held; since_ = nowMs; before_ = speed; sum_ = 0; n_ = 0; skip_ = 1; quiet_ = 0;
        return e;
    }
    void forget() { state_ = Off; holdS_ = kHoldS; awayS_ = 0; }

    State state_ = Off;
    int holdS_ = kHoldS, awayS_ = 0, n_ = 0, skip_ = 0, quiet_ = 0;
    int64_t since_ = 0, awayUntil_ = 0;
    double before_ = 0, sum_ = 0, with_ = 0, without_ = 0;
};

/**
 * The same for a game at full speed that misses pictures because a frame waited on the GPU: Conker waits for a small picture
 * now and then, short work the governor doesn't raise the clock for, and pictures come late in bunches (Adreno 710 at 2x, clock
 * down from 940 to 345-500 MHz). Told from the frames themselves (hitch_monitor.cpp, gpuFrames), the first one of a bunch.
 *
 * Only a missed frame starts a hold. It lasts 10 s, then the clock is let go and watched for 10 s: a frame missed, or nearly,
 * takes it back for twice as long (120 s at most), none ends it. Frames missed as often with the clock up (3 in 10 s) aren't
 * its fault: off for 30 s, then twice as long each time (240 s at most). The wait spin isn't part of it.
 */
class MissHold {
public:
    static constexpr int kWatchS = 10, kStill = 3;
    static constexpr int64_t kSettleMs = 300; // the clock isn't up yet, and the frames behind this one were drawn at the low one
    bool on() const { return state_ == Held; }
    int holdS() const { return holdS_; }
    int awayS() const { return awayS_; }
    unsigned missed() const { return missed_; }
    /** Every frame: [missed] the GPU's waits made it miss its picture, [near] they nearly did. */
    Event frame(int64_t nowMs, bool missed, bool near) {
        switch (state_) {
            case Off:
                if (!missed || nowMs < awayUntil_) return Event::None;
                holdS_ = kHoldS;
                return hold(nowMs, Event::On);
            case Held:
                if (missed && nowMs - since_ >= kSettleMs) ++missed_;
                if (nowMs - since_ < holdS_ * 1000LL) return Event::None;
                if (missed_ * 10 >= (unsigned)(kStill * holdS_)) {
                    state_ = Off;
                    awayS_ = awayS_ ? std::min(awayS_ * 2, kAwayMaxS) : kAwayS;
                    awayUntil_ = nowMs + awayS_ * 1000LL;
                    return Event::NoHelp;
                }
                state_ = Watch; since_ = nowMs; awayS_ = 0;
                return Event::LetGo;
            case Watch:
                if (missed || near) { holdS_ = std::min(holdS_ * 2, kHoldMaxS); return hold(nowMs, Event::BackOn); }
                if (nowMs - since_ < kWatchS * 1000LL) return Event::None;
                state_ = Off;
                return Event::StaysOff;
        }
        return Event::None;
    }
    bool stop() {
        const bool was = state_ == Held;
        state_ = Off;
        return was;
    }

private:
    enum State { Off, Held, Watch };
    Event hold(int64_t nowMs, Event e) { state_ = Held; since_ = nowMs; missed_ = 0; return e; }
    State state_ = Off;
    int holdS_ = kHoldS, awayS_ = 0;
    unsigned missed_ = 0;
    int64_t since_ = 0, awayUntil_ = 0;
};

} // namespace speedhold
