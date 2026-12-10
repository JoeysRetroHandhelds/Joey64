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
    void onTime(const Tuning& t) {
        if (sinceGrow < t.holdFrames) { ++sinceGrow; return; }
        if (extraNs <= 0) return;
        extraNs *= t.decay;
        if (extraNs < 1000.0) extraNs = 0; // under 1 us: back on the floor
        ++decays;
    }
    void reset() { extraNs = 0; sinceGrow = 1 << 30; grows = decays = 0; }
};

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

// The whole lead (the part of the budget that isn't the frame's work): the floor-raised base plus the extra.
inline uint64_t lead(uint64_t baseNs, uint64_t floor, double extraNs) {
    return baseWithFloor(baseNs, floor) + (uint64_t)std::max(0.0, extraNs);
}

} // namespace pacelead
