#pragma once
// Present lead arithmetic for timed pacing (vk_context.cpp paceFrame / collectTiming), kept free of Vulkan and Android
// so devtools/pace_lead_test.cpp can check it on a PC.
//
// The lead's floor is Android's own compositor deadline (MainActivity's PaceDeadline) + 1.5 ms. N64_PACE_DEADLINE=1 uses
// the floor alone; N64_PACE_ADAPTIVE=1 adds the extra lead from missed slots on top of it, held after each grow and then
// decaying back toward the floor (never below: the extra part only shrinks toward 0). The adaptive mode is for screens
// under 65 Hz only (GpuRules.PACE_LEAD_MAX_HZ): at 120 Hz the floor (about 11.8 ms) is under fast pacing's 13.5 ms.
#include <algorithm>
#include <cstdint>

namespace pacelead {

constexpr uint64_t kFloorMarginNs = 1500000ull; // floor = deadline + 1.5 ms
constexpr uint64_t kFastLeadNs = 13500000ull;   // fast pacing's lead: kept on while the floor is at most this
constexpr double kMaxHz = 65.0;                 // GpuRules.PACE_LEAD_MAX_HZ

// The floor in ns from the deadline in us; 0 = no deadline known.
inline uint64_t floorNs(int deadlineUs) { return deadlineUs > 0 ? (uint64_t)deadlineUs * 1000ull + kFloorMarginNs : 0; }

// The adaptive mode applies on a screen under 65 Hz (refresh period over 1/65 s); 0 = no refresh known.
inline bool adaptiveApplies(uint64_t refreshNs) { return refreshNs > 0 && (double)refreshNs * kMaxHz > 1e9; }

// Fast pacing stays allowed while the floor is at most its own lead.
inline bool fastAllowed(uint64_t floor) { return floor <= kFastLeadNs; }

// The fixed part of the lead: today's base, raised to the floor.
inline uint64_t baseWithFloor(uint64_t baseNs, uint64_t floor) { return std::max(baseNs, floor); }

struct Tuning {
    double stepRefreshes = 0.25; // what one late frame adds (N64_PACE_LEAD_STEP; the 60 Hz default)
    double maxRefreshes = 2.0;   // the most extra lead (N64_PACE_LEAD_MAX)
    double decay = 0.999;        // per timed present once the hold is over (N64_PACE_ADAPTIVE_DECAY)
    int holdFrames = 300;        // timed presents after a grow with no decay (N64_PACE_ADAPTIVE_HOLD)
};

// The extra lead above the floor and its counts (collectTiming, under timingMutex_).
struct Adaptive {
    double extraNs = 0;
    int sinceGrow = 1 << 30; // timed presents since the last grow
    int grows = 0;           // since the last take()
    int decays = 0;          // presents that decayed since the last take()

    // A late frame: one step up, capped.
    void grow(uint64_t refreshNs, const Tuning& t) {
        extraNs = std::min(extraNs + (double)refreshNs * t.stepRefreshes, t.maxRefreshes * (double)refreshNs);
        sinceGrow = 0;
        ++grows;
    }
    // A step of a given size (black frame insertion's dropped picture adds half a refresh), capped.
    void growBy(double ns, uint64_t refreshNs, const Tuning& t) {
        extraNs = std::min(extraNs + ns, t.maxRefreshes * (double)refreshNs);
        sinceGrow = 0;
        ++grows;
    }
    // A frame on time: held for holdFrames after a grow, then decays toward 0 (the lead toward the floor).
    // steps: how many frame times the picture stayed up. 1 counts pictures; a 20 fps game's picture counted as 3 holds and
    // decays in the same time as a 60 fps game's (N64_PACE_ADAPTIVE_TIME=1).
    void onTime(const Tuning& t, int steps = 1) {
        for (; steps > 0; --steps) {
            if (sinceGrow < t.holdFrames) { ++sinceGrow; continue; }
            if (extraNs <= 0) return;
            extraNs *= t.decay;
            if (extraNs < 1000.0) extraNs = 0; // under 1 us: back on the floor
            ++decays;
        }
    }
    void reset() { extraNs = 0; sinceGrow = 1 << 30; grows = decays = 0; }
};

// New pictures in a row that were also timed: never more than the run of new pictures, and none after one that wasn't timed.
inline int pacedStreak(int before, int newInARow, bool timed) {
    return timed && newInARow > 0 ? std::min(before + 1, newInARow) : 0;
}
// A display mode change (60 to 120 Hz), not the small steps the same mode reports.
inline bool otherRefresh(uint64_t beforeNs, uint64_t nowNs) {
    return beforeNs && nowNs && (beforeNs > nowNs ? beforeNs - nowNs : nowNs - beforeNs) > beforeNs / 50;
}

// Why the late test grew the lead or not, for each frame shown more than 3/4 refresh past its desired time (collectTiming,
// under timingMutex_; the 5 s adaptive line logs and clears it). Counting only: the rule itself stays in collectTiming.
// Each missed frame lands in the first reason that applies, in the rule's own order:
//   compositor: its earliest present time was on time (the compositor chose the later refresh; more lead can't help);
//   behind:     a catch-up frame, begun behind its slot (behindAt_);
//   hold:       presented before the last grow showed (N64_LEAD_HOLD);
//   counted:    a late frame that grew the lead.
struct LateTally {
    int missed = 0, compositor = 0, behind = 0, held = 0, counted = 0;
    void note(bool isMissed, bool earliestLate, bool isBehind, bool inHold) {
        if (!isMissed) return;
        ++missed;
        if (!earliestLate) ++compositor;
        else if (isBehind) ++behind;
        else if (inHold) ++held;
        else ++counted;
    }
    void reset() { missed = compositor = behind = held = counted = 0; }
};

// N64_PACE_ADAPTIVE=2: the cadence-slot test (collectTiming, under timingMutex_). A game showing a picture every N refreshes
// (N >= 2, a 30 or 20 fps game on a 60 Hz screen) expects each picture N refreshes after the last. The late test judges
// pictures against the 60 Hz desired time, and at 30 fps nearly every picture starts behind its 60 Hz slot (catch-up), so
// the "behind" exemption drops ~99.6% of its misses and the lead never grows (Mario Tennis on the Pocket Block, 2026-12-10).
// Here a picture is judged against its cadence slot instead: shown N+1 refreshes after the last and the next one N-1 after
// it (3-then-1 at 30 fps, 4-then-2 at 20 fps) is a slip, a picture later than its slot while the game kept its rhythm. A
// longer gap with no short one after (2-then-4, 2-then-3-then-2) is the game itself running slow, not a lead problem.
// Only a slipped picture the late test left out as behind can grow the lead (the caller says which): every other picture
// is judged as with N64_PACE_ADAPTIVE=1. The cadence is the gap that at least 12 of the last 16 had; none (0) before 16
// gaps, in a mixed cadence, or at 1 (60 fps: the late test as is).
struct CadenceSlip {
    static constexpr int kGaps = 16, kStable = 12;
    uint8_t gaps[kGaps] = {};
    int n = 0, at = 0;
    bool pending = false, pendEligible = false;
    uint32_t pendId = 0;
    int pendN = 0;
    int slips = 0, eligible = 0; // confirmed slips since the last take(), and how many of them were the late test's "behind"

    int cadence() const {
        if (n < kGaps) return 0;
        int c[5] = {};
        for (int i = 0; i < kGaps; ++i) ++c[gaps[i]];
        for (int k = 2; k <= 4; ++k) if (c[k] >= kStable) return k;
        return 0;
    }
    // One picture's gap after the last one, in whole refreshes (1-4; 0 = no gap known: a break, which forgets a pending
    // slip). eligible: the late test left this picture out only as behind. Returns true (and the slipped picture's id) when
    // this picture confirms a slip of an eligible picture just before it.
    bool note(uint32_t id, int gap, bool isEligible, uint32_t& slipId) {
        bool grow = false;
        if (gap <= 0) { pending = false; return false; }
        if (gap > 4) gap = 4;
        if (pending) {
            if (gap == pendN - 1) {
                ++slips;
                if (pendEligible) { ++eligible; grow = true; slipId = pendId; }
            }
            pending = false;
        }
        const int c = cadence();
        if (c >= 2 && gap == c + 1) { pending = true; pendId = id; pendEligible = isEligible; pendN = c; }
        gaps[at] = (uint8_t)gap; at = (at + 1) % kGaps; if (n < kGaps) ++n;
        return grow;
    }
    void reset() { *this = CadenceSlip(); }
};

// The whole lead (the part of the budget that isn't the frame's work): the floor-raised base plus the extra.
inline uint64_t lead(uint64_t baseNs, uint64_t floor, double extraNs) {
    return baseWithFloor(baseNs, floor) + (uint64_t)std::max(0.0, extraNs);
}

} // namespace pacelead
